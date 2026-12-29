package httpapi

import (
	"context"
	"crypto/subtle"
	"encoding/json"
	"errors"
	"io"
	"io/fs"
	"net/http"
	"strconv"
	"strings"

	"github.com/dlam12138/UPCPocket/services/common/hubauth"
	"github.com/dlam12138/UPCPocket/services/common/hubcontract"
	"github.com/dlam12138/UPCPocket/services/dining/internal/domain"
	"github.com/dlam12138/UPCPocket/services/dining/internal/media"
	"github.com/dlam12138/UPCPocket/services/dining/internal/security"
	"github.com/dlam12138/UPCPocket/services/dining/internal/store"
)

type adminActorCtxKey struct{}

func auditResult(r *http.Request, base string) string {
	if actor, _ := r.Context().Value(adminActorCtxKey{}).(string); strings.HasPrefix(actor, "hub:") {
		return base + " (" + actor + ")"
	}
	return base
}

func (s *Server) handleAdminAsset(name, contentType string) http.HandlerFunc {
	return func(w http.ResponseWriter, _ *http.Request) {
		if s.adminFS == nil {
			http.NotFound(w, nil)
			return
		}
		data, err := fs.ReadFile(s.adminFS, name)
		if err != nil {
			w.WriteHeader(http.StatusNotFound)
			return
		}
		w.Header().Set("Content-Type", contentType)
		w.WriteHeader(http.StatusOK)
		_, _ = w.Write(data)
	}
}

func (s *Server) requireAdminScope(checkCSRF bool, minScope string, next http.HandlerFunc) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		if hubauth.HasHubHeaders(r) {
			if s.hubVerifier == nil {
				writeError(w, http.StatusForbidden, domain.ErrCodeForbidden, "未启用统一管理台接入。")
				return
			}
			claims, err := s.hubVerifier.VerifyRequest(r)
			if err != nil {
				status := http.StatusUnauthorized
				if errors.Is(err, hubauth.ErrNonLoopback) {
					status = http.StatusForbidden
				}
				writeError(w, status, domain.ErrCodeAuthRequired, "统一管理台签名校验失败。")
				return
			}
			if !hubcontract.ScopeAllows(claims.Scope, minScope) {
				writeError(w, http.StatusForbidden, domain.ErrCodeForbidden, "权限不足。")
				return
			}
			ctx := context.WithValue(r.Context(), adminActorCtxKey{}, "hub:"+claims.Actor)
			next(w, r.WithContext(ctx))
			return
		}
		if s.cfg.DisableLocalAdminLogin {
			writeError(w, http.StatusForbidden, domain.ErrCodeForbidden, "本地管理登录已关闭，请通过统一管理台访问。")
			return
		}
		cookie, err := r.Cookie(security.AdminSessionCookieName)
		if err != nil || cookie.Value == "" {
			writeError(w, http.StatusUnauthorized, domain.ErrCodeAuthRequired, "请先登录管理台。")
			return
		}
		sess, ok := s.adminSessions.Get(cookie.Value)
		if !ok {
			writeError(w, http.StatusUnauthorized, domain.ErrCodeAuthRequired, "管理会话已过期，请重新登录。")
			return
		}
		if checkCSRF && !s.adminSessions.VerifyCSRF(sess, r.Header.Get("X-CSRF-Token")) {
			writeError(w, http.StatusForbidden, domain.ErrCodeForbidden, "CSRF 校验未通过。")
			return
		}
		ctx := context.WithValue(r.Context(), adminActorCtxKey{}, sess.Username)
		next(w, r.WithContext(ctx))
	}
}

func (s *Server) requireAdmin(checkCSRF bool, next http.HandlerFunc) http.HandlerFunc {
	return s.requireAdminScope(checkCSRF, hubcontract.ScopeViewer, next)
}

