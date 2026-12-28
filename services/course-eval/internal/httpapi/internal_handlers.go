package httpapi

import (
	"errors"
	"net/http"

	"github.com/dlam12138/UPCPocket/services/common/hubauth"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/domain"
)

func (s *Server) handleInternalPurgeUser(w http.ResponseWriter, r *http.Request) {
	if s.commVerifier == nil {
		http.NotFound(w, r)
		return
	}
	claims, err := s.commVerifier.VerifyRequest(r)
	if err != nil {
		status := http.StatusUnauthorized
		if errors.Is(err, hubauth.ErrNonLoopback) {
			status = http.StatusForbidden
		}
		writeError(w, status, domain.ErrCodeAuthRequired, "内部认证签名无效。")
		return
	}
	userID := r.PathValue("id")
	if domain.ValidateSafeID(userID) != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "用户 ID 无效。")
		return
	}
	if err := s.store.PurgeUser(r.Context(), userID, "internal:"+claims.Actor, s.nowFn().Unix()); err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "清理失败。")
		return
	}
	if s.auth != nil {
		s.auth.InvalidateUser(userID)
	}
	s.reloadCatalog(r.Context())
	writeJSON(w, http.StatusOK, map[string]any{"purged": true, "userId": userID})
}
