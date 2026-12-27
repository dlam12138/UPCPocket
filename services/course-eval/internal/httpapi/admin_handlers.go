package httpapi

import (
	"context"
	"errors"
	"io/fs"
	"net/http"
	"strconv"
	"strings"

	"github.com/dlam12138/UPCPocket/services/common/hubauth"
	"github.com/dlam12138/UPCPocket/services/common/hubcontract"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/domain"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/moderation"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/store"
)

type adminActorCtxKey struct{}

func (s *Server) actorFromCtx(r *http.Request) string {
	if v, ok := r.Context().Value(adminActorCtxKey{}).(string); ok && v != "" {
		return v
	}
	return "hub:unknown"
}

func (s *Server) requireAdminScope(minScope string, next http.HandlerFunc) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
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
	}
}

func (s *Server) handleHubPanelJS(w http.ResponseWriter, _ *http.Request) {
	if s.hubPanelFS == nil {
		http.NotFound(w, nil)
		return
	}
	data, err := fs.ReadFile(s.hubPanelFS, "web/hubpanel/hub-panel.js")
	if err != nil {
		w.WriteHeader(http.StatusNotFound)
		return
	}
	w.Header().Set("Content-Type", "application/javascript; charset=utf-8")
	w.WriteHeader(http.StatusOK)
	_, _ = w.Write(data)
}

func (s *Server) handleAdminHubSummary(w http.ResponseWriter, r *http.Request) {
	now := s.nowFn().Unix()
	stats, err := s.store.GetOverviewStats(r.Context(), now)
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "概览读取失败。")
		return
	}
	commentsState := "关闭"
	if stats.Settings.CommentsEnabled {
		commentsState = "开启"
	}
	writeJSON(w, http.StatusOK, hubcontract.Summary{
		ModuleID:          "course-eval",
		Healthy:           s.catalog.Current() != nil,
		ServiceMode:       string(stats.Settings.ServiceMode),
		PendingCount:      stats.PendingReviews + stats.PendingGovernance,
		ReportedCount:     stats.FoldedReviews,
		StorageUsedBytes:  0,
		StorageQuotaBytes: 0,
		Metrics: []hubcontract.MetricItem{
			{Label: "教师 / 开课", Value: strconv.Itoa(stats.TeacherCount) + " / " + strconv.Itoa(stats.OfferingCount)},
			{Label: "已通过评价", Value: strconv.Itoa(stats.ApprovedReviews)},
			{Label: "待处理工单", Value: strconv.Itoa(stats.PendingGovernance)},
			{Label: "文字评论", Value: commentsState},
		},
		ServerTime: now,
	})
}

func (s *Server) handleAdminOverview(w http.ResponseWriter, r *http.Request) {
	stats, err := s.store.GetOverviewStats(r.Context(), s.nowFn().Unix())
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "概览读取失败。")
		return
	}
	writeJSON(w, http.StatusOK, stats)
}

func (s *Server) handleAdminListReviews(w http.ResponseWriter, r *http.Request) {
	q := r.URL.Query()
	status := strings.TrimSpace(q.Get("status"))
	page, _ := parseBoundedInt(q.Get("page"), 0, 0, 10000)
	pageSize, _ := parseBoundedInt(q.Get("pageSize"), 30, 1, 100)
	items, total, err := s.store.ListAdminReviews(r.Context(), status, page, pageSize)
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "读取失败。")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"items": items, "total": total})
}

func (s *Server) handleAdminReviewAction(w http.ResponseWriter, r *http.Request) {
	reviewID := r.PathValue("id")
	if domain.ValidateSafeID(reviewID) != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "评价 ID 无效。")
		return
	}
	var req struct {
		Action string `json:"action"`
		Reason string `json:"reason"`
	}
	if err := decodeJSONStrict(w, r, 4096, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "请求格式不正确。")
		return
	}
	updated, err := s.store.ModerateReview(r.Context(), reviewID, req.Action, req.Reason, s.actorFromCtx(r), s.nowFn().Unix())
	if err != nil {
		s.writeReviewStoreErr(w, err, 0)
		return
	}
	s.reloadCatalog(r.Context())
	writeJSON(w, http.StatusOK, updated)
}

