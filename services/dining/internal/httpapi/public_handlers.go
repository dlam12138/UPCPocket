package httpapi

import (
	"errors"
	"fmt"
	"io"
	"net/http"
	"strconv"
	"strings"
	"time"

	"github.com/dlam12138/UPCPocket/services/dining/internal/domain"
	"github.com/dlam12138/UPCPocket/services/dining/internal/security"
	"github.com/dlam12138/UPCPocket/services/dining/internal/store"
)

var (
	ruleReadIP     = security.Rule{Name: "read_ip", Limit: 60, Window: time.Minute}
	ruleReadSubnet = security.Rule{Name: "read_sub", Limit: 300, Window: time.Minute}
	rulePowIP      = security.Rule{Name: "pow_ip", Limit: 10, Window: time.Minute}
	rulePowSubnet  = security.Rule{Name: "pow_sub", Limit: 40, Window: time.Minute}
)

func (s *Server) handleHealth(w http.ResponseWriter, r *http.Request) {
	if err := s.store.Ping(r.Context()); err != nil {
		writeError(w, http.StatusServiceUnavailable, domain.ErrCodeInternalError, "数据库不可用。")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"ok": true})
}

func (s *Server) handleMeta(w http.ResponseWriter, r *http.Request) {
	_, ipHash, subnetHash := s.callerHashes(r)
	if !s.checkRate(w, ruleReadIP, ipHash) || !s.checkRate(w, ruleReadSubnet, subnetHash) {
		return
	}
	settings, err := s.store.GetSettings(r.Context())
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "服务暂时不可用。")
		return
	}
	imagesAllowed := settings.ServiceMode != domain.ServiceModeTextOnly && settings.ServiceMode != domain.ServiceModeReadOnly && s.cfg.MaxImagesPerReview > 0
	writeJSON(w, http.StatusOK, map[string]any{
		"serviceMode":         settings.ServiceMode,
		"imagesAllowed":       imagesAllowed,
		"maxImages":           s.cfg.MaxImagesPerReview,
		"powDifficulty":       settings.PoWDifficulty,
		"allowedEmailDomains": s.cfg.AllowedEmailDomains,
		"smtpAvailable":       s.mailer != nil && s.mailer.Available(),
	})
}

func (s *Server) handleChallenge(w http.ResponseWriter, r *http.Request) {
	_, ipHash, subnetHash := s.callerHashes(r)
	if !s.checkRate(w, rulePowIP, ipHash) || !s.checkRate(w, rulePowSubnet, subnetHash) {
		return
	}
	settings, err := s.store.GetSettings(r.Context())
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "服务暂时不可用。")
		return
	}
	ch := s.pow.Issue(settings.PoWDifficulty)
	writeJSON(w, http.StatusOK, ch)
}

func (s *Server) handleCatalog(w http.ResponseWriter, r *http.Request) {
	_, ipHash, subnetHash := s.callerHashes(r)
	if !s.checkRate(w, ruleReadIP, ipHash) || !s.checkRate(w, ruleReadSubnet, subnetHash) {
		return
	}
	campus := strings.ToUpper(strings.TrimSpace(r.URL.Query().Get("campus")))
	canteenID := strings.TrimSpace(r.URL.Query().Get("canteenId"))

	ver, err := s.store.GetCatalogVersion(r.Context())
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "目录读取失败。")
		return
	}
	etag := fmt.Sprintf(`"%s-%s-%s"`, ver, campus, canteenID)
	w.Header().Set("ETag", etag)
	w.Header().Set("Cache-Control", "public, max-age=60, must-revalidate")
	if match := strings.TrimSpace(r.Header.Get("If-None-Match")); match != "" && match == etag {
		w.WriteHeader(http.StatusNotModified)
		return
	}

	snap, err := s.store.GetCatalog(r.Context(), campus, canteenID, false)
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "目录读取失败。")
		return
	}
	writeJSON(w, http.StatusOK, snap)
}

func (s *Server) handleStallDetail(w http.ResponseWriter, r *http.Request) {
	_, ipHash, subnetHash := s.callerHashes(r)
	if !s.checkRate(w, ruleReadIP, ipHash) || !s.checkRate(w, ruleReadSubnet, subnetHash) {
		return
	}
	stallID := r.PathValue("id")
	if !domain.IsValidSlugID(stallID) {
		writeError(w, http.StatusNotFound, domain.ErrCodeStallNotFound, "档口不存在。")
		return
	}
	detail, err := s.store.GetStallDetail(r.Context(), stallID)
	if errors.Is(err, store.ErrStallNotFound) {
		writeError(w, http.StatusNotFound, domain.ErrCodeStallNotFound, "档口不存在。")
		return
	}
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "档口详情读取失败。")
		return
	}
	writeJSON(w, http.StatusOK, detail)
}

