package httpapi

import (
	"errors"
	"net/http"

	"github.com/dlam12138/UPCPocket/services/course-eval/internal/domain"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/security"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/store"
)

func (s *Server) handleCreateGovernanceRequest(w http.ResponseWriter, r *http.Request) {
	_, ipHash, subnetHash := s.callerHashes(r)
	settings, ok := s.checkNotReadOnly(w, r)
	if !ok || !s.checkSourceBanned(w, r, ipHash, subnetHash) {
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
		RequestType      domain.GovernanceRequestType `json:"requestType"`
		TargetTeacherID  *string                      `json:"targetTeacherId"`
		TargetCourseID   *string                      `json:"targetCourseId"`
		TargetOfferingID *string                      `json:"targetOfferingId"`
		TargetReviewID   *string                      `json:"targetReviewId"`
		Statement        string                       `json:"statement"`
		EvidenceSummary  string                       `json:"evidenceSummary"`
	}
	if err := decodeJSONStrict(w, r, 16*1024, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "请求格式不正确。")
		return
	}
	rec, err := s.store.CreateGovernanceRequest(r.Context(), store.CreateGovernanceParams{
		ID:               security.NewUUID(),
		RequestType:      req.RequestType,
		RequesterUserID:  u.ID,
		RequesterKind:    string(u.AccountKind),
		TargetTeacherID:  req.TargetTeacherID,
		TargetCourseID:   req.TargetCourseID,
		TargetOfferingID: req.TargetOfferingID,
		TargetReviewID:   req.TargetReviewID,
		Statement:        req.Statement,
		EvidenceSummary:  req.EvidenceSummary,
		Now:              s.nowFn().Unix(),
	})
	if err != nil {
		if errors.Is(err, domain.ErrValidationFailed) {
			writeError(w, http.StatusBadRequest, domain.ErrCodeValidationFailed, "工单类型无效或说明长度需在 5–1000 字。")
			return
		}
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "提交失败。")
		return
	}
	writeJSON(w, http.StatusCreated, rec)
}

func (s *Server) handleListMyGovernanceRequests(w http.ResponseWriter, r *http.Request) {
	u, ok := s.requireUser(w, r, false, false)
	if !ok {
		return
	}
	items, err := s.store.ListMyGovernanceRequests(r.Context(), u.ID, 50)
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "读取失败。")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"items": items})
}

func (s *Server) handleWithdrawGovernanceRequest(w http.ResponseWriter, r *http.Request) {
	reqID := r.PathValue("id")
	if domain.ValidateSafeID(reqID) != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "工单 ID 无效。")
		return
	}
	u, ok := s.requireUser(w, r, false, false)
	if !ok {
		return
	}
	err := s.store.WithdrawGovernanceRequest(r.Context(), reqID, u.ID, s.nowFn().Unix())
	if err != nil {
		switch {
		case errors.Is(err, store.ErrGovernanceNotFound):
			writeError(w, http.StatusNotFound, domain.ErrCodeGovernanceNotFound, "未找到对应工单。")
		case errors.Is(err, store.ErrForbidden):
			writeError(w, http.StatusForbidden, domain.ErrCodeForbidden, "无权操作他人工单。")
		case errors.Is(err, domain.ErrValidationFailed):
			writeError(w, http.StatusBadRequest, domain.ErrCodeValidationFailed, "已结案工单不可撤回。")
		default:
			writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "撤回失败。")
		}
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"withdrawn": true})
}
