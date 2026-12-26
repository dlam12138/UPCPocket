package httpapi

import (
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"strconv"
	"strings"
	"time"

	"github.com/dlam12138/UPCPocket/services/dining/internal/domain"
	"github.com/dlam12138/UPCPocket/services/dining/internal/media"
	"github.com/dlam12138/UPCPocket/services/dining/internal/moderation"
	"github.com/dlam12138/UPCPocket/services/dining/internal/security"
	"github.com/dlam12138/UPCPocket/services/dining/internal/store"
)

var (
	ruleReviewUser1h  = security.Rule{Name: "rev_user_1h", Limit: 5, Window: time.Hour}
	ruleReviewUser24h = security.Rule{Name: "rev_user_24h", Limit: 15, Window: 24 * time.Hour}
	ruleReviewSub1h   = security.Rule{Name: "rev_sub_1h", Limit: 40, Window: time.Hour}

	ruleInteractUser1m = security.Rule{Name: "int_user_1m", Limit: 30, Window: time.Minute}
	ruleInteractSub1m  = security.Rule{Name: "int_sub_1m", Limit: 120, Window: time.Minute}

	ruleReportUser1h = security.Rule{Name: "rep_user_1h", Limit: 10, Window: time.Hour}
	ruleReportSub1h  = security.Rule{Name: "rep_sub_1h", Limit: 30, Window: time.Hour}
)

type parsedReviewMultipart struct {
	input    domain.ReviewInput
	rawFiles [][]byte
}

func (s *Server) parseReviewMultipart(w http.ResponseWriter, r *http.Request) (parsedReviewMultipart, bool) {
	r.Body = http.MaxBytesReader(w, r.Body, s.cfg.MaxRequestBodyBytes)
	if err := r.ParseMultipartForm(4 * 1024 * 1024); err != nil {
		writeError(w, http.StatusRequestEntityTooLarge, domain.ErrCodeImageTooLarge, "请求体过大或格式不正确。")
		return parsedReviewMultipart{}, false
	}
	if r.MultipartForm != nil {
		defer func() { _ = r.MultipartForm.RemoveAll() }()
	}

	payloadStr := strings.TrimSpace(r.FormValue("payload"))
	if payloadStr == "" {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "缺少评价内容 payload。")
		return parsedReviewMultipart{}, false
	}
	var in domain.ReviewInput
	dec := json.NewDecoder(strings.NewReader(payloadStr))
	dec.DisallowUnknownFields()
	if err := dec.Decode(&in); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "评价 JSON 格式不正确。")
		return parsedReviewMultipart{}, false
	}
	if err := domain.ValidateReviewInput(&in); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeValidationFailed, "评分需为 1–5 星，正文需为 5–500 字。")
		return parsedReviewMultipart{}, false
	}

	var rawFiles [][]byte
	if r.MultipartForm != nil {
		headers := r.MultipartForm.File["images"]
		if len(headers) > s.cfg.MaxImagesPerReview {
			writeError(w, http.StatusBadRequest, domain.ErrCodeImageLimitExceeded, fmt.Sprintf("最多上传 %d 张图片。", s.cfg.MaxImagesPerReview))
			return parsedReviewMultipart{}, false
		}
		for _, fh := range headers {
			if fh.Size > s.cfg.MaxImageUploadBytes {
				writeError(w, http.StatusRequestEntityTooLarge, domain.ErrCodeImageTooLarge, "单张图片不能超过 5 MiB。")
				return parsedReviewMultipart{}, false
			}
			f, err := fh.Open()
			if err != nil {
				writeError(w, http.StatusBadRequest, domain.ErrCodeImageInvalid, "图片读取失败。")
				return parsedReviewMultipart{}, false
			}
			data, err := io.ReadAll(io.LimitReader(f, s.cfg.MaxImageUploadBytes+1))
			_ = f.Close()
			if err != nil || int64(len(data)) > s.cfg.MaxImageUploadBytes {
				writeError(w, http.StatusRequestEntityTooLarge, domain.ErrCodeImageTooLarge, "单张图片不能超过 5 MiB。")
				return parsedReviewMultipart{}, false
			}
			rawFiles = append(rawFiles, data)
		}
	}
	return parsedReviewMultipart{input: in, rawFiles: rawFiles}, true
}

