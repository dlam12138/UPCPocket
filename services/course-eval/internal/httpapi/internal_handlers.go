package httpapi

import (
	"errors"
	"net/http"
	"strings"

	"github.com/dlam12138/UPCPocket/services/common/hubauth"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/domain"
)

func isLowerHex64(s string) bool {
	if len(s) != 64 {
		return false
	}
	for i := 0; i < 64; i++ {
		c := s[i]
		if !((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f')) {
			return false
		}
	}
	return true
}

func (s *Server) handleInternalRevokeAuth(w http.ResponseWriter, r *http.Request) {
	if s.commVerifier == nil {
		http.NotFound(w, r)
		return
	}
	if _, err := s.commVerifier.VerifyRequest(r); err != nil {
		status := http.StatusUnauthorized
		if errors.Is(err, hubauth.ErrNonLoopback) {
			status = http.StatusForbidden
		}
		writeError(w, status, domain.ErrCodeAuthRequired, "内部认证签名无效。")
		return
	}
	var req struct {
		Scope     string `json:"scope"`
		UserID    string `json:"userId"`
		TokenHash string `json:"tokenHash"`
		Reason    string `json:"reason"`
	}
	if err := decodeJSONStrict(w, r, 4096, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "请求格式不正确。")
		return
	}
	reason := strings.ToUpper(strings.TrimSpace(req.Reason))
	switch reason {
	case "LOGOUT", "LOGOUT_ALL", "PASSWORD_RESET", "USER_BANNED", "USER_STATUS_CHANGED", "USER_PURGED":
	default:
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "撤销原因无效。")
		return
	}
	scope := strings.ToUpper(strings.TrimSpace(req.Scope))
	switch scope {
	case "USER":
		userID := strings.TrimSpace(req.UserID)
		if req.TokenHash != "" || domain.ValidateSafeID(userID) != nil {
			writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "用户撤销参数无效。")
			return
		}
		if s.auth != nil {
			s.auth.InvalidateUser(userID)
		}
	case "TOKEN":
		hash := strings.TrimSpace(req.TokenHash)
		if req.UserID != "" || !isLowerHex64(hash) {
			writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "令牌撤销参数无效。")
			return
		}
		if s.auth != nil {
			s.auth.InvalidateTokenHash(hash)
		}
	default:
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "撤销范围无效。")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"revoked": true, "scope": scope})
}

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