func (s *Server) handleListStallReviews(w http.ResponseWriter, r *http.Request) {
	_, ipHash, subnetHash := s.callerHashes(r)
	if !s.checkRate(w, ruleReadIP, ipHash) || !s.checkRate(w, ruleReadSubnet, subnetHash) {
		return
	}
	stallID := r.PathValue("id")
	if !domain.IsValidSlugID(stallID) {
		writeError(w, http.StatusNotFound, domain.ErrCodeStallNotFound, "档口不存在。")
		return
	}
	exists, err := s.store.StallExists(r.Context(), stallID)
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "评价列表读取失败。")
		return
	}
	if !exists {
		writeError(w, http.StatusNotFound, domain.ErrCodeStallNotFound, "档口不存在。")
		return
	}

	sortMode := strings.ToLower(strings.TrimSpace(r.URL.Query().Get("sort")))
	if sortMode != "hot" {
		sortMode = "latest"
	}
	cursor := strings.TrimSpace(r.URL.Query().Get("cursor"))
	limit := 20
	if rawLim := strings.TrimSpace(r.URL.Query().Get("limit")); rawLim != "" {
		if n, convErr := strconv.Atoi(rawLim); convErr == nil && n >= 1 {
			limit = n
		}
	}
	if limit > 30 {
		limit = 30
	}

	viewerID := ""
	if u, _, ok := s.optionalUser(r); ok {
		viewerID = u.ID
	}
	items, nextCursor, err := s.store.ListStallReviews(r.Context(), stallID, sortMode, cursor, limit, viewerID)
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "评价列表读取失败。")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"items":      items,
		"nextCursor": nextCursor,
	})
}

func (s *Server) handleCatalogPhoto(w http.ResponseWriter, r *http.Request) {
	_, ipHash, subnetHash := s.callerHashes(r)
	if !s.checkRate(w, ruleReadIP, ipHash) || !s.checkRate(w, ruleReadSubnet, subnetHash) {
		return
	}
	photoID := r.PathValue("id")
	if !security.IsValidUUID(photoID) {
		writeError(w, http.StatusNotFound, domain.ErrCodeInvalidRequest, "封面图不存在。")
		return
	}
	rec, err := s.store.GetCatalogPhoto(r.Context(), photoID)
	if err != nil {
		writeError(w, http.StatusNotFound, domain.ErrCodeInvalidRequest, "封面图不存在。")
		return
	}
	f, info, err := s.catalogMedia.OpenSafe(rec.StorageRelPath)
	if err != nil {
		writeError(w, http.StatusNotFound, domain.ErrCodeInvalidRequest, "封面图不存在。")
		return
	}
	defer func() { _ = f.Close() }()

	w.Header().Set("Content-Type", "image/jpeg")
	w.Header().Set("Content-Security-Policy", "default-src 'none'")
	w.Header().Set("Cache-Control", "public, max-age=86400")
	w.Header().Set("Content-Length", strconv.FormatInt(info.Size(), 10))
	w.WriteHeader(http.StatusOK)
	_, _ = io.Copy(w, f)
}

func (s *Server) handleReviewImagePublic(w http.ResponseWriter, r *http.Request) {
	_, ipHash, subnetHash := s.callerHashes(r)
	if !s.checkRate(w, ruleReadIP, ipHash) || !s.checkRate(w, ruleReadSubnet, subnetHash) {
		return
	}
	imageID := r.PathValue("id")
	if !security.IsValidUUID(imageID) {
		writeError(w, http.StatusNotFound, domain.ErrCodeReviewNotFound, "图片不存在。")
		return
	}
	img, err := s.store.GetReviewImageForPublic(r.Context(), imageID)
	if err != nil {
		writeError(w, http.StatusNotFound, domain.ErrCodeReviewNotFound, "图片不存在。")
		return
	}
	rel := img.StorageRelPath
	if strings.EqualFold(r.URL.Query().Get("size"), "thumb") {
		rel = img.ThumbRelPath
	}
	f, info, err := s.reviewMedia.OpenSafe(rel)
	if err != nil {
		writeError(w, http.StatusNotFound, domain.ErrCodeReviewNotFound, "图片不存在。")
		return
	}
	defer func() { _ = f.Close() }()

	w.Header().Set("Content-Type", "image/jpeg")
	w.Header().Set("Content-Security-Policy", "default-src 'none'")
	w.Header().Set("Cache-Control", "private, max-age=3600")
	w.Header().Set("Content-Length", strconv.FormatInt(info.Size(), 10))
	w.WriteHeader(http.StatusOK)
	_, _ = io.Copy(w, f)
}