func (s *Server) handleAdminHubSummary(w http.ResponseWriter, r *http.Request) {
	now := s.nowFn().Unix()
	stats, err := s.store.GetOverviewStats(
		r.Context(),
		now,
		s.catalogMedia.UsedBytes(),
		s.catalogMedia.QuotaBytes(),
		s.reviewMedia.UsedBytes(),
		s.reviewMedia.QuotaBytes(),
	)
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "概览读取失败。")
		return
	}
	writeJSON(w, http.StatusOK, hubcontract.Summary{
		ModuleID:          "dining",
		Healthy:           true,
		ServiceMode:       string(stats.Settings.ServiceMode),
		PendingCount:      stats.PendingReviews,
		ReportedCount:     stats.FoldedReviews,
		StorageUsedBytes:  stats.CatalogDiskBytes + stats.ReviewDiskBytes,
		StorageQuotaBytes: stats.CatalogDiskQuota + stats.ReviewDiskQuota,
		Metrics: []hubcontract.MetricItem{
			{Label: "档口数", Value: strconv.Itoa(stats.StallCount)},
			{Label: "注册用户", Value: strconv.Itoa(stats.UserCount)},
			{Label: "已发布评价", Value: strconv.Itoa(stats.PublishedReviews)},
			{Label: "今日 SMTP", Value: strconv.Itoa(stats.SMTPUsedToday) + " / " + strconv.Itoa(stats.Settings.SMTPDailyCap)},
		},
		ServerTime: now,
	})
}

func (s *Server) handleAdminLogin(w http.ResponseWriter, r *http.Request) {
	if s.cfg.DisableLocalAdminLogin {
		writeError(w, http.StatusForbidden, domain.ErrCodeForbidden, "本地管理登录已关闭，请通过统一管理台访问。")
		return
	}
	_, ipHash, _ := s.callerHashes(r)
	if ok, retry := s.adminGuard.Check(ipHash); !ok {
		writeRateLimited(w, retry)
		return
	}
	var req struct {
		Username string `json:"username"`
		Password string `json:"password"`
	}
	if err := decodeJSONStrict(w, r, 4096, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "请求格式不正确。")
		return
	}
	userMatch := subtle.ConstantTimeCompare([]byte(req.Username), []byte(s.cfg.AdminUsername)) == 1
	passMatch := security.VerifyPassword(req.Password, s.cfg.AdminPasswordHash)
	if !userMatch || !passMatch {
		s.adminGuard.RecordFailure(ipHash)
		writeError(w, http.StatusUnauthorized, domain.ErrCodeInvalidCredentials, "账号或口令错误。")
		return
	}
	s.adminGuard.RecordSuccess(ipHash)
	sess := s.adminSessions.Create(req.Username)
	http.SetCookie(w, &http.Cookie{
		Name:     security.AdminSessionCookieName,
		Value:    sess.ID,
		Path:     "/admin",
		HttpOnly: true,
		Secure:   s.cfg.AdminCookieSecure,
		SameSite: http.SameSiteStrictMode,
		MaxAge:   int(s.cfg.AdminSessionMaxTTL.Seconds()),
	})
	s.store.AppendAuditLog(r.Context(), "ADMIN_LOGIN", "SESSION", sess.Username, "OK", s.nowFn().Unix())
	writeJSON(w, http.StatusOK, map[string]any{
		"username":  sess.Username,
		"csrfToken": sess.CSRFToken,
	})
}

func (s *Server) handleAdminLogout(w http.ResponseWriter, r *http.Request) {
	if c, err := r.Cookie(security.AdminSessionCookieName); err == nil {
		s.adminSessions.Delete(c.Value)
	}
	http.SetCookie(w, &http.Cookie{
		Name:     security.AdminSessionCookieName,
		Value:    "",
		Path:     "/admin",
		HttpOnly: true,
		Secure:   s.cfg.AdminCookieSecure,
		SameSite: http.SameSiteStrictMode,
		MaxAge:   -1,
	})
	writeJSON(w, http.StatusOK, map[string]any{"loggedOut": true})
}

