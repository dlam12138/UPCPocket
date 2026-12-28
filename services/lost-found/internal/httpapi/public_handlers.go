package httpapi

import (
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"mime"
	"net/http"
	"strconv"
	"strings"
	"time"
	"unicode/utf8"

	"github.com/dlam12138/UPCPocket/services/lost-found/internal/domain"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/media"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/moderation"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/security"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/store"
)

func (s *Server) handleHealth(w http.ResponseWriter, r *http.Request) {
	if err := s.store.Ping(r.Context()); err != nil {
		writeJSONError(w, http.StatusServiceUnavailable, domain.ErrInternalError, "数据库暂不可用", 0)
		return
	}
	writeJSON(w, http.StatusOK, map[string]string{"status": "ok"})
}

func (s *Server) handleMeta(w http.ResponseWriter, r *http.Request) {
	ipHash, subnetHash := s.clientHashes(r)
	if !s.allowRules(w, r, ipHash, subnetHash, []security.Rule{ruleListIP}, ruleListSubnet) {
		return
	}
	settings, err := s.store.GetSettings(r.Context())
	if err != nil {
		writeJSONError(w, http.StatusInternalServerError, domain.ErrInternalError, "读取配置失败", 0)
		return
	}
	diskOK := s.media.CheckQuota(settings.DiskQuotaBytes, 256*1024)
	imagesAllowed := s.cfg.MaxImagesPerPost > 0 &&
		settings.ServiceMode != domain.ServiceModeReadOnly &&
		settings.ServiceMode != domain.ServiceModeTextOnly &&
		diskOK

	writeJSON(w, http.StatusOK, map[string]any{
		"serviceMode":   settings.ServiceMode,
		"imagesAllowed": imagesAllowed,
		"maxImages":     s.cfg.MaxImagesPerPost,
		"categories":    domain.AllCategories,
		"campuses":      domain.AllCampuses,
		"powDifficulty": settings.PoWDifficulty,
		"retentionDays": s.cfg.RetentionDays,
	})
}

func (s *Server) handleChallenge(w http.ResponseWriter, r *http.Request) {
	ipHash, subnetHash := s.clientHashes(r)
	now := s.nowFn().Unix()
	if banned, err := s.store.IsSourceBanned(r.Context(), ipHash, subnetHash, now); err == nil && banned {
		writeJSONError(w, http.StatusForbidden, domain.ErrSourceBanned, "当前来源已被临时限制", 0)
		return
	}
	if !s.allowRules(w, r, ipHash, subnetHash, []security.Rule{ruleChalIP}, ruleChalSubnet) {
		return
	}
	settings, err := s.store.GetSettings(r.Context())
	if err != nil {
		writeJSONError(w, http.StatusInternalServerError, domain.ErrInternalError, "获取验证挑战失败", 0)
		return
	}
	if settings.ServiceMode == domain.ServiceModeReadOnly {
		writeJSONError(w, http.StatusServiceUnavailable, domain.ErrServiceReadOnly, "服务当前处于只读维护状态", 0)
		return
	}
	chal := s.pow.Issue(settings.PoWDifficulty)
	writeJSON(w, http.StatusOK, chal)
}

