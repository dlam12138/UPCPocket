package httpapi

import (
	"errors"
	"net/http"
	"strconv"
	"strings"
	"time"
	"unicode/utf8"

	"github.com/dlam12138/UPCPocket/services/course-eval/internal/domain"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/moderation"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/security"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/store"
)

var (
	ruleLikeUser1m   = security.Rule{Name: "like_user_1m", Limit: 30, Window: time.Minute}
	ruleLikeSub1m    = security.Rule{Name: "like_sub_1m", Limit: 120, Window: time.Minute}
	ruleRevSub1h     = security.Rule{Name: "rev_sub_1h", Limit: 40, Window: time.Hour}
	ruleReportUser1h = security.Rule{Name: "rep_user_1h", Limit: 10, Window: time.Hour}
	ruleReportSub1h  = security.Rule{Name: "rep_sub_1h", Limit: 30, Window: time.Hour}
)

func checkRatingVersionHeader(w http.ResponseWriter, r *http.Request) bool {
	if strings.TrimSpace(r.Header.Get("X-Rating-Version")) != strconv.Itoa(domain.RatingVersion) {
		writeError(w, http.StatusBadRequest, domain.ErrCodeRatingVersionMismatch, "评分规则已更新，请升级或刷新页面后重试。")
		return false
	}
	return true
}

func (s *Server) processComment(w http.ResponseWriter, raw *string, settings store.SystemSettings) (clean *string, flags []string, ok bool) {
	if raw == nil || strings.TrimSpace(*raw) == "" {
		return nil, nil, true
	}
	if !settings.CommentsEnabled {
		writeError(w, http.StatusForbidden, domain.ErrCodeCommentsDisabled, "文字评论当前未开放，请仅提交六维评分。")
		return nil, nil, false
	}
	trimmed, err := domain.ValidateComment(*raw, settings.CommentMaxLength)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeValidationFailed, "文字评论长度超出允许范围。")
		return nil, nil, false
	}
	if s.textMatcher != nil {
		switch s.textMatcher.Check(trimmed) {
		case moderation.TextBlock:
			writeError(w, http.StatusBadRequest, domain.ErrCodeContentBlocked, "评论内容包含不支持的词汇，请修改后再提交。")
			return nil, nil, false
		case moderation.TextReview:
			flags = append(flags, "sensitive_review")
		}
	}
	return &trimmed, flags, true
}

func (s *Server) handleCreateReview(w http.ResponseWriter, r *http.Request) {
	_, ipHash, subnetHash := s.callerHashes(r)
	settings, ok := s.checkNotReadOnly(w, r)
	if !ok || !s.checkSourceBanned(w, r, ipHash, subnetHash) {
		return
	}
	if !checkRatingVersionHeader(w, r) {
		return
	}
	u, ok := s.requireUser(w, r, true, true)
	if !ok {
		return
	}
	if !s.checkRate(w, ruleRevSub1h, subnetHash) {
		return
	}
	if !s.verifyPoWIfRequired(w, r, settings) {
		return
	}
	var req struct {
		TeacherID      string               `json:"teacherId"`
		CourseID       string               `json:"courseId"`
		TermID         string               `json:"termId"`
		Dimensions     domain.SixDimensions `json:"dimensions"`
		AssessmentMode *string              `json:"assessmentMode"`
		Comment        *string              `json:"comment"`
	}
	if err := decodeJSONStrict(w, r, 16*1024, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "请求格式不正确。")
		return
	}
	if domain.ValidateSafeID(req.TeacherID) != nil || domain.ValidateSafeID(req.CourseID) != nil || domain.ValidateSafeID(req.TermID) != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "教师、课程或学期标识无效。")
		return
	}
	if err := domain.ValidateSixDimensions(req.Dimensions); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeValidationFailed, "六项评分均为必填，须在 4.0 到 5.0 之间且最多一位小数。")
		return
	}
	assessMode, ok := parseOptionalAssessmentMode(w, req.AssessmentMode)
	if !ok {
		return
	}
	comment, extraFlags, ok := s.processComment(w, req.Comment, settings)
	if !ok {
		return
	}

	view, retrySec, err := s.store.CreateReview(r.Context(), store.CreateReviewParams{
		ID:             security.NewUUID(),
		TeacherID:      req.TeacherID,
		CourseID:       req.CourseID,
		TermID:         req.TermID,
		UserID:         u.ID,
		UserCreatedAt:  u.CreatedAt,
		SubnetHash:     subnetHash,
		Dimensions:     req.Dimensions,
		AssessmentMode: assessMode,
		Comment:        comment,
		ExtraRiskFlags: extraFlags,
		Settings:       settings,
		Now:            s.nowFn().Unix(),
	})
	if err != nil {
		s.writeReviewStoreErr(w, err, retrySec)
		return
	}
	if view.Status == domain.ReviewStatusApproved {
		s.reloadCatalog(r.Context())
	}
	if len(view.RiskFlags) > 0 {
		s.alert("course_eval_risk", "课程评价风控提醒", "新提交评价触发风险标记，请前往 admin-hub 队列复核。")
	}
	msg := "已提交，等待审核。"
	if view.Status == domain.ReviewStatusApproved {
		msg = "评价已生效并计入统计。"
	}
	writeJSON(w, http.StatusCreated, map[string]any{
		"review":  view,
		"message": msg,
	})
}