func (s *Server) handleAdminSession(w http.ResponseWriter, r *http.Request) {
	c, _ := r.Cookie(security.AdminSessionCookieName)
	sess, _ := s.adminSessions.Get(c.Value)
	writeJSON(w, http.StatusOK, map[string]any{
		"username":  sess.Username,
		"csrfToken": sess.CSRFToken,
	})
}

func (s *Server) handleAdminOverview(w http.ResponseWriter, r *http.Request) {
	stats, err := s.store.GetOverviewStats(
		r.Context(),
		s.nowFn().Unix(),
		s.catalogMedia.UsedBytes(),
		s.catalogMedia.QuotaBytes(),
		s.reviewMedia.UsedBytes(),
		s.reviewMedia.QuotaBytes(),
	)
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "概览读取失败。")
		return
	}
	writeJSON(w, http.StatusOK, stats)
}

func (s *Server) handleAdminListReviews(w http.ResponseWriter, r *http.Request) {
	statusFilter := strings.ToUpper(strings.TrimSpace(r.URL.Query().Get("status")))
	items, err := s.store.AdminListReviews(r.Context(), statusFilter, 50)
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "评价列表读取失败。")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"items": items})
}

func (s *Server) handleAdminReviewAction(w http.ResponseWriter, r *http.Request) {
	reviewID := r.PathValue("id")
	if !security.IsValidUUID(reviewID) {
		writeError(w, http.StatusNotFound, domain.ErrCodeReviewNotFound, "评价不存在。")
		return
	}
	var req struct {
		Action string `json:"action"`
	}
	if err := decodeJSONStrict(w, r, 4096, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "请求格式不正确。")
		return
	}
	action := strings.ToUpper(strings.TrimSpace(req.Action))
	if action != "APPROVE" && action != "REJECT" && action != "REMOVE" && action != "RESTORE" {
		writeError(w, http.StatusBadRequest, domain.ErrCodeValidationFailed, "不支持的操作类型。")
		return
	}
	now := s.nowFn().Unix()
	status, removedPaths, err := s.store.AdminActOnReview(r.Context(), reviewID, action, now)
	if errors.Is(err, store.ErrReviewNotFound) {
		writeError(w, http.StatusNotFound, domain.ErrCodeReviewNotFound, "评价不存在。")
		return
	}
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "操作失败。")
		return
	}
	s.reviewMedia.DeleteRelPaths(removedPaths)
	s.store.AppendAuditLog(r.Context(), "REVIEW_"+action, "REVIEW", reviewID, auditResult(r, string(status)), now)
	writeJSON(w, http.StatusOK, map[string]any{"status": status})
}

func (s *Server) handleAdminReviewImage(w http.ResponseWriter, r *http.Request) {
	imageID := r.PathValue("id")
	if !security.IsValidUUID(imageID) {
		writeError(w, http.StatusNotFound, domain.ErrCodeReviewNotFound, "图片不存在。")
		return
	}
	img, err := s.store.GetReviewImageForAdmin(r.Context(), imageID)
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
	w.Header().Set("Content-Length", strconv.FormatInt(info.Size(), 10))
	w.WriteHeader(http.StatusOK)
	_, _ = io.Copy(w, f)
}

func (s *Server) handleAdminGetCatalog(w http.ResponseWriter, r *http.Request) {
	snap, err := s.store.GetCatalog(r.Context(), "", "", true)
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "目录读取失败。")
		return
	}
	writeJSON(w, http.StatusOK, snap)
}

func (s *Server) handleAdminUpsertCanteen(w http.ResponseWriter, r *http.Request) {
	var c store.CanteenRecord
	if err := decodeJSONStrict(w, r, 16*1024, &c); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "请求格式不正确。")
		return
	}
	if pid := r.PathValue("id"); pid != "" {
		c.ID = pid
	}
	if !domain.IsValidSlugID(c.ID) || !domain.IsValidSlugID(c.CampusID) || strings.TrimSpace(c.Name) == "" {
		writeError(w, http.StatusBadRequest, domain.ErrCodeValidationFailed, "食堂参数不合法。")
		return
	}
	now := s.nowFn().Unix()
	if err := s.store.UpsertCanteen(r.Context(), c, now); err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "保存食堂失败。")
		return
	}
	s.store.AppendAuditLog(r.Context(), "UPSERT_CANTEEN", "CANTEEN", c.ID, auditResult(r, "OK"), now)
	writeJSON(w, http.StatusOK, c)
}