func (s *Server) handleListPosts(w http.ResponseWriter, r *http.Request) {
	ipHash, subnetHash := s.clientHashes(r)
	if !s.allowRules(w, r, ipHash, subnetHash, []security.Rule{ruleListIP}, ruleListSubnet) {
		return
	}
	q := r.URL.Query()
	rawType := strings.TrimSpace(q.Get("type"))
	if rawType != "" && !domain.PostType(rawType).Valid() {
		writeJSONError(w, http.StatusBadRequest, domain.ErrInvalidRequest, "无效的帖子类型", 0)
		return
	}
	rawCampus := strings.TrimSpace(q.Get("campus"))
	if rawCampus != "" && !domain.Campus(rawCampus).Valid() {
		writeJSONError(w, http.StatusBadRequest, domain.ErrInvalidRequest, "无效的校区筛选", 0)
		return
	}
	rawCategory := strings.TrimSpace(q.Get("category"))
	if rawCategory != "" && !domain.Category(rawCategory).Valid() {
		writeJSONError(w, http.StatusBadRequest, domain.ErrInvalidRequest, "无效的物品分类", 0)
		return
	}
	keyword := strings.TrimSpace(q.Get("q"))
	if utf8.RuneCountInString(keyword) > 32 {
		writeJSONError(w, http.StatusBadRequest, domain.ErrInvalidRequest, "搜索关键词最多 32 个字", 0)
		return
	}
	limit := 20
	if rawLimit := strings.TrimSpace(q.Get("limit")); rawLimit != "" {
		n, err := strconv.Atoi(rawLimit)
		if err != nil || n < 1 || n > 30 {
			writeJSONError(w, http.StatusBadRequest, domain.ErrInvalidRequest, "limit 须在 1–30 之间", 0)
			return
		}
		limit = n
	}

	items, nextCursor, err := s.store.ListPublicPosts(r.Context(), store.ListPublicParams{
		Type:     rawType,
		Campus:   rawCampus,
		Category: rawCategory,
		Query:    keyword,
		Cursor:   strings.TrimSpace(q.Get("cursor")),
		Limit:    limit,
		Now:      s.nowFn().Unix(),
	})
	if err != nil {
		writeJSONError(w, http.StatusInternalServerError, domain.ErrInternalError, "查询列表失败", 0)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"items":      items,
		"nextCursor": nextCursor,
	})
}

func (s *Server) handleGetPost(w http.ResponseWriter, r *http.Request) {
	ipHash, subnetHash := s.clientHashes(r)
	if !s.allowRules(w, r, ipHash, subnetHash, []security.Rule{ruleDetailMinIP, ruleDetailHourIP}, ruleDetailSubnet) {
		return
	}
	id := r.PathValue("id")
	if !security.IsValidUUID(id) {
		writeJSONError(w, http.StatusBadRequest, domain.ErrInvalidRequest, "无效的信息编号", 0)
		return
	}
	detail, err := s.store.GetPublicPost(r.Context(), id, s.nowFn().Unix())
	if errors.Is(err, store.ErrExpired) {
		writeJSONError(w, http.StatusGone, domain.ErrPostExpired, "该信息已超过 7 天并失效", 0)
		return
	}
	if errors.Is(err, store.ErrNotFound) {
		writeJSONError(w, http.StatusNotFound, domain.ErrPostNotFound, "未找到该信息", 0)
		return
	}
	if err != nil {
		writeJSONError(w, http.StatusInternalServerError, domain.ErrInternalError, "读取详情失败", 0)
		return
	}
	writeJSON(w, http.StatusOK, detail)
}