func (s *Server) handleAdminListGovernance(w http.ResponseWriter, r *http.Request) {
	items, err := s.store.ListAdminGovernanceRequests(r.Context(), strings.TrimSpace(r.URL.Query().Get("status")), 100)
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "读取失败。")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"items": items})
}

func (s *Server) handleAdminProcessGovernance(w http.ResponseWriter, r *http.Request) {
	id := r.PathValue("id")
	if domain.ValidateSafeID(id) != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "工单 ID 无效。")
		return
	}
	var req struct {
		Status     domain.GovernanceStatus `json:"status"`
		Resolution string                  `json:"resolution"`
	}
	if err := decodeJSONStrict(w, r, 8192, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "请求格式不正确。")
		return
	}
	if err := s.store.ProcessGovernanceRequest(r.Context(), id, req.Status, req.Resolution, s.actorFromCtx(r), s.nowFn().Unix()); err != nil {
		if errors.Is(err, store.ErrGovernanceNotFound) {
			writeError(w, http.StatusNotFound, domain.ErrCodeGovernanceNotFound, "未找到工单。")
			return
		}
		writeError(w, http.StatusBadRequest, domain.ErrCodeValidationFailed, "状态无效。")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"ok": true})
}

func (s *Server) handleAdminApplyCorrection(w http.ResponseWriter, r *http.Request) {
	id := r.PathValue("id")
	if domain.ValidateSafeID(id) != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "工单 ID 无效。")
		return
	}
	var req struct {
		TargetType  string `json:"targetType"`
		TargetID    string `json:"targetId"`
		Action      string `json:"action"`
		FieldName   string `json:"fieldName"`
		NewValue    string `json:"newValue"`
		SourceBasis string `json:"sourceBasis"`
	}
	if err := decodeJSONStrict(w, r, 8192, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "请求格式不正确。")
		return
	}
	err := s.store.ApplyGovernanceCorrection(r.Context(), store.ApplyCorrectionParams{
		RequestID:   id,
		TargetType:  req.TargetType,
		TargetID:    req.TargetID,
		Action:      req.Action,
		FieldName:   req.FieldName,
		NewValue:    req.NewValue,
		SourceBasis: req.SourceBasis,
		Actor:       s.actorFromCtx(r),
		Now:         s.nowFn().Unix(),
	})
	if err != nil {
		switch {
		case errors.Is(err, store.ErrGovernanceNotFound):
			writeError(w, http.StatusNotFound, domain.ErrCodeGovernanceNotFound, "未找到工单。")
		case errors.Is(err, store.ErrTeacherNotFound):
			writeError(w, http.StatusNotFound, domain.ErrCodeTeacherNotFound, "未找到教师。")
		case errors.Is(err, store.ErrOfferingNotFound):
			writeError(w, http.StatusNotFound, domain.ErrCodeOfferingNotFound, "未找到课程或开课记录。")
		default:
			writeError(w, http.StatusBadRequest, domain.ErrCodeValidationFailed, "纠错参数无效（sourceBasis 至少 10 字）。")
		}
		return
	}
	s.reloadCatalog(r.Context())
	writeJSON(w, http.StatusOK, map[string]any{"applied": true})
}

func (s *Server) handleAdminListCorrections(w http.ResponseWriter, r *http.Request) {
	items, err := s.store.ListDataCorrections(r.Context(), 50)
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "读取失败。")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"items": items})
}

func (s *Server) handleAdminListImportBatches(w http.ResponseWriter, r *http.Request) {
	items, err := s.store.ListImportBatches(r.Context(), 50)
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "读取失败。")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"items": items})
}

func (s *Server) handleAdminListWords(w http.ResponseWriter, r *http.Request) {
	items, err := s.store.ListBlockedWords(r.Context())
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "读取失败。")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"items": items})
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
	norm := moderation.NormalizeText(req.Word)
	if norm == "" || !req.Severity.Valid() {
		writeError(w, http.StatusBadRequest, domain.ErrCodeValidationFailed, "词条或等级无效。")
		return
	}
	item, err := s.store.AddBlockedWord(r.Context(), norm, req.Severity, strings.TrimSpace(req.Note), s.actorFromCtx(r), s.nowFn().Unix())
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "保存失败。")
		return
	}
	s.reloadWords(r.Context())
	writeJSON(w, http.StatusCreated, item)
}