func (s *Server) handleAdminUpsertFloor(w http.ResponseWriter, r *http.Request) {
	var f store.FloorRecord
	if err := decodeJSONStrict(w, r, 64*1024, &f); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "请求格式不正确。")
		return
	}
	if pid := r.PathValue("id"); pid != "" {
		f.ID = pid
	}
	if !domain.IsValidSlugID(f.ID) || !domain.IsValidSlugID(f.CanteenID) || strings.TrimSpace(f.Code) == "" || !domain.IsValidTopType(f.TopType) {
		writeError(w, http.StatusBadRequest, domain.ErrCodeValidationFailed, "楼层参数不合法。")
		return
	}
	if len(f.Layout) > 0 && !json.Valid(f.Layout) {
		writeError(w, http.StatusBadRequest, domain.ErrCodeValidationFailed, "layout JSON 无效。")
		return
	}
	now := s.nowFn().Unix()
	if err := s.store.UpsertFloor(r.Context(), f, now); err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "保存楼层失败。")
		return
	}
	s.store.AppendAuditLog(r.Context(), "UPSERT_FLOOR", "FLOOR", f.ID, auditResult(r, "OK"), now)
	writeJSON(w, http.StatusOK, f)
}

func (s *Server) handleAdminUpsertStall(w http.ResponseWriter, r *http.Request) {
	var st store.StallRecord
	if err := decodeJSONStrict(w, r, 32*1024, &st); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "请求格式不正确。")
		return
	}
	if pid := r.PathValue("id"); pid != "" {
		st.ID = pid
	}
	st.Category = strings.ToUpper(strings.TrimSpace(st.Category))
	st.Status = strings.ToUpper(strings.TrimSpace(st.Status))
	if st.SpanHint == "" {
		st.SpanHint = "normal"
	}
	st.SpanHint = strings.ToLower(strings.TrimSpace(st.SpanHint))
	if !domain.IsValidSlugID(st.ID) || !domain.IsValidSlugID(st.FloorID) ||
		strings.TrimSpace(st.ShortName) == "" ||
		!domain.IsValidCategory(st.Category) ||
		!domain.StallStatus(st.Status).Valid() ||
		!domain.IsValidSpanHint(st.SpanHint) {
		writeError(w, http.StatusBadRequest, domain.ErrCodeValidationFailed, "档口参数不合法。")
		return
	}
	if st.CoverPhotoID != "" && !security.IsValidUUID(st.CoverPhotoID) {
		writeError(w, http.StatusBadRequest, domain.ErrCodeValidationFailed, "coverPhotoId 格式无效。")
		return
	}
	now := s.nowFn().Unix()
	if err := s.store.UpsertStall(r.Context(), st, now); err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "保存档口失败。")
		return
	}
	s.store.AppendAuditLog(r.Context(), "UPSERT_STALL", "STALL", st.ID, auditResult(r, st.Status), now)
	writeJSON(w, http.StatusOK, st)
}

func (s *Server) handleAdminReplaceDishes(w http.ResponseWriter, r *http.Request) {
	stallID := r.PathValue("id")
	if !domain.IsValidSlugID(stallID) {
		writeError(w, http.StatusNotFound, domain.ErrCodeStallNotFound, "档口不存在。")
		return
	}
	var req struct {
		Dishes []store.DishRecord `json:"dishes"`
	}
	if err := decodeJSONStrict(w, r, 32*1024, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "请求格式不正确。")
		return
	}
	now := s.nowFn().Unix()
	if err := s.store.ReplaceStallDishes(r.Context(), stallID, req.Dishes, now); err != nil {
		if errors.Is(err, store.ErrStallNotFound) {
			writeError(w, http.StatusNotFound, domain.ErrCodeStallNotFound, "档口不存在。")
			return
		}
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "保存菜品失败。")
		return
	}
	s.store.AppendAuditLog(r.Context(), "REPLACE_DISHES", "STALL", stallID, auditResult(r, "OK"), now)
	writeJSON(w, http.StatusOK, map[string]any{"updated": true})
}