func (s *Server) handleCreatePost(w http.ResponseWriter, r *http.Request) {
	nowTime := s.nowFn()
	now := nowTime.Unix()
	ipHash, subnetHash := s.clientHashes(r)

	settings, err := s.store.GetSettings(r.Context())
	if err != nil {
		writeJSONError(w, http.StatusInternalServerError, domain.ErrInternalError, "读取服务状态失败", 0)
		return
	}
	if settings.ServiceMode == domain.ServiceModeReadOnly {
		drainBoundedBody(r)
		writeJSONError(w, http.StatusServiceUnavailable, domain.ErrServiceReadOnly, "服务当前处于只读维护状态，暂不支持发布", 0)
		return
	}
	if banned, err := s.store.IsSourceBanned(r.Context(), ipHash, subnetHash, now); err == nil && banned {
		drainBoundedBody(r)
		writeJSONError(w, http.StatusForbidden, domain.ErrSourceBanned, "当前来源已被临时限制发布", 0)
		return
	}
	if !s.allowRules(w, r, ipHash, subnetHash, []security.Rule{rulePostAttemptIP}, rulePostAttemptSubnet) {
		drainBoundedBody(r)
		return
	}

	// Verify PoW before parsing large multipart uploads.
	powToken := strings.TrimSpace(r.Header.Get("X-PoW-Challenge"))
	powSol := strings.TrimSpace(r.Header.Get("X-PoW-Solution"))
	if err := s.pow.VerifyAndConsume(powToken, powSol, settings.PoWDifficulty); err != nil {
		drainBoundedBody(r)
		if errors.Is(err, security.ErrPoWExpired) {
			writeJSONError(w, http.StatusBadRequest, domain.ErrPoWExpired, "验证挑战已过期，请重试", 0)
			return
		}
		writeJSONError(w, http.StatusBadRequest, domain.ErrPoWInvalid, "发布验证未通过，请重试", 0)
		return
	}

	ct := r.Header.Get("Content-Type")
	mediaType, _, err := mime.ParseMediaType(ct)
	if err != nil || mediaType != "multipart/form-data" {
		drainBoundedBody(r)
		writeJSONError(w, http.StatusBadRequest, domain.ErrInvalidRequest, "请使用 multipart/form-data 提交", 0)
		return
	}

	r.Body = http.MaxBytesReader(w, r.Body, s.cfg.MaxRequestBodyBytes)
	if err := r.ParseMultipartForm(4 << 20); err != nil {
		var maxErr *http.MaxBytesError
		if errors.As(err, &maxErr) {
			writeJSONError(w, http.StatusRequestEntityTooLarge, domain.ErrImageTooLarge, "上传内容总大小超出上限", 0)
			return
		}
		writeJSONError(w, http.StatusBadRequest, domain.ErrInvalidRequest, "表单格式无效", 0)
		return
	}
	if r.MultipartForm != nil {
		defer r.MultipartForm.RemoveAll()
	}

	payloadStr := ""
	if vals := r.MultipartForm.Value["payload"]; len(vals) > 0 {
		payloadStr = vals[0]
	} else if fhs := r.MultipartForm.File["payload"]; len(fhs) > 0 {
		f, err := fhs[0].Open()
		if err != nil {
			writeJSONError(w, http.StatusBadRequest, domain.ErrInvalidRequest, "无法读取表单内容", 0)
			return
		}
		b, err := io.ReadAll(io.LimitReader(f, 16*1024+1))
		_ = f.Close()
		if err != nil || len(b) > 16*1024 {
			writeJSONError(w, http.StatusBadRequest, domain.ErrInvalidRequest, "表单内容无效", 0)
			return
		}
		payloadStr = string(b)
	}
	if payloadStr == "" || len(payloadStr) > 16*1024 {
		writeJSONError(w, http.StatusBadRequest, domain.ErrInvalidRequest, "缺少有效的表单 JSON 字段", 0)
		return
	}

	var rawInput domain.CreatePostInput
	if err := json.Unmarshal([]byte(payloadStr), &rawInput); err != nil {
		writeJSONError(w, http.StatusBadRequest, domain.ErrInvalidRequest, "表单 JSON 解析失败", 0)
		return
	}
	input, err := domain.ValidateCreatePostInput(rawInput, nowTime)
	if err != nil {
		writeJSONError(w, http.StatusBadRequest, domain.ErrValidationFailed, err.Error(), 0)
		return
	}

	if !s.allowRules(w, r, ipHash, subnetHash, []security.Rule{rulePostHourIP, rulePostDayIP}, rulePostSubnet) {
		return
	}
	recentCount, err := s.store.CountRecentPostsLastHour(r.Context(), now)
	if err != nil {
		writeJSONError(w, http.StatusInternalServerError, domain.ErrInternalError, "服务校验失败", 0)
		return
	}
	if recentCount >= settings.MaxPostsPerHour {
		if s.notifier != nil {
			s.notifier.Send("global_post_cap", "失物招领触发每小时新增上限", fmt.Sprintf("近 1 小时新增已达 %d 条上限，已临时暂停新帖写入。", settings.MaxPostsPerHour))
		}
		writeJSONError(w, http.StatusTooManyRequests, domain.ErrRateLimited, "当前发布人数较多，请稍后再试", 300)
		return
	}

	imgHeaders := r.MultipartForm.File["images"]
	if len(imgHeaders) > s.cfg.MaxImagesPerPost {
		writeJSONError(w, http.StatusBadRequest, domain.ErrImageLimitExceeded, fmt.Sprintf("最多上传 %d 张图片", s.cfg.MaxImagesPerPost), 0)
		return
	}
	if len(imgHeaders) > 0 && settings.ServiceMode == domain.ServiceModeTextOnly {
		writeJSONError(w, http.StatusServiceUnavailable, domain.ErrImagesDisabled, "当前暂不支持上传图片，请先发布纯文字", 0)
		return
	}
	if len(imgHeaders) > 0 && !s.media.CheckQuota(settings.DiskQuotaBytes, 256*1024) {
		if s.notifier != nil {
			s.notifier.Send("disk_quota_full", "失物招领图片空间已满", "图片目录已达配额上限，已拒绝新的带图发布。")
		}
		writeJSONError(w, http.StatusInsufficientStorage, domain.ErrStorageQuotaExceeded, "图片存储空间已满，请先发布纯文字", 0)
		return
	}

	// Zero-cost text screening before any image decoding or paid moderation API call.
	textOutcome := s.textMod.Check(input.Title, input.Description, input.Location, input.Contact, input.PickupLocation)
	if textOutcome == moderation.TextBlock {
		writeJSONError(w, http.StatusBadRequest, domain.ErrContentBlocked, "内容包含敏感信息，请修改后重试", 0)
		return
	}

	needReview := settings.ServiceMode == domain.ServiceModePreReviewAll || textOutcome == moderation.TextReview
	modReason := ""
	if settings.ServiceMode == domain.ServiceModePreReviewAll {
		modReason = "PRE_REVIEW_MODE"
	} else if textOutcome == moderation.TextReview {
		modReason = "TEXT_REVIEW"
	}

	// Process and screen images before touching disk.
	processedImages := make([]media.ProcessedImage, 0, len(imgHeaders))
	imageModResults := make([]moderation.ImageResult, 0, len(imgHeaders))
	for _, fh := range imgHeaders {
		if fh.Size > s.cfg.MaxImageUploadBytes {
			writeJSONError(w, http.StatusRequestEntityTooLarge, domain.ErrImageTooLarge, "单张图片大小不能超过 5 MiB", 0)
			return
		}
		f, err := fh.Open()
		if err != nil {
			writeJSONError(w, http.StatusBadRequest, domain.ErrImageInvalid, "无法读取上传图片", 0)
			return
		}
		rawBytes, readErr := io.ReadAll(io.LimitReader(f, s.cfg.MaxImageUploadBytes+1))
		_ = f.Close()
		if readErr != nil || int64(len(rawBytes)) > s.cfg.MaxImageUploadBytes {
			writeJSONError(w, http.StatusRequestEntityTooLarge, domain.ErrImageTooLarge, "单张图片大小不能超过 5 MiB", 0)
			return
		}
		processed, err := s.media.ProcessUpload(r.Context(), rawBytes)
		if err != nil {
			if errors.Is(err, media.ErrTooLarge) {
				writeJSONError(w, http.StatusRequestEntityTooLarge, domain.ErrImageTooLarge, "单张图片大小不能超过 5 MiB", 0)
				return
			}
			writeJSONError(w, http.StatusBadRequest, domain.ErrImageInvalid, "仅支持有效的 JPEG、PNG 或 WebP 图片", 0)
			return
		}
		modRes := s.imageMod.Evaluate(r.Context(), processed.FullBytes, processed.SHA256, settings.ImageModDailyCap, settings.ImageModMonthlyCap)
		if modRes.Decision == moderation.ImageBlock {
			writeJSONError(w, http.StatusBadRequest, domain.ErrContentBlocked, "图片未通过内容安全检查", 0)
			return
		}
		if modRes.Decision == moderation.ImageReview {
			needReview = true
			if modReason == "" {
				modReason = "IMAGE_REVIEW"
			}
		}
		processedImages = append(processedImages, processed)
		imageModResults = append(imageModResults, modRes)
	}

	stored, err := s.media.SaveBatch(processedImages, nowTime, settings.DiskQuotaBytes)
	if err != nil {
		if errors.Is(err, media.ErrQuotaFull) {
			if s.notifier != nil {
				s.notifier.Send("disk_quota_full", "失物招领图片空间已满", "写入前检测到磁盘已达配额上限。")
			}
			writeJSONError(w, http.StatusInsufficientStorage, domain.ErrStorageQuotaExceeded, "图片存储空间已满，请先发布纯文字", 0)
			return
		}
		writeJSONError(w, http.StatusInternalServerError, domain.ErrInternalError, "保存图片失败", 0)
		return
	}

	var storedPaths []string
	imgRecords := make([]store.PostImageRecord, 0, len(stored))
	for i, st := range stored {
		storedPaths = append(storedPaths, st.StorageRelPath, st.ThumbRelPath)
		imgRecords = append(imgRecords, store.PostImageRecord{
			ID:                 st.Processed.ID,
			SortOrder:          i,
			SHA256:             st.Processed.SHA256,
			MimeType:           st.Processed.MimeType,
			Width:              st.Processed.Width,
			Height:             st.Processed.Height,
			SizeBytes:          int64(len(st.Processed.FullBytes)),
			ThumbSizeBytes:     int64(len(st.Processed.ThumbBytes)),
			StorageRelPath:     st.StorageRelPath,
			ThumbRelPath:       st.ThumbRelPath,
			ModerationState:    string(imageModResults[i].Decision),
			ModerationProvider: imageModResults[i].Provider,
			CreatedAt:          now,
		})
	}

	status := domain.StatusPublished
	notice := "已发布，内容将在 7 天后自动删除"
	if needReview {
		status = domain.StatusPendingReview
		notice = "已提交，正在审核中，可在「我发布的」查看进度"
	}

	postID := security.NewUUID()
	manageToken := security.GenerateManageToken()
	expiresAt := now + int64(s.cfg.RetentionDays)*24*3600

	if err := s.store.CreatePost(r.Context(), store.NewPostParams{
		ID:               postID,
		Input:            input,
		Status:           status,
		ModerationReason: modReason,
		ManageTokenHash:  security.HashManageToken(manageToken),
		IPHash:           ipHash,
		SubnetHash:       subnetHash,
		CreatedAt:        now,
		ExpiresAt:        expiresAt,
		Images:           imgRecords,
	}); err != nil {
		s.media.DeleteRelPaths(storedPaths)
		writeJSONError(w, http.StatusInternalServerError, domain.ErrInternalError, "保存信息失败", 0)
		return
	}

	if status == domain.StatusPendingReview && s.notifier != nil {
		s.notifier.Send("pending_review", "失物招领有新待审信息", fmt.Sprintf("类型 %s，原因 %s，请前往管理台查看。", input.Type, modReason))
	}
	if settings.DiskQuotaBytes > 0 && s.media.UsedBytes()*10 >= settings.DiskQuotaBytes*8 && s.notifier != nil {
		s.notifier.Send("disk_usage_high", "失物招领图片空间接近上限", "图片目录已使用超过 80% 配额。")
	}

	writeJSON(w, http.StatusCreated, map[string]any{
		"id":          postID,
		"status":      status,
		"createdAt":   now,
		"expiresAt":   expiresAt,
		"manageToken": manageToken,
		"notice":      notice,
	})
}