func (s *Server) moderateAndStoreImages(w http.ResponseWriter, r *http.Request, rawFiles [][]byte, settings store.SystemSettings, now time.Time) (stored []store.ReviewImageRecord, relPaths []string, outcome domain.ReviewStatus, modReason string, ok bool) {
	outcome = domain.ReviewStatusPublished
	if len(rawFiles) == 0 {
		return nil, nil, outcome, "", true
	}
	if settings.ServiceMode == domain.ServiceModeTextOnly || s.cfg.MaxImagesPerReview == 0 {
		writeError(w, http.StatusForbidden, domain.ErrCodeImagesDisabled, "当前仅开放纯文字评价。")
		return nil, nil, "", "", false
	}

	processed := make([]media.ProcessedImage, 0, len(rawFiles))
	for _, raw := range rawFiles {
		img, err := s.reviewMedia.ProcessUpload(r.Context(), raw, true)
		if err != nil {
			if errors.Is(err, media.ErrTooLarge) {
				writeError(w, http.StatusRequestEntityTooLarge, domain.ErrCodeImageTooLarge, "单张图片超出大小限制。")
				return nil, nil, "", "", false
			}
			writeError(w, http.StatusBadRequest, domain.ErrCodeImageInvalid, "图片格式不受支持或尺寸异常。")
			return nil, nil, "", "", false
		}
		processed = append(processed, img)
	}

	// Screen images before saving permanently.
	imgModStates := make([]moderation.ImageResult, len(processed))
	for i, p := range processed {
		res := s.imageMod.Evaluate(r.Context(), p.FullBytes, p.SHA256, settings.ImageModDailyCap, settings.ImageModMonthlyCap)
		imgModStates[i] = res
		if res.Decision == moderation.ImageBlock {
			writeError(w, http.StatusBadRequest, domain.ErrCodeContentBlocked, "图片未通过内容安全审核。")
			return nil, nil, "", "", false
		}
		if res.Decision == moderation.ImageReview {
			outcome = domain.ReviewStatusPendingReview
			modReason = "IMAGE_MOD_REVIEW"
		}
	}

	saved, err := s.reviewMedia.SaveBatch(processed, now)
	if err != nil {
		if errors.Is(err, media.ErrQuotaFull) {
			writeError(w, http.StatusInsufficientStorage, domain.ErrCodeStorageQuotaExceeded, "评价图存储已满，请暂时提交纯文字评价。")
			return nil, nil, "", "", false
		}
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "图片保存失败。")
		return nil, nil, "", "", false
	}

	stored = make([]store.ReviewImageRecord, 0, len(saved))
	relPaths = make([]string, 0, len(saved)*2)
	for i, sv := range saved {
		relPaths = append(relPaths, sv.StorageRelPath, sv.ThumbRelPath)
		stored = append(stored, store.ReviewImageRecord{
			ID:                 sv.Processed.ID,
			SHA256:             sv.Processed.SHA256,
			MimeType:           sv.Processed.MimeType,
			Width:              sv.Processed.Width,
			Height:             sv.Processed.Height,
			SizeBytes:          int64(len(sv.Processed.FullBytes)),
			ThumbSizeBytes:     int64(len(sv.Processed.ThumbBytes)),
			StorageRelPath:     sv.StorageRelPath,
			ThumbRelPath:       sv.ThumbRelPath,
			ModerationState:    string(imgModStates[i].Decision),
			ModerationProvider: imgModStates[i].Provider,
		})
	}
	return stored, relPaths, outcome, modReason, true
}