func (s *Server) handleAdminUploadCatalogPhoto(w http.ResponseWriter, r *http.Request) {
	r.Body = http.MaxBytesReader(w, r.Body, s.cfg.MaxImageUploadBytes+64*1024)
	if err := r.ParseMultipartForm(4 * 1024 * 1024); err != nil {
		writeError(w, http.StatusRequestEntityTooLarge, domain.ErrCodeImageTooLarge, "图片过大或请求无效。")
		return
	}
	if r.MultipartForm != nil {
		defer func() { _ = r.MultipartForm.RemoveAll() }()
	}
	f, fh, err := r.FormFile("photo")
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "缺少 photo 文件字段。")
		return
	}
	defer func() { _ = f.Close() }()
	if fh.Size > s.cfg.MaxImageUploadBytes {
		writeError(w, http.StatusRequestEntityTooLarge, domain.ErrCodeImageTooLarge, "图片不能超过 5 MiB。")
		return
	}
	raw, err := io.ReadAll(io.LimitReader(f, s.cfg.MaxImageUploadBytes+1))
	if err != nil || int64(len(raw)) > s.cfg.MaxImageUploadBytes {
		writeError(w, http.StatusRequestEntityTooLarge, domain.ErrCodeImageTooLarge, "图片不能超过 5 MiB。")
		return
	}
	processed, err := s.catalogMedia.ProcessUpload(r.Context(), raw, false)
	if err != nil {
		if errors.Is(err, media.ErrTooLarge) {
			writeError(w, http.StatusRequestEntityTooLarge, domain.ErrCodeImageTooLarge, "图片过大。")
			return
		}
		writeError(w, http.StatusBadRequest, domain.ErrCodeImageInvalid, "图片格式不支持或尺寸异常。")
		return
	}
	if existing, found, err := s.store.FindCatalogPhotoBySHA256(r.Context(), processed.SHA256); err == nil && found {
		writeJSON(w, http.StatusOK, map[string]any{
			"id":     existing.ID,
			"url":    "/api/v1/catalog/photos/" + existing.ID,
			"width":  existing.Width,
			"height": existing.Height,
			"reused": true,
		})
		return
	}
	rel, err := s.catalogMedia.SaveSingle(processed)
	if err != nil {
		if errors.Is(err, media.ErrQuotaFull) {
			writeError(w, http.StatusInsufficientStorage, domain.ErrCodeStorageQuotaExceeded, "封面图目录配额已满。")
			return
		}
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "封面图保存失败。")
		return
	}
	now := s.nowFn().Unix()
	rec := store.CatalogPhotoRecord{
		ID:             processed.ID,
		SHA256:         processed.SHA256,
		Width:          processed.Width,
		Height:         processed.Height,
		SizeBytes:      int64(len(processed.FullBytes)),
		StorageRelPath: rel,
		CreatedAt:      now,
	}
	if err := s.store.InsertCatalogPhoto(r.Context(), rec); err != nil {
		s.catalogMedia.DeleteRelPaths([]string{rel})
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "封面图记录写入失败。")
		return
	}
	s.store.AppendAuditLog(r.Context(), "UPLOAD_CATALOG_PHOTO", "PHOTO", rec.ID, auditResult(r, "OK"), now)
	writeJSON(w, http.StatusCreated, map[string]any{
		"id":     rec.ID,
		"url":    "/api/v1/catalog/photos/" + rec.ID,
		"width":  rec.Width,
		"height": rec.Height,
		"reused": false,
	})
}