func (s *Server) handleResolvePost(w http.ResponseWriter, r *http.Request) {
	ipHash, subnetHash := s.clientHashes(r)
	if !s.allowRules(w, r, ipHash, subnetHash, []security.Rule{ruleListIP}, ruleListSubnet) {
		return
	}
	id := r.PathValue("id")
	if !security.IsValidUUID(id) {
		writeJSONError(w, http.StatusBadRequest, domain.ErrInvalidRequest, "无效的信息编号", 0)
		return
	}
	token := strings.TrimSpace(r.Header.Get("X-Manage-Token"))
	resolvedAt, err := s.store.ResolvePostByToken(r.Context(), id, token, s.nowFn().Unix())
	switch {
	case errors.Is(err, store.ErrInvalidToken):
		writeJSONError(w, http.StatusForbidden, domain.ErrInvalidManageToken, "管理凭证无效", 0)
	case errors.Is(err, store.ErrExpired):
		writeJSONError(w, http.StatusGone, domain.ErrPostExpired, "该信息已过期", 0)
	case errors.Is(err, store.ErrNotFound):
		writeJSONError(w, http.StatusNotFound, domain.ErrPostNotFound, "未找到该信息", 0)
	case err != nil:
		writeJSONError(w, http.StatusInternalServerError, domain.ErrInternalError, "操作失败", 0)
	default:
		writeJSON(w, http.StatusOK, map[string]any{
			"id":         id,
			"status":     domain.StatusResolved,
			"resolvedAt": resolvedAt,
		})
	}
}