func (s *Server) handleUpdateReview(w http.ResponseWriter, r *http.Request) {
	_, ipHash, subnetHash := s.callerHashes(r)
	settings, ok := s.checkNotReadOnly(w, r)
	if !ok || !s.checkSourceBanned(w, r, ipHash, subnetHash) {
		return
	}
	if !checkRatingVersionHeader(w, r) {
		return
	}
	reviewID := r.PathValue("id")
	if domain.ValidateSafeID(reviewID) != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "评价 ID 无效。")
		return
	}
	u, ok := s.requireUser(w, r, true, true)
	if !ok {
		return
	}
	if !s.verifyPoWIfRequired(w, r, settings) {
		return
	}
	var req struct {
		Dimensions     domain.SixDimensions `json:"dimensions"`
		AssessmentMode *string              `json:"assessmentMode"`
		Comment        *string              `json:"comment"`
	}
	if err := decodeJSONStrict(w, r, 16*1024, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "请求格式不正确。")
		return
	}
	if err := domain.ValidateSixDimensions(req.Dimensions); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeValidationFailed, "六项评分均为必填，须在 4.0 到 5.0 之间且最多一位小数。")
		return
	}
	assessMode, ok := parseOptionalAssessmentMode(w, req.AssessmentMode)
	if !ok {
		return
	}
	comment, extraFlags, ok := s.processComment(w, req.Comment, settings)
	if !ok {
		return
	}
	view, retrySec, err := s.store.UpdateReview(r.Context(), store.UpdateReviewParams{
		ReviewID:       reviewID,
		UserID:         u.ID,
		UserCreatedAt:  u.CreatedAt,
		SubnetHash:     subnetHash,
		Dimensions:     req.Dimensions,
		AssessmentMode: assessMode,
		Comment:        comment,
		ExtraRiskFlags: extraFlags,
		Settings:       settings,
		Now:            s.nowFn().Unix(),
	})
	if err != nil {
		s.writeReviewStoreErr(w, err, retrySec)
		return
	}
	s.reloadCatalog(r.Context())
	msg := "已重新提交，等待审核。"
	if view.Status == domain.ReviewStatusApproved {
		msg = "修改已生效。"
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"review":  view,
		"message": msg,
	})
}

func parseOptionalAssessmentMode(w http.ResponseWriter, raw *string) (*domain.AssessmentMode, bool) {
	if raw == nil {
		return nil, true
	}
	trimmed := strings.TrimSpace(*raw)
	if trimmed == "" {
		return nil, true
	}
	m := domain.AssessmentMode(trimmed)
	if !m.Valid() {
		writeError(w, http.StatusBadRequest, domain.ErrCodeValidationFailed, "考核方式选项无效。")
		return nil, false
	}
	return &m, true
}

func (s *Server) handleWithdrawReview(w http.ResponseWriter, r *http.Request) {
	reviewID := r.PathValue("id")
	if domain.ValidateSafeID(reviewID) != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "评价 ID 无效。")
		return
	}
	u, ok := s.requireUser(w, r, false, false)
	if !ok {
		return
	}
	if err := s.store.WithdrawReview(r.Context(), reviewID, u.ID, s.nowFn().Unix()); err != nil {
		s.writeReviewStoreErr(w, err, 0)
		return
	}
	s.reloadCatalog(r.Context())
	writeJSON(w, http.StatusOK, map[string]any{"withdrawn": true})
}