func (s *Server) handleAdminListUsers(w http.ResponseWriter, r *http.Request) {
	users, err := s.store.ListUsersForAdmin(r.Context(), 100, 0)
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "用户列表读取失败。")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"items": users})
}

func (s *Server) handleAdminSetUserStatus(w http.ResponseWriter, r *http.Request) {
	userID := r.PathValue("id")
	if !security.IsValidUUID(userID) {
		writeError(w, http.StatusNotFound, domain.ErrCodeInvalidRequest, "用户不存在。")
		return
	}
	var req struct {
		Status    domain.UserStatus `json:"status"`
		MuteHours int               `json:"muteHours"`
	}
	if err := decodeJSONStrict(w, r, 4096, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "请求格式不正确。")
		return
	}
	if !req.Status.Valid() {
		writeError(w, http.StatusBadRequest, domain.ErrCodeValidationFailed, "用户状态无效。")
		return
	}
	now := s.nowFn().Unix()
	var muteUntil int64
	if req.Status == domain.UserStatusMuted {
		h := req.MuteHours
		if h <= 0 {
			h = 24
		}
		if h > 24*30 {
			h = 24 * 30
		}
		muteUntil = now + int64(h)*3600
	}
	u, err := s.store.SetUserStatus(r.Context(), userID, req.Status, muteUntil, now)
	if errors.Is(err, store.ErrUserNotFound) {
		writeError(w, http.StatusNotFound, domain.ErrCodeInvalidRequest, "用户不存在。")
		return
	}
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "更新状态失败。")
		return
	}
	reason := "USER_STATUS_CHANGED"
	if req.Status == domain.UserStatusBanned {
		reason = "USER_BANNED"
	}
	syncErr := s.notifyDownstreamAuthRevocation(r.Context(), "USER", u.ID, "", reason)
	detail := string(req.Status)
	if syncErr != nil {
		detail += "/SYNC_DEGRADED"
	}
	s.store.AppendAuditLog(r.Context(), "USER_STATUS", "USER", userID, auditResult(r, detail), now)
	writeJSON(w, http.StatusOK, u)
}

func (s *Server) handleAdminListWords(w http.ResponseWriter, r *http.Request) {
	words, err := s.store.ListBlockedWords(r.Context())
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "词表读取失败。")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"items": words})
}

func (s *Server) handleAdminAddWord(w http.ResponseWriter, r *http.Request) {
	var req struct {
		Word     string              `json:"word"`
		Severity domain.WordSeverity `json:"severity"`
		Note     string              `json:"note"`
	}
	if err := decodeJSONStrict(w, r, 4096, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "请求格式不正确。")
		return
	}
	word := strings.TrimSpace(req.Word)
	if word == "" || !req.Severity.Valid() {
		writeError(w, http.StatusBadRequest, domain.ErrCodeValidationFailed, "词条或等级无效。")
		return
	}
	now := s.nowFn().Unix()
	rec, err := s.store.AddBlockedWord(r.Context(), word, req.Severity, strings.TrimSpace(req.Note), now)
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "添加失败。")
		return
	}
	s.reloadWords(r.Context())
	s.store.AppendAuditLog(r.Context(), "ADD_WORD", "WORD", strconv.FormatInt(rec.ID, 10), auditResult(r, string(rec.Severity)), now)
	writeJSON(w, http.StatusCreated, rec)
}

func (s *Server) handleAdminDeleteWord(w http.ResponseWriter, r *http.Request) {
	id, err := strconv.ParseInt(r.PathValue("id"), 10, 64)
	if err != nil || id <= 0 {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "词条 ID 无效。")
		return
	}
	if err := s.store.DeleteBlockedWord(r.Context(), id); err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "删除失败。")
		return
	}
	s.reloadWords(r.Context())
	s.store.AppendAuditLog(r.Context(), "DEL_WORD", "WORD", strconv.FormatInt(id, 10), auditResult(r, "OK"), s.nowFn().Unix())
	writeJSON(w, http.StatusOK, map[string]any{"deleted": true})
}