func (s *Server) handleDeletePost(w http.ResponseWriter, r *http.Request) {
	ipHash, subnetHash := s.clientHashes(r)
	if !s.allowRules(w, r, ipHash, subnetHash, []security.Rule{ruleListIP}, ruleListSubnet) {
		return
	}
	id := r.PathValue("id")
	if !security.IsValidUUID(id) {
		writeJSONError(w, http.StatusBadRequest, domain.ErrInvalidRequest, "无效的信息编号", 0)
		return
	}
	token := strings.TrimSpace(r.Header.Get("X-Manage-Token"))
	paths, err := s.store.DeletePostByToken(r.Context(), id, token)
	switch {
	case errors.Is(err, store.ErrInvalidToken):
		writeJSONError(w, http.StatusForbidden, domain.ErrInvalidManageToken, "管理凭证无效", 0)
	case errors.Is(err, store.ErrNotFound):
		writeJSONError(w, http.StatusNotFound, domain.ErrPostNotFound, "未找到该信息", 0)
	case err != nil:
		writeJSONError(w, http.StatusInternalServerError, domain.ErrInternalError, "删除失败", 0)
	default:
		s.media.DeleteRelPaths(paths)
		writeJSON(w, http.StatusOK, map[string]bool{"deleted": true})
	}
}