func (s *Server) handleCreateReview(w http.ResponseWriter, r *http.Request) {
	u, _, ok := s.requireUser(w, r, true)
	if !ok {
		return
	}
	_, ipHash, subnetHash := s.callerHashes(r)
	settings, ok := s.checkNotReadOnly(w, r)
	if !ok || !s.checkSourceBanned(w, r, ipHash, subnetHash) {
		return
	}
	stallID := r.PathValue("id")
	if !domain.IsValidSlugID(stallID) {
		writeError(w, http.StatusNotFound, domain.ErrCodeStallNotFound, "档口不存在。")
		return
	}
	if !s.checkRate(w, ruleReviewUser1h, u.ID) ||
		!s.checkRate(w, ruleReviewUser24h, u.ID) ||
		!s.checkRate(w, ruleReviewSub1h, subnetHash) {
		return
	}

	parsed, ok := s.parseReviewMultipart(w, r)
	if !ok {
		return
	}

	status := domain.ReviewStatusPublished
	reason := ""
	if settings.ServiceMode == domain.ServiceModePreReviewAll {
		status = domain.ReviewStatusPendingReview
		reason = "PRE_REVIEW_MODE"
	}
	if s.textMatcher != nil {
		switch s.textMatcher.Check(parsed.input.Content, parsed.input.RecommendedDish) {
		case moderation.TextBlock:
			writeError(w, http.StatusBadRequest, domain.ErrCodeContentBlocked, "评价内容包含违规词，请修改后再提交。")
			return
		case moderation.TextReview:
			status = domain.ReviewStatusPendingReview
			reason = "TEXT_REVIEW_WORD"
		}
	}

	nowTime := s.nowFn()
	imgs, createdPaths, imgStatus, imgReason, ok := s.moderateAndStoreImages(w, r, parsed.rawFiles, settings, nowTime)
	if !ok {
		return
	}
	if imgStatus == domain.ReviewStatusPendingReview {
		status = domain.ReviewStatusPendingReview
		if reason == "" {
			reason = imgReason
		}
	}

	rec, summary, err := s.store.CreateReview(r.Context(), store.CreateReviewParams{
		ID:               security.NewUUID(),
		StallID:          stallID,
		UserID:           u.ID,
		TasteScore:       parsed.input.TasteScore,
		ValueScore:       parsed.input.ValueScore,
		SpeedScore:       parsed.input.SpeedScore,
		Content:          parsed.input.Content,
		SpentYuan:        parsed.input.SpentYuan,
		RecommendedDish:  parsed.input.RecommendedDish,
		Status:           status,
		ModerationReason: reason,
		Images:           imgs,
		Now:              nowTime.Unix(),
	})
	if err != nil {
		s.reviewMedia.DeleteRelPaths(createdPaths)
		switch {
		case errors.Is(err, store.ErrStallNotFound):
			writeError(w, http.StatusNotFound, domain.ErrCodeStallNotFound, "档口不存在。")
		case errors.Is(err, store.ErrDuplicateReview):
			writeError(w, http.StatusConflict, domain.ErrCodeDuplicateReview, "你已评价过该档口，请直接编辑原评价。")
		default:
			writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "评价提交失败。")
		}
		return
	}
	if status == domain.ReviewStatusPendingReview {
		s.alert("review_pending", "食堂评价有新待审内容", "有新提交的评价进入人工待审队列。")
	}
	msg := "评价已发布。"
	if status == domain.ReviewStatusPendingReview {
		msg = "已提交，等待审核。"
	}
	writeJSON(w, http.StatusCreated, map[string]any{
		"review":       rec,
		"stallSummary": summary,
		"message":      msg,
	})
}