func (s *Server) handleAdminListBans(w http.ResponseWriter, r *http.Request) {
	bans, err := s.store.ListSourceBans(r.Context(), s.nowFn().Unix())
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "封禁列表读取失败。")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"items": bans})
}

func (s *Server) handleAdminAddBan(w http.ResponseWriter, r *http.Request) {
	var req struct {
		TargetHash string          `json:"targetHash"`
		Scope      domain.BanScope `json:"scope"`
		Reason     string          `json:"reason"`
		Hours      int             `json:"hours"`
	}
	if err := decodeJSONStrict(w, r, 4096, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "请求格式不正确。")
		return
	}
	if len(req.TargetHash) != 64 || !req.Scope.Valid() {
		writeError(w, http.StatusBadRequest, domain.ErrCodeValidationFailed, "摘要或作用域无效。")
		return
	}
	hours := req.Hours
	if hours <= 0 {
		hours = 24
	}
	if hours > 24*30 {
		hours = 24 * 30
	}
	now := s.nowFn().Unix()
	ban := store.SourceBan{
		TargetHash: strings.ToLower(req.TargetHash),
		Scope:      req.Scope,
		Reason:     strings.TrimSpace(req.Reason),
		ExpiresAt:  now + int64(hours)*3600,
		CreatedAt:  now,
	}
	if err := s.store.UpsertSourceBan(r.Context(), ban); err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "添加封禁失败。")
		return
	}
	s.store.AppendAuditLog(r.Context(), "ADD_BAN", string(ban.Scope), ban.TargetHash[:8], auditResult(r, "OK"), now)
	writeJSON(w, http.StatusCreated, ban)
}

func (s *Server) handleAdminDeleteBan(w http.ResponseWriter, r *http.Request) {
	hash := strings.ToLower(strings.TrimSpace(r.PathValue("hash")))
	if len(hash) != 64 {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "摘要无效。")
		return
	}
	if err := s.store.DeleteSourceBan(r.Context(), hash); err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "移除封禁失败。")
		return
	}
	s.store.AppendAuditLog(r.Context(), "DEL_BAN", "BAN", hash[:8], auditResult(r, "OK"), s.nowFn().Unix())
	writeJSON(w, http.StatusOK, map[string]any{"deleted": true})
}

func (s *Server) handleAdminGetSettings(w http.ResponseWriter, r *http.Request) {
	st, err := s.store.GetSettings(r.Context())
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "参数读取失败。")
		return
	}
	writeJSON(w, http.StatusOK, st)
}

func (s *Server) handleAdminUpdateSettings(w http.ResponseWriter, r *http.Request) {
	var st store.SystemSettings
	if err := decodeJSONStrict(w, r, 4096, &st); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "请求格式不正确。")
		return
	}
	if !st.ServiceMode.Valid() ||
		st.PoWDifficulty < 8 || st.PoWDifficulty > 26 ||
		st.SMTPDailyCap < 0 || st.SMTPDailyCap > 100000 ||
		st.ReportFoldThreshold < 1 || st.ReportFoldThreshold > 20 ||
		st.ImageModDailyCap < 0 || st.ImageModDailyCap > 100000 ||
		st.ImageModMonthlyCap < 0 || st.ImageModMonthlyCap > 1000000 {
		writeError(w, http.StatusBadRequest, domain.ErrCodeValidationFailed, "参数超出允许范围。")
		return
	}
	now := s.nowFn().Unix()
	if err := s.store.UpdateSettings(r.Context(), st, now); err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "参数保存失败。")
		return
	}
	s.store.AppendAuditLog(r.Context(), "UPDATE_SETTINGS", "SYSTEM", string(st.ServiceMode), auditResult(r, "OK"), now)
	writeJSON(w, http.StatusOK, st)
}

func (s *Server) handleAdminAuditLogs(w http.ResponseWriter, r *http.Request) {
	logs, err := s.store.ListAuditLogs(r.Context(), 100)
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "日志读取失败。")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"items": logs})
}