func (s *Server) handleCreateReport(w http.ResponseWriter, r *http.Request) {
	now := s.nowFn().Unix()
	ipHash, subnetHash := s.clientHashes(r)
	settings, err := s.store.GetSettings(r.Context())
	if err != nil {
		writeJSONError(w, http.StatusInternalServerError, domain.ErrInternalError, "读取服务状态失败", 0)
		return
	}
	if settings.ServiceMode == domain.ServiceModeReadOnly {
		writeJSONError(w, http.StatusServiceUnavailable, domain.ErrServiceReadOnly, "服务当前处于只读维护状态", 0)
		return
	}
	if banned, err := s.store.IsSourceBanned(r.Context(), ipHash, subnetHash, now); err == nil && banned {
		writeJSONError(w, http.StatusForbidden, domain.ErrSourceBanned, "当前来源已被临时限制", 0)
		return
	}
	if !s.allowRules(w, r, ipHash, subnetHash, []security.Rule{ruleReportHourIP}, ruleReportSubnet) {
		return
	}
	id := r.PathValue("id")
	if !security.IsValidUUID(id) {
		writeJSONError(w, http.StatusBadRequest, domain.ErrInvalidRequest, "无效的信息编号", 0)
		return
	}
	powToken := strings.TrimSpace(r.Header.Get("X-PoW-Challenge"))
	powSol := strings.TrimSpace(r.Header.Get("X-PoW-Solution"))
	if err := s.pow.VerifyAndConsume(powToken, powSol, settings.PoWDifficulty); err != nil {
		if errors.Is(err, security.ErrPoWExpired) {
			writeJSONError(w, http.StatusBadRequest, domain.ErrPoWExpired, "验证挑战已过期，请重试", 0)
			return
		}
		writeJSONError(w, http.StatusBadRequest, domain.ErrPoWInvalid, "举报验证未通过，请重试", 0)
		return
	}

	r.Body = http.MaxBytesReader(w, r.Body, 4096)
	var body struct {
		ReasonCode domain.ReportReason `json:"reasonCode"`
		Note       string              `json:"note"`
	}
	if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
		writeJSONError(w, http.StatusBadRequest, domain.ErrInvalidRequest, "请求格式无效", 0)
		return
	}
	note, err := domain.ValidateReportInput(body.ReasonCode, body.Note)
	if err != nil {
		writeJSONError(w, http.StatusBadRequest, domain.ErrValidationFailed, err.Error(), 0)
		return
	}

	folded, err := s.store.CreateReport(r.Context(), id, ipHash, body.ReasonCode, note, settings.ReportFoldThreshold, now)
	switch {
	case errors.Is(err, store.ErrAlreadyReported):
		writeJSONError(w, http.StatusConflict, domain.ErrAlreadyReported, "已举报过该信息", 0)
	case errors.Is(err, store.ErrExpired):
		writeJSONError(w, http.StatusGone, domain.ErrPostExpired, "该信息已过期", 0)
	case errors.Is(err, store.ErrNotFound):
		writeJSONError(w, http.StatusNotFound, domain.ErrPostNotFound, "未找到该信息", 0)
	case err != nil:
		writeJSONError(w, http.StatusInternalServerError, domain.ErrInternalError, "提交举报失败", 0)
	default:
		if folded && s.notifier != nil {
			s.notifier.Send("report_folded", "失物招领信息已被举报折叠", fmt.Sprintf("编号 %s 达到阈值已自动隐藏，请前往管理台复核。", id[:8]))
		}
		writeJSON(w, http.StatusOK, map[string]bool{
			"accepted": true,
			"folded":   folded,
		})
	}
}