func (s *Server) handleListMyReviews(w http.ResponseWriter, r *http.Request) {
	u, ok := s.requireUser(w, r, false, false)
	if !ok {
		return
	}
	q := r.URL.Query()
	page, err := parseBoundedInt(q.Get("page"), 0, 0, 10000)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "分页参数无效。")
		return
	}
	pageSize, err := parseBoundedInt(q.Get("pageSize"), 20, 1, 50)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "分页参数无效。")
		return
	}
	items, total, err := s.store.ListMyReviews(r.Context(), u.ID, page, pageSize)
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "读取失败。")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"items": items, "total": total})
}

func (s *Server) handleSetLike(liked bool) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		_, ipHash, subnetHash := s.callerHashes(r)
		if _, ok := s.checkNotReadOnly(w, r); !ok || !s.checkSourceBanned(w, r, ipHash, subnetHash) {
			return
		}
		reviewID := r.PathValue("id")
		if domain.ValidateSafeID(reviewID) != nil {
			writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "评价 ID 无效。")
			return
		}
		u, ok := s.requireUser(w, r, true, true)
		if !ok {
			return
		}
		if !s.checkRate(w, ruleLikeUser1m, u.ID) || !s.checkRate(w, ruleLikeSub1m, subnetHash) {
			return
		}
		count, err := s.store.SetReviewLike(r.Context(), reviewID, u.ID, liked, s.nowFn().Unix())
		if err != nil {
			s.writeReviewStoreErr(w, err, 0)
			return
		}
		writeJSON(w, http.StatusOK, map[string]any{"liked": liked, "likeCount": count})
	}
}

func (s *Server) handleReportReview(w http.ResponseWriter, r *http.Request) {
	_, ipHash, subnetHash := s.callerHashes(r)
	settings, ok := s.checkNotReadOnly(w, r)
	if !ok || !s.checkSourceBanned(w, r, ipHash, subnetHash) {
		return
	}
	reviewID := r.PathValue("id")
	if domain.ValidateSafeID(reviewID) != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "评价 ID 无效。")
		return
	}
	u, ok := s.requireUser(w, r, false, false)
	if !ok {
		return
	}
	if !s.checkRate(w, ruleReportUser1h, u.ID) || !s.checkRate(w, ruleReportSub1h, subnetHash) {
		return
	}
	if !s.verifyPoWIfRequired(w, r, settings) {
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
	if !req.ReasonCode.Valid() || utf8.RuneCountInString(req.Note) > 300 {
		writeError(w, http.StatusBadRequest, domain.ErrCodeValidationFailed, "举报原因无效或说明过长。")
		return
	}
	folded, cnt, err := s.store.ReportReview(r.Context(), reviewID, u.ID, ipHash, req.ReasonCode, strings.TrimSpace(req.Note), settings.ReportFoldThreshold, s.nowFn().Unix())
	if err != nil {
		s.writeReviewStoreErr(w, err, 0)
		return
	}
	if folded {
		s.reloadCatalog(r.Context())
		s.alert("course_eval_folded", "课程评价自动折叠", "一条评价因举报达阈值已自动折叠并移出公开统计。")
	}
	writeJSON(w, http.StatusOK, map[string]any{"accepted": true, "folded": folded, "reportCount": cnt})
}

func (s *Server) writeReviewStoreErr(w http.ResponseWriter, err error, retrySec int) {
	switch {
	case errors.Is(err, store.ErrOfferingNotFound):
		writeError(w, http.StatusNotFound, domain.ErrCodeOfferingNotFound, "未找到对应的教师开课关系。")
	case errors.Is(err, store.ErrDuplicateReview):
		writeError(w, http.StatusConflict, domain.ErrCodeDuplicateOfferingReview, "你已提交过该课程与学期的有效评价。")
	case errors.Is(err, store.ErrReviewNotFound):
		writeError(w, http.StatusNotFound, domain.ErrCodeReviewNotFound, "未找到对应评价。")
	case errors.Is(err, store.ErrForbidden):
		writeError(w, http.StatusForbidden, domain.ErrCodeForbidden, "无权操作他人评价。")
	case errors.Is(err, store.ErrAlreadyReported):
		writeError(w, http.StatusConflict, domain.ErrCodeAlreadyReported, "你已举报过该条评价。")
	case errors.Is(err, store.ErrRateLimited):
		writeRateLimited(w, time.Duration(retrySec)*time.Second)
	case errors.Is(err, store.ErrDailyLimitExceeded):
		writeRateLimited(w, time.Duration(retrySec)*time.Second)
	case errors.Is(err, domain.ErrValidationFailed):
		writeError(w, http.StatusBadRequest, domain.ErrCodeValidationFailed, "当前状态不允许此操作或参数不合法。")
	default:
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "服务暂时不可用。")
	}
}