func (s *Server) handleUpdateReview(w http.ResponseWriter, r *http.Request) {
	u, _, ok := s.requireUser(w, r, true)
	if !ok {
		return
	}
	_, ipHash, subnetHash := s.callerHashes(r)
	settings, ok := s.checkNotReadOnly(w, r)
	if !ok || !s.checkSourceBanned(w, r, ipHash, subnetHash) {
		return
	}
	reviewID := r.PathValue("id")
	if !security.IsValidUUID(reviewID) {
		writeError(w, http.StatusNotFound, domain.ErrCodeReviewNotFound, "评价不存在。")
		return
	}
	if !s.checkRate(w, ruleReviewUser1h, u.ID) || !s.checkRate(w, ruleReviewSub1h, subnetHash) {
		return
	}

	_, ownerID, curStatus, existingImgs, err := s.store.GetReviewForAuthorCheck(r.Context(), reviewID)
	if errors.Is(err, store.ErrReviewNotFound) || curStatus == domain.ReviewStatusRemoved || curStatus == domain.ReviewStatusRejected {
		writeError(w, http.StatusNotFound, domain.ErrCodeReviewNotFound, "评价不存在。")
		return
	}
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "评价读取失败。")
		return
	}
	if ownerID != u.ID {
		writeError(w, http.StatusForbidden, domain.ErrCodeForbidden, "只能修改本人发布的评价。")
		return
	}

	parsed, ok := s.parseReviewMultipart(w, r)
	if !ok {
		return
	}

	existingSet := make(map[string]struct{}, len(existingImgs))
	for _, img := range existingImgs {
		existingSet[img.ID] = struct{}{}
	}
	validKeep := make([]string, 0, len(parsed.input.KeepImageIDs))
	seenKeep := make(map[string]struct{})
	for _, id := range parsed.input.KeepImageIDs {
		if _, exists := existingSet[id]; exists {
			if _, dup := seenKeep[id]; !dup {
				seenKeep[id] = struct{}{}
				validKeep = append(validKeep, id)
			}
		}
	}
	if len(validKeep)+len(parsed.rawFiles) > s.cfg.MaxImagesPerReview {
		writeError(w, http.StatusBadRequest, domain.ErrCodeImageLimitExceeded, fmt.Sprintf("评价图片总数不能超过 %d 张。", s.cfg.MaxImagesPerReview))
		return
	}

	status := domain.ReviewStatusPublished
	reason := ""
	if settings.ServiceMode == domain.ServiceModePreReviewAll {
		status = domain.ReviewStatusPendingReview
		reason = "PRE_REVIEW_MODE"
	}
	if s.textMatcher != nil {
		switch s.textMatcher.Check(parsed.input.Content, parsed.input.RecommendedDish) {
		case moderation.TextBlock:
			writeError(w, http.StatusBadRequest, domain.ErrCodeContentBlocked, "评价内容包含违规词，请修改后再提交。")
			return
		case moderation.TextReview:
			status = domain.ReviewStatusPendingReview
			reason = "TEXT_REVIEW_WORD"
		}
	}

	nowTime := s.nowFn()
	newImgs, createdPaths, imgStatus, imgReason, ok := s.moderateAndStoreImages(w, r, parsed.rawFiles, settings, nowTime)
	if !ok {
		return
	}
	if imgStatus == domain.ReviewStatusPendingReview {
		status = domain.ReviewStatusPendingReview
		if reason == "" {
			reason = imgReason
		}
	}

	rec, summary, droppedPaths, err := s.store.UpdateReview(r.Context(), store.UpdateReviewParams{
		ReviewID:         reviewID,
		UserID:           u.ID,
		TasteScore:       parsed.input.TasteScore,
		ValueScore:       parsed.input.ValueScore,
		SpeedScore:       parsed.input.SpeedScore,
		Content:          parsed.input.Content,
		SpentYuan:        parsed.input.SpentYuan,
		RecommendedDish:  parsed.input.RecommendedDish,
		Status:           status,
		ModerationReason: reason,
		KeepImageIDs:     validKeep,
		NewImages:        newImgs,
		Now:              nowTime.Unix(),
	})
	if err != nil {
		s.reviewMedia.DeleteRelPaths(createdPaths)
		if errors.Is(err, store.ErrForbidden) {
			writeError(w, http.StatusForbidden, domain.ErrCodeForbidden, "只能修改本人发布的评价。")
			return
		}
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "评价更新失败。")
		return
	}
	s.reviewMedia.DeleteRelPaths(droppedPaths)

	msg := "评价已更新。"
	if status == domain.ReviewStatusPendingReview {
		msg = "已提交修改，等待审核。"
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"review":       rec,
		"stallSummary": summary,
		"message":      msg,
	})
}

func (s *Server) handleDeleteReview(w http.ResponseWriter, r *http.Request) {
	u, _, ok := s.requireUser(w, r, false)
	if !ok {
		return
	}
	reviewID := r.PathValue("id")
	if !security.IsValidUUID(reviewID) {
		writeError(w, http.StatusNotFound, domain.ErrCodeReviewNotFound, "评价不存在。")
		return
	}
	summary, paths, err := s.store.DeleteReviewByAuthor(r.Context(), reviewID, u.ID, s.nowFn().Unix())
	if err != nil {
		switch {
		case errors.Is(err, store.ErrForbidden):
			writeError(w, http.StatusForbidden, domain.ErrCodeForbidden, "只能删除本人发布的评价。")
		case errors.Is(err, store.ErrReviewNotFound):
			writeError(w, http.StatusNotFound, domain.ErrCodeReviewNotFound, "评价不存在。")
		default:
			writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "删除失败。")
		}
		return
	}
	s.reviewMedia.DeleteRelPaths(paths)
	writeJSON(w, http.StatusOK, map[string]any{
		"deleted":      true,
		"stallSummary": summary,
	})
}

func (s *Server) handleListMyReviews(w http.ResponseWriter, r *http.Request) {
	u, _, ok := s.requireUser(w, r, false)
	if !ok {
		return
	}
	cursor := strings.TrimSpace(r.URL.Query().Get("cursor"))
	limit := 20
	if raw := strings.TrimSpace(r.URL.Query().Get("limit")); raw != "" {
		if n, err := strconv.Atoi(raw); err == nil && n >= 1 {
			limit = n
		}
	}
	items, nextCursor, err := s.store.ListMyReviews(r.Context(), u.ID, cursor, limit)
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "读取失败。")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"items":      items,
		"nextCursor": nextCursor,
	})
}

func (s *Server) handleLikeReview(w http.ResponseWriter, r *http.Request) {
	s.setReviewLike(w, r, true)
}

func (s *Server) handleUnlikeReview(w http.ResponseWriter, r *http.Request) {
	s.setReviewLike(w, r, false)
}