func (s *Server) handleMyPostsStatus(w http.ResponseWriter, r *http.Request) {
	ipHash, subnetHash := s.clientHashes(r)
	if !s.allowRules(w, r, ipHash, subnetHash, []security.Rule{ruleListIP}, ruleListSubnet) {
		return
	}
	r.Body = http.MaxBytesReader(w, r.Body, 16*1024)
	var body struct {
		Items []store.MyPostStatusRequest `json:"items"`
	}
	if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
		writeJSONError(w, http.StatusBadRequest, domain.ErrInvalidRequest, "请求格式无效", 0)
		return
	}
	if len(body.Items) > 20 {
		writeJSONError(w, http.StatusBadRequest, domain.ErrValidationFailed, "单次最多查询 20 条记录", 0)
		return
	}
	items, err := s.store.BatchMyPostStatus(r.Context(), body.Items, s.nowFn().Unix())
	if err != nil {
		writeJSONError(w, http.StatusInternalServerError, domain.ErrInternalError, "查询状态失败", 0)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"items": items})
}

func (s *Server) handleGetPublicImage(w http.ResponseWriter, r *http.Request) {
	ipHash, subnetHash := s.clientHashes(r)
	if !s.allowRules(w, r, ipHash, subnetHash, []security.Rule{ruleListIP}, ruleListSubnet) {
		return
	}
	id := r.PathValue("id")
	if !security.IsValidUUID(id) {
		writeJSONError(w, http.StatusBadRequest, domain.ErrInvalidRequest, "无效的图片编号", 0)
		return
	}
	meta, err := s.store.GetImageMeta(r.Context(), id)
	if err != nil || meta.Status != domain.StatusPublished || meta.ExpiresAt <= s.nowFn().Unix() {
		writeJSONError(w, http.StatusNotFound, domain.ErrPostNotFound, "图片不存在或已下架", 0)
		return
	}
	s.serveImageFile(w, r, meta, "no-store")
}

func (s *Server) serveImageFile(w http.ResponseWriter, r *http.Request, meta store.ImageMeta, cacheControl string) {
	size := r.URL.Query().Get("size")
	rel := meta.ThumbRelPath
	if size == "full" {
		rel = meta.StorageRelPath
	}
	f, info, err := s.media.OpenSafe(rel)
	if err != nil {
		writeJSONError(w, http.StatusNotFound, domain.ErrPostNotFound, "图片文件不可用", 0)
		return
	}
	defer f.Close()

	w.Header().Set("Content-Type", "image/jpeg")
	w.Header().Set("X-Content-Type-Options", "nosniff")
	w.Header().Set("Content-Security-Policy", "default-src 'none'")
	w.Header().Set("Content-Disposition", "inline")
	w.Header().Set("Cache-Control", cacheControl)
	modTime := info.ModTime()
	if cacheControl == "no-store" {
		modTime = time.Time{}
	}
	http.ServeContent(w, r, "", modTime, f)
}