func (s *Server) handleAdminDeleteWord(w http.ResponseWriter, r *http.Request) {
	id, err := strconv.ParseInt(r.PathValue("id"), 10, 64)
	if err != nil || id <= 0 {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "ID 无效。")
		return
	}
	if err := s.store.DeleteBlockedWord(r.Context(), id, s.actorFromCtx(r), s.nowFn().Unix()); err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "删除失败。")
		return
	}
	s.reloadWords(r.Context())
	writeJSON(w, http.StatusOK, map[string]any{"deleted": true})
}

func (s *Server) handleAdminListBans(w http.ResponseWriter, r *http.Request) {
	items, err := s.store.ListSourceBans(r.Context(), s.nowFn().Unix())
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "读取失败。")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"items": items})
}

func (s *Server) handleAdminAddBan(w http.ResponseWriter, r *http.Request) {
	var req struct {
		TargetHash      string          `json:"targetHash"`
		Scope           domain.BanScope `json:"scope"`
		Reason          string          `json:"reason"`
		DurationMinutes int             `json:"durationMinutes"`
	}
	if err := decodeJSONStrict(w, r, 4096, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "请求格式不正确。")
		return
	}
	if req.DurationMinutes <= 0 || req.DurationMinutes > 60*24*30 {
		req.DurationMinutes = 60
	}
	now := s.nowFn().Unix()
	if err := s.store.AddSourceBan(r.Context(), strings.TrimSpace(req.TargetHash), req.Scope, strings.TrimSpace(req.Reason), now+int64(req.DurationMinutes)*60, s.actorFromCtx(r), now); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeValidationFailed, "封禁参数无效。")
		return
	}
	writeJSON(w, http.StatusCreated, map[string]any{"ok": true})
}

func (s *Server) handleAdminDeleteBan(w http.ResponseWriter, r *http.Request) {
	hash := strings.TrimSpace(r.PathValue("hash"))
	if hash == "" {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "哈希无效。")
		return
	}
	if err := s.store.DeleteSourceBan(r.Context(), hash, s.actorFromCtx(r), s.nowFn().Unix()); err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "解除封禁失败。")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"deleted": true})
}

func (s *Server) handleAdminGetSettings(w http.ResponseWriter, r *http.Request) {
	st, err := s.store.GetSettings(r.Context())
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "读取失败。")
		return
	}
	writeJSON(w, http.StatusOK, st)
}

func (s *Server) handleAdminUpdateSettings(w http.ResponseWriter, r *http.Request) {
	var next store.SystemSettings
	if err := decodeJSONStrict(w, r, 8192, &next); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "请求格式不正确。")
		return
	}
	saved, needRebuild, err := s.store.UpdateSettings(r.Context(), next, s.actorFromCtx(r), s.nowFn().Unix())
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeValidationFailed, "参数超出允许范围。")
		return
	}
	if needRebuild {
		s.reloadCatalog(r.Context())
	} else {
		// Always refresh snapshot so Meta() reflects hot comment toggle immediately.
		s.reloadCatalog(r.Context())
	}
	writeJSON(w, http.StatusOK, saved)
}

func (s *Server) handleAdminAuditLogs(w http.ResponseWriter, r *http.Request) {
	limit, _ := parseBoundedInt(r.URL.Query().Get("limit"), 50, 1, 200)
	items, err := s.store.ListAuditLogs(r.Context(), limit)
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "读取失败。")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"items": items})
}

func (s *Server) handleAdminReloadCatalog(w http.ResponseWriter, r *http.Request) {
	s.reloadCatalog(r.Context())
	snap := s.catalog.Current()
	var ver int64
	if snap != nil {
		ver = snap.Version
	}
	writeJSON(w, http.StatusOK, map[string]any{"reloaded": true, "catalogVersion": ver})
}