func (s *Server) setReviewLike(w http.ResponseWriter, r *http.Request, like bool) {
	u, _, ok := s.requireUser(w, r, false)
	if !ok {
		return
	}
	_, _, subnetHash := s.callerHashes(r)
	if !s.checkRate(w, ruleInteractUser1m, u.ID) || !s.checkRate(w, ruleInteractSub1m, subnetHash) {
		return
	}
	reviewID := r.PathValue("id")
	if !security.IsValidUUID(reviewID) {
		writeError(w, http.StatusNotFound, domain.ErrCodeReviewNotFound, "评价不存在。")
		return
	}
	liked, count, err := s.store.SetReviewLike(r.Context(), reviewID, u.ID, like, s.nowFn().Unix())
	if errors.Is(err, store.ErrReviewNotFound) {
		writeError(w, http.StatusNotFound, domain.ErrCodeReviewNotFound, "评价不存在。")
		return
	}
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "操作失败。")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"liked":     liked,
		"likeCount": count,
	})
}

func (s *Server) handleListFavorites(w http.ResponseWriter, r *http.Request) {
	u, _, ok := s.requireUser(w, r, false)
	if !ok {
		return
	}
	ids, err := s.store.ListFavorites(r.Context(), u.ID)
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "收藏读取失败。")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"stallIds": ids})
}

func (s *Server) handleAddFavorite(w http.ResponseWriter, r *http.Request) {
	s.setFavorite(w, r, true)
}

func (s *Server) handleRemoveFavorite(w http.ResponseWriter, r *http.Request) {
	s.setFavorite(w, r, false)
}

func (s *Server) setFavorite(w http.ResponseWriter, r *http.Request, fav bool) {
	u, _, ok := s.requireUser(w, r, false)
	if !ok {
		return
	}
	_, _, subnetHash := s.callerHashes(r)
	if !s.checkRate(w, ruleInteractUser1m, u.ID) || !s.checkRate(w, ruleInteractSub1m, subnetHash) {
		return
	}
	stallID := r.PathValue("stallId")
	if !domain.IsValidSlugID(stallID) {
		writeError(w, http.StatusNotFound, domain.ErrCodeStallNotFound, "档口不存在。")
		return
	}
	err := s.store.SetFavorite(r.Context(), u.ID, stallID, fav, s.nowFn().Unix())
	if errors.Is(err, store.ErrStallNotFound) {
		writeError(w, http.StatusNotFound, domain.ErrCodeStallNotFound, "档口不存在。")
		return
	}
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "收藏操作失败。")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"favorited": fav})
}

func (s *Server) handleReportReview(w http.ResponseWriter, r *http.Request) {
	u, _, ok := s.requireUser(w, r, false)
	if !ok {
		return
	}
	_, ipHash, subnetHash := s.callerHashes(r)
	settings, ok := s.checkNotReadOnly(w, r)
	if !ok || !s.checkSourceBanned(w, r, ipHash, subnetHash) {
		return
	}
	if !s.checkRate(w, ruleReportUser1h, u.ID) || !s.checkRate(w, ruleReportSub1h, subnetHash) {
		return
	}
	reviewID := r.PathValue("id")
	if !security.IsValidUUID(reviewID) {
		writeError(w, http.StatusNotFound, domain.ErrCodeReviewNotFound, "评价不存在。")
		return
	}

	var req struct {
		ReasonCode domain.ReportReason `json:"reasonCode"`
		Note       string              `json:"note"`
	}
	if err := decodeJSONStrict(w, r, 4096, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "请求格式不正确。")
		return
	}
	note, err := domain.ValidateReportInput(req.ReasonCode, req.Note)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeValidationFailed, "请选择有效举报原因。")
		return
	}

	folded, _, err := s.store.ReportReview(r.Context(), reviewID, u.ID, ipHash, req.ReasonCode, note, settings.ReportFoldThreshold, s.nowFn().Unix())
	if err != nil {
		switch {
		case errors.Is(err, store.ErrAlreadyReported):
			writeError(w, http.StatusConflict, domain.ErrCodeAlreadyReported, "你或当前网络已举报过该评价。")
		case errors.Is(err, store.ErrReviewNotFound):
			writeError(w, http.StatusNotFound, domain.ErrCodeReviewNotFound, "评价不存在。")
		default:
			writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "举报提交失败。")
		}
		return
	}
	if folded {
		s.alert("review_folded", "食堂评价触发自动折叠", "有评价因多方举报已自动折叠并移出均分。")
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"accepted": true,
		"folded":   folded,
	})
}
