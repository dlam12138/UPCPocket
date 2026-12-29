package httpapi

import (
	"encoding/json"
	"errors"
	"io"
	"net/http"
	"strconv"
	"strings"
	"sync"

	"github.com/dlam12138/UPCPocket/services/admin-hub/internal/config"
	"github.com/dlam12138/UPCPocket/services/admin-hub/internal/rbac"
	"github.com/dlam12138/UPCPocket/services/admin-hub/internal/security"
	"github.com/dlam12138/UPCPocket/services/admin-hub/internal/store"
	"github.com/dlam12138/UPCPocket/services/common/hubauth"
	"github.com/dlam12138/UPCPocket/services/common/hubcontract"
)

type moduleDescriptor struct {
	ID          string `json:"id"`
	Name        string `json:"name"`
	Description string `json:"description"`
	Scope       string `json:"scope,omitempty"`
}

func (s *Server) currentSession(r *http.Request) (store.Session, bool) {
	c, err := r.Cookie(SessionCookieName)
	if err != nil || c.Value == "" {
		return store.Session{}, false
	}
	sess, err := s.store.VerifySession(r.Context(), c.Value, s.nowFn().Unix(), int64(s.cfg.SessionIdleTTL.Seconds()))
	if err != nil {
		return store.Session{}, false
	}
	return sess, true
}

func (s *Server) requireActive(checkCSRF, requireSuper bool, next func(http.ResponseWriter, *http.Request, store.Session)) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		sess, ok := s.currentSession(r)
		if !ok {
			writeError(w, http.StatusUnauthorized, "AUTH_REQUIRED", "请先登录统一管理台。")
			return
		}
		if checkCSRF && !isValidHeaderCSRF(sess.CSRFToken, strings.TrimSpace(r.Header.Get("X-CSRF-Token"))) {
			writeError(w, http.StatusForbidden, "CSRF_FAILED", "CSRF 校验未通过。")
			return
		}
		if sess.User.MustChangePassword {
			writeError(w, http.StatusForbidden, "PASSWORD_CHANGE_REQUIRED", "请先修改初始口令后再操作。")
			return
		}
		if requireSuper && sess.User.GlobalRole != hubcontract.RoleSuperAdmin {
			writeError(w, http.StatusForbidden, "FORBIDDEN", "仅超级管理员可执行此操作。")
			return
		}
		next(w, r, sess)
	}
}

func (s *Server) setSessionCookie(w http.ResponseWriter, rawToken string) {
	http.SetCookie(w, &http.Cookie{
		Name:     SessionCookieName,
		Value:    rawToken,
		Path:     "/",
		HttpOnly: true,
		Secure:   s.cfg.AdminCookieSecure,
		SameSite: http.SameSiteStrictMode,
		MaxAge:   int(s.cfg.SessionMaxTTL.Seconds()),
	})
}

func (s *Server) clearSessionCookie(w http.ResponseWriter) {
	http.SetCookie(w, &http.Cookie{
		Name:     SessionCookieName,
		Value:    "",
		Path:     "/",
		HttpOnly: true,
		Secure:   s.cfg.AdminCookieSecure,
		SameSite: http.SameSiteStrictMode,
		MaxAge:   -1,
	})
}

func (s *Server) authorizedModules(u store.AdminUser) []moduleDescriptor {
	out := make([]moduleDescriptor, 0, len(s.cfg.Modules))
	for _, m := range s.cfg.Modules {
		scope := rbac.EffectiveScope(u.GlobalRole, u.Grants, m.ID)
		if scope == hubcontract.ScopeNone {
			continue
		}
		out = append(out, moduleDescriptor{
			ID:          m.ID,
			Name:        m.Name,
			Description: m.Description,
			Scope:       scope,
		})
	}
	return out
}

func (s *Server) allModulesCatalog() []moduleDescriptor {
	out := make([]moduleDescriptor, 0, len(s.cfg.Modules))
	for _, m := range s.cfg.Modules {
		out = append(out, moduleDescriptor{
			ID:          m.ID,
			Name:        m.Name,
			Description: m.Description,
		})
	}
	return out
}

func (s *Server) sessionPayload(sess store.Session) map[string]any {
	return map[string]any{
		"user": map[string]any{
			"id":                 sess.User.ID,
			"username":           sess.User.Username,
			"displayName":        sess.User.DisplayName,
			"globalRole":         sess.User.GlobalRole,
			"mustChangePassword": sess.User.MustChangePassword,
			"totpEnabled":        sess.User.TotpEnabled,
		},
		"csrfToken": sess.CSRFToken,
		"modules":   s.authorizedModules(sess.User),
	}
}

func (s *Server) handleLogin(w http.ResponseWriter, r *http.Request) {
	var req struct {
		Username string `json:"username"`
		Password string `json:"password"`
		TotpCode string `json:"totpCode"`
	}
	if err := decodeJSONStrict(w, r, 4096, &req); err != nil {
		writeError(w, http.StatusBadRequest, "INVALID_REQUEST", "请求格式不正确。")
		return
	}
	username := strings.TrimSpace(req.Username)
	ipKey := cleanClientIPHash(s, r)
	userKey := "user:" + s.ipHasher.HashString(username)
	if ok, _ := s.loginGuard.Check(ipKey); !ok {
		writeError(w, http.StatusTooManyRequests, "RATE_LIMITED", "登录失败次数过多，请稍后再试。")
		return
	}
	if ok, _ := s.loginGuard.Check(userKey); !ok {
		writeError(w, http.StatusTooManyRequests, "RATE_LIMITED", "该账号临时锁定中，请稍后再试。")
		return
	}

	now := s.nowFn().Unix()
	user, err := s.store.GetAdminByUsername(r.Context(), username)
	if err != nil || user.Status != store.StatusActive || !security.VerifyPassword(req.Password, user.PasswordHash) {
		s.loginGuard.RecordFailure(ipKey)
		s.loginGuard.RecordFailure(userKey)
		s.store.AppendAuditLog(r.Context(), username, "HUB_LOGIN_FAIL", "", "SESSION", "INVALID_CREDENTIALS", now)
		writeError(w, http.StatusUnauthorized, "INVALID_CREDENTIALS", "账号或口令错误，或账号已被禁用。")
		return
	}

	if user.TotpEnabled {
		code := strings.TrimSpace(req.TotpCode)
		if code == "" {
			writeError(w, http.StatusUnauthorized, "TOTP_REQUIRED", "请输入 6 位动态验证码或一次性恢复码。")
			return
		}
		if !s.verifyAndConsumeSecondFactor(r, user, code, now) {
			s.loginGuard.RecordFailure(ipKey)
			s.loginGuard.RecordFailure(userKey)
			s.store.AppendAuditLog(r.Context(), user.Username, "HUB_LOGIN_TOTP_FAIL", "", "SESSION", "INVALID_TOTP", now)
			writeError(w, http.StatusUnauthorized, "INVALID_TOTP", "动态验证码或恢复码无效。")
			return
		}
	}

	s.loginGuard.RecordSuccess(ipKey)
	s.loginGuard.RecordSuccess(userKey)
	rawToken, sess, err := s.store.CreateSession(r.Context(), user.ID, ipKey, now, int64(s.cfg.SessionMaxTTL.Seconds()))
	if err != nil {
		writeError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "创建会话失败。")
		return
	}
	sess.User = user
	s.store.RecordLoginTime(r.Context(), user.ID, now)
	s.store.AppendAuditLog(r.Context(), user.Username, "HUB_LOGIN", "", "SESSION", "OK", now)
	s.setSessionCookie(w, rawToken)
	writeJSON(w, http.StatusOK, s.sessionPayload(sess))
}

func (s *Server) verifyAndConsumeSecondFactor(r *http.Request, user store.AdminUser, code string, now int64) bool {
	if secret, err := security.DecryptTOTPSecret(s.totpKey, user.TotpSecretEnc); err == nil {
		if step, ok := security.VerifyTOTP(secret, code, now, user.TotpLastStep); ok {
			advanced, err := s.store.RecordTOTPStep(r.Context(), user.ID, step, now)
			if err == nil && advanced {
				return true
			}
		}
	}
	var hashes []string
	if err := json.Unmarshal([]byte(user.TotpRecoveryHashes), &hashes); err != nil {
		return false
	}
	rem, ok := security.ConsumeRecoveryCode(code, hashes)
	if !ok {
		return false
	}
	raw, _ := json.Marshal(rem)
	if err := s.store.UpdateRecoveryHashes(r.Context(), user.ID, string(raw), now); err != nil {
		return false
	}
	s.store.AppendAuditLog(r.Context(), user.Username, "HUB_TOTP_RECOVERY_USED", "", user.Username, "REMAINING_"+strconv.Itoa(len(rem)), now)
	return true
}

func (s *Server) handleTOTPSetup(w http.ResponseWriter, r *http.Request, sess store.Session) {
	if len(s.totpKey) != 32 {
		writeError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "2FA 加密密钥未就绪。")
		return
	}
	raw, b32, err := security.GenerateTOTPSecret()
	if err != nil {
		writeError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "生成密钥失败。")
		return
	}
	enc, err := security.EncryptTOTPSecret(s.totpKey, raw)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "加密密钥失败。")
		return
	}
	uri := security.BuildOtpAuthURI("UPC Pocket Admin", sess.User.Username, b32)
	qrDataURL, err := security.GenerateTOTPQRCodeDataURL(uri)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "生成二维码失败。")
		return
	}
	now := s.nowFn().Unix()
	if err := s.store.SetPendingTOTPSecret(r.Context(), sess.User.ID, enc, now); err != nil {
		writeError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "保存密钥失败。")
		return
	}
	s.store.AppendAuditLog(r.Context(), sess.User.Username, "HUB_TOTP_SETUP", "", sess.User.Username, "PENDING", now)
	writeJSON(w, http.StatusOK, map[string]any{
		"secret":       b32,
		"otpauthUri":   uri,
		"qrPngDataUrl": qrDataURL,
	})
}

func (s *Server) handleTOTPEnable(w http.ResponseWriter, r *http.Request, sess store.Session) {
	var req struct {
		Code string `json:"code"`
	}
	if err := decodeJSONStrict(w, r, 2048, &req); err != nil {
		writeError(w, http.StatusBadRequest, "INVALID_REQUEST", "请求格式不正确。")
		return
	}
	user, err := s.store.GetAdminByID(r.Context(), sess.User.ID)
	if err != nil || user.TotpPendingEnc == "" {
		writeError(w, http.StatusBadRequest, "TOTP_NOT_INITIALIZED", "请先生成两步验证密钥。")
		return
	}
	secret, err := security.DecryptTOTPSecret(s.totpKey, user.TotpPendingEnc)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "读取待启用密钥失败。")
		return
	}
	now := s.nowFn().Unix()
	step, ok := security.VerifyTOTP(secret, req.Code, now, 0)
	if !ok {
		writeError(w, http.StatusBadRequest, "INVALID_TOTP", "动态验证码不正确。")
		return
	}
	plain, hashes, err := security.GenerateRecoveryCodes(8)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "生成恢复码失败。")
		return
	}
	hashesJSON, _ := json.Marshal(hashes)
	if err := s.store.EnableTOTP(r.Context(), user.ID, user.TotpPendingEnc, string(hashesJSON), step, now); err != nil {
		writeError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "启用两步验证失败。")
		return
	}
	s.store.AppendAuditLog(r.Context(), user.Username, "HUB_TOTP_ENABLE", "", user.Username, "OK", now)
	writeJSON(w, http.StatusOK, map[string]any{
		"totpEnabled":   true,
		"recoveryCodes": plain,
	})
}

func (s *Server) handleTOTPDisable(w http.ResponseWriter, r *http.Request, sess store.Session) {
	var req struct {
		CurrentPassword string `json:"currentPassword"`
		Code            string `json:"code"`
	}
	if err := decodeJSONStrict(w, r, 4096, &req); err != nil {
		writeError(w, http.StatusBadRequest, "INVALID_REQUEST", "请求格式不正确。")
		return
	}
	user, err := s.store.GetAdminByID(r.Context(), sess.User.ID)
	if err != nil || !security.VerifyPassword(req.CurrentPassword, user.PasswordHash) {
		writeError(w, http.StatusUnauthorized, "INVALID_CREDENTIALS", "当前口令不正确。")
		return
	}
	if !user.TotpEnabled {
		writeJSON(w, http.StatusOK, map[string]any{"totpEnabled": false})
		return
	}
	now := s.nowFn().Unix()
	if !s.verifyAndConsumeSecondFactor(r, user, req.Code, now) {
		writeError(w, http.StatusUnauthorized, "INVALID_TOTP", "动态验证码或恢复码无效。")
		return
	}
	if err := s.store.DisableTOTP(r.Context(), user.ID, true, sess.Hash, now); err != nil {
		writeError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "关闭两步验证失败。")
		return
	}
	s.store.AppendAuditLog(r.Context(), user.Username, "HUB_TOTP_DISABLE", "", user.Username, "OK", now)
	writeJSON(w, http.StatusOK, map[string]any{"totpEnabled": false})
}

func (s *Server) handleResetAdminTOTP(w http.ResponseWriter, r *http.Request, sess store.Session) {
	id := strings.TrimSpace(r.PathValue("id"))
	target, err := s.store.GetAdminByID(r.Context(), id)
	if errors.Is(err, store.ErrNotFound) {
		writeError(w, http.StatusNotFound, "NOT_FOUND", "管理员不存在。")
		return
	}
	if err != nil {
		writeError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "查询管理员失败。")
		return
	}
	now := s.nowFn().Unix()
	if err := s.store.ResetAdminTOTPByID(r.Context(), id, now); err != nil {
		writeError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "重置 2FA 失败。")
		return
	}
	s.store.AppendAuditLog(r.Context(), sess.User.Username, "ADMIN_RESET_TOTP", "", target.Username, "OK", now)
	writeJSON(w, http.StatusOK, map[string]any{"reset": true})
}

func (s *Server) handleLogout(w http.ResponseWriter, r *http.Request) {
	c, err := r.Cookie(SessionCookieName)
	if err != nil || c.Value == "" {
		s.clearSessionCookie(w)
		writeJSON(w, http.StatusOK, map[string]any{"ok": true, "revoked": false, "alreadyExpired": true})
		return
	}
	now := s.nowFn().Unix()
	sess, err := s.store.VerifySession(r.Context(), c.Value, now, int64(s.cfg.SessionIdleTTL.Seconds()))
	if errors.Is(err, store.ErrNotFound) {
		s.clearSessionCookie(w)
		writeJSON(w, http.StatusOK, map[string]any{"ok": true, "revoked": false, "alreadyExpired": true})
		return
	}
	if err != nil {
		writeError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "退出登录失败，无法确认会话状态，请稍后重试。")
		return
	}
	if !isValidHeaderCSRF(sess.CSRFToken, strings.TrimSpace(r.Header.Get("X-CSRF-Token"))) {
		writeError(w, http.StatusForbidden, "CSRF_FAILED", "CSRF 校验未通过。")
		return
	}
	if err := s.store.RevokeSessionByHash(r.Context(), sess.Hash, now); err != nil {
		s.store.AppendAuditLog(r.Context(), sess.User.Username, "HUB_LOGOUT", "", "SESSION", "REVOKE_FAILED", now)
		writeError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "退出登录失败，会话撤销未确认，请稍后重试。")
		return
	}
	s.store.AppendAuditLog(r.Context(), sess.User.Username, "HUB_LOGOUT", "", "SESSION", "OK", now)
	s.clearSessionCookie(w)
	writeJSON(w, http.StatusOK, map[string]any{"ok": true, "revoked": true})
}

func (s *Server) handleSession(w http.ResponseWriter, r *http.Request) {
	sess, ok := s.currentSession(r)
	if !ok {
		writeError(w, http.StatusUnauthorized, "AUTH_REQUIRED", "未登录。")
		return
	}
	writeJSON(w, http.StatusOK, s.sessionPayload(sess))
}

func (s *Server) handleChangeOwnPassword(w http.ResponseWriter, r *http.Request) {
	sess, ok := s.currentSession(r)
	if !ok {
		writeError(w, http.StatusUnauthorized, "AUTH_REQUIRED", "请先登录。")
		return
	}
	if !isValidHeaderCSRF(sess.CSRFToken, strings.TrimSpace(r.Header.Get("X-CSRF-Token"))) {
		writeError(w, http.StatusForbidden, "CSRF_FAILED", "CSRF 校验未通过。")
		return
	}
	var req struct {
		CurrentPassword string `json:"currentPassword"`
		NewPassword     string `json:"newPassword"`
	}
	if err := decodeJSONStrict(w, r, 4096, &req); err != nil {
		writeError(w, http.StatusBadRequest, "INVALID_REQUEST", "请求格式不正确。")
		return
	}
	if err := security.ValidatePasswordPolicy(req.NewPassword); err != nil {
		writeError(w, http.StatusBadRequest, "VALIDATION_FAILED", err.Error())
		return
	}
	if req.NewPassword == req.CurrentPassword {
		writeError(w, http.StatusBadRequest, "VALIDATION_FAILED", "新口令不能与旧口令相同。")
		return
	}
	user, err := s.store.GetAdminByID(r.Context(), sess.User.ID)
	if err != nil || !security.VerifyPassword(req.CurrentPassword, user.PasswordHash) {
		writeError(w, http.StatusUnauthorized, "INVALID_CREDENTIALS", "当前口令不正确。")
		return
	}
	nextHash, err := security.HashPassword(req.NewPassword)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "口令处理失败。")
		return
	}
	now := s.nowFn().Unix()
	if err := s.store.SetPasswordHash(r.Context(), user.ID, nextHash, false, true, "", now); err != nil {
		writeError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "更新口令失败。")
		return
	}
	// Rotate current session token and CSRF token after password change.
	rawToken, nextSess, err := s.store.CreateSession(r.Context(), user.ID, cleanClientIPHash(s, r), now, int64(s.cfg.SessionMaxTTL.Seconds()))
	if err != nil {
		writeError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "重建会话失败。")
		return
	}
	user.MustChangePassword = false
	nextSess.User = user
	s.store.AppendAuditLog(r.Context(), user.Username, "HUB_PASSWORD_CHANGE", "", user.Username, "OK", now)
	s.setSessionCookie(w, rawToken)
	writeJSON(w, http.StatusOK, s.sessionPayload(nextSess))
}

func (s *Server) handleOverview(w http.ResponseWriter, r *http.Request, sess store.Session) {
	authorized := make([]config.ModuleConfig, 0, len(s.cfg.Modules))
	scopes := make(map[string]string)
	for _, m := range s.cfg.Modules {
		scope := rbac.EffectiveScope(sess.User.GlobalRole, sess.User.Grants, m.ID)
		if scope == hubcontract.ScopeNone {
			continue
		}
		authorized = append(authorized, m)
		scopes[m.ID] = scope
	}
	results := make([]map[string]any, len(authorized))
	var wg sync.WaitGroup
	for i, mod := range authorized {
		wg.Add(1)
		go func(idx int, m config.ModuleConfig) {
			defer wg.Done()
			claims := hubauth.Claims{
				Actor: sess.User.Username,
				Role:  sess.User.GlobalRole,
				Scope: scopes[m.ID],
			}
			sum := s.proxy.FetchSummary(r.Context(), m, claims)
			results[idx] = map[string]any{
				"module":  moduleDescriptor{ID: m.ID, Name: m.Name, Description: m.Description, Scope: scopes[m.ID]},
				"summary": sum,
			}
		}(i, mod)
	}
	wg.Wait()
	writeJSON(w, http.StatusOK, map[string]any{"modules": results})
}

func (s *Server) handleModulePanel(w http.ResponseWriter, r *http.Request, sess store.Session) {
	modID := r.PathValue("moduleId")
	mod, ok := s.modules[modID]
	if !ok {
		writeError(w, http.StatusNotFound, "MODULE_NOT_FOUND", "模块不存在。")
		return
	}
	scope := rbac.EffectiveScope(sess.User.GlobalRole, sess.User.Grants, modID)
	if !hubcontract.ScopeAllows(scope, hubcontract.ScopeViewer) {
		writeError(w, http.StatusForbidden, "FORBIDDEN", "无权访问该模块。")
		return
	}
	claims := hubauth.Claims{Actor: sess.User.Username, Role: sess.User.GlobalRole, Scope: scope}
	resp, err := s.proxy.Forward(r.Context(), mod, http.MethodGet, mod.PanelPath, "", "", nil, claims)
	if err != nil {
		writeError(w, http.StatusBadGateway, "UPSTREAM_UNAVAILABLE", "模块服务暂时不可达。")
		return
	}
	if resp.Status != http.StatusOK {
		writeError(w, http.StatusBadGateway, "UPSTREAM_ERROR", "模块面板加载失败。")
		return
	}
	w.Header().Set("Content-Type", "application/javascript; charset=utf-8")
	w.WriteHeader(http.StatusOK)
	_, _ = w.Write(resp.Body)
}

func (s *Server) handleModuleProxy(w http.ResponseWriter, r *http.Request) {
	mutating := isMutatingMethod(r.Method)
	s.requireActive(mutating, false, func(w http.ResponseWriter, r *http.Request, sess store.Session) {
		modID := r.PathValue("moduleId")
		mod, ok := s.modules[modID]
		if !ok {
			writeError(w, http.StatusNotFound, "MODULE_NOT_FOUND", "模块不存在。")
			return
		}
		subpath := "/" + r.PathValue("subpath")
		cleanSub, valid := rbac.ValidateSubpath(subpath)
		if !valid {
			writeError(w, http.StatusBadRequest, "INVALID_PATH", "非法请求路径。")
			return
		}
		scope := rbac.EffectiveScope(sess.User.GlobalRole, sess.User.Grants, modID)
		if scope == hubcontract.ScopeNone {
			writeError(w, http.StatusForbidden, "FORBIDDEN", "无权访问该模块。")
			return
		}
		required, allowed := rbac.AuthorizeModuleRoute(mod, r.Method, cleanSub, scope)
		if !allowed {
			if required == "" {
				writeError(w, http.StatusForbidden, "ROUTE_DENIED", "该管理接口未在统一中台策略中开放。")
				return
			}
			writeError(w, http.StatusForbidden, "FORBIDDEN", "当前权限不足（需要 "+required+"）。")
			return
		}

		var body []byte
		if r.Body != nil {
			raw, err := io.ReadAll(io.LimitReader(r.Body, s.cfg.MaxProxyBodyBytes+1))
			_ = r.Body.Close()
			if err != nil {
				writeError(w, http.StatusBadRequest, "INVALID_REQUEST", "读取请求体失败。")
				return
			}
			if int64(len(raw)) > s.cfg.MaxProxyBodyBytes {
				writeError(w, http.StatusRequestEntityTooLarge, "BODY_TOO_LARGE", "请求体超出上限。")
				return
			}
			body = raw
		}

		upstreamPath := strings.TrimRight(mod.APIPrefix, "/") + cleanSub
		claims := hubauth.Claims{Actor: sess.User.Username, Role: sess.User.GlobalRole, Scope: scope}
		resp, err := s.proxy.Forward(r.Context(), mod, r.Method, upstreamPath, r.URL.RawQuery, r.Header.Get("Content-Type"), body, claims)
		if err != nil {
			writeError(w, http.StatusBadGateway, "UPSTREAM_UNAVAILABLE", "下游模块服务暂时不可达。")
			return
		}
		if mutating {
			s.store.AppendAuditLog(r.Context(), sess.User.Username, "PROXY_"+strings.ToUpper(r.Method), mod.ID, cleanSub, strconv.Itoa(resp.Status), s.nowFn().Unix())
		}
		for k, vals := range resp.Headers {
			for _, v := range vals {
				w.Header().Set(k, v)
			}
		}
		// Never override Hub CSP with weaker downstream CSP.
		w.Header().Set("Content-Security-Policy", hubCSP)
		if strings.HasPrefix(resp.Headers.Get("Content-Type"), "image/") {
			w.Header().Set("Content-Security-Policy", "default-src 'none'")
		}
		w.WriteHeader(resp.Status)
		_, _ = w.Write(resp.Body)
	})(w, r)
}

func (s *Server) handleListAdmins(w http.ResponseWriter, r *http.Request, _ store.Session) {
	users, err := s.store.ListAdmins(r.Context())
	if err != nil {
		writeError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "读取管理员列表失败。")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"items":   users,
		"modules": s.allModulesCatalog(),
	})
}

func (s *Server) validateGrants(grants map[string]string) (map[string]string, error) {
	out := make(map[string]string)
	for modID, scope := range grants {
		if _, ok := s.modules[modID]; !ok {
			return nil, errors.New("包含未注册的模块 ID")
		}
		scope = strings.ToUpper(strings.TrimSpace(scope))
		if scope == "" || scope == hubcontract.ScopeNone {
			continue
		}
		if !hubcontract.ValidGrantScope(scope) {
			return nil, errors.New("模块权限级别无效")
		}
		out[modID] = scope
	}
	return out, nil
}

func (s *Server) handleCreateAdmin(w http.ResponseWriter, r *http.Request, sess store.Session) {
	var req struct {
		Username    string            `json:"username"`
		DisplayName string            `json:"displayName"`
		GlobalRole  string            `json:"globalRole"`
		Grants      map[string]string `json:"grants"`
	}
	if err := decodeJSONStrict(w, r, 16*1024, &req); err != nil {
		writeError(w, http.StatusBadRequest, "INVALID_REQUEST", "请求格式不正确。")
		return
	}
	username := strings.TrimSpace(req.Username)
	display := strings.TrimSpace(req.DisplayName)
	role := strings.ToUpper(strings.TrimSpace(req.GlobalRole))
	if role == "" {
		role = hubcontract.RoleMember
	}
	if !store.ValidUsername(username) {
		writeError(w, http.StatusBadRequest, "VALIDATION_FAILED", "用户名须为 2–32 位字母、数字或 . _ -。")
		return
	}
	if display == "" {
		display = username
	}
	if !hubcontract.ValidRole(role) {
		writeError(w, http.StatusBadRequest, "VALIDATION_FAILED", "角色无效。")
		return
	}
	cleanGrants, err := s.validateGrants(req.Grants)
	if err != nil {
		writeError(w, http.StatusBadRequest, "VALIDATION_FAILED", err.Error())
		return
	}
	pw, err := security.GenerateInitialPassword()
	if err != nil {
		writeError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "生成初始口令失败。")
		return
	}
	hash, err := security.HashPassword(pw)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "加密口令失败。")
		return
	}
	now := s.nowFn().Unix()
	user, err := s.store.CreateAdmin(r.Context(), username, display, hash, role, sess.User.Username, cleanGrants, now)
	if errors.Is(err, store.ErrAlreadyExists) {
		writeError(w, http.StatusConflict, "ALREADY_EXISTS", "用户名已存在。")
		return
	}
	if err != nil {
		writeError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "创建管理员失败。")
		return
	}
	s.store.AppendAuditLog(r.Context(), sess.User.Username, "ADMIN_CREATE", "", user.Username, role, now)
	writeJSON(w, http.StatusCreated, map[string]any{
		"user":            user,
		"initialPassword": pw,
	})
}

func (s *Server) handleUpdateAdmin(w http.ResponseWriter, r *http.Request, sess store.Session) {
	id := strings.TrimSpace(r.PathValue("id"))
	if id == "" {
		writeError(w, http.StatusBadRequest, "INVALID_REQUEST", "无效的管理员 ID。")
		return
	}
	var req struct {
		DisplayName *string           `json:"displayName"`
		GlobalRole  *string           `json:"globalRole"`
		Status      *string           `json:"status"`
		Grants      map[string]string `json:"grants"`
	}
	if err := decodeJSONStrict(w, r, 16*1024, &req); err != nil {
		writeError(w, http.StatusBadRequest, "INVALID_REQUEST", "请求格式不正确。")
		return
	}
	var upd store.AdminUpdate
	if req.DisplayName != nil {
		d := strings.TrimSpace(*req.DisplayName)
		if d == "" {
			writeError(w, http.StatusBadRequest, "VALIDATION_FAILED", "显示名不能为空。")
			return
		}
		upd.DisplayName = &d
	}
	if req.GlobalRole != nil {
		role := strings.ToUpper(strings.TrimSpace(*req.GlobalRole))
		if !hubcontract.ValidRole(role) {
			writeError(w, http.StatusBadRequest, "VALIDATION_FAILED", "角色无效。")
			return
		}
		upd.GlobalRole = &role
	}
	if req.Status != nil {
		st := strings.ToUpper(strings.TrimSpace(*req.Status))
		if st != store.StatusActive && st != store.StatusDisabled {
			writeError(w, http.StatusBadRequest, "VALIDATION_FAILED", "状态无效。")
			return
		}
		upd.Status = &st
	}
	if req.Grants != nil {
		cleanGrants, err := s.validateGrants(req.Grants)
		if err != nil {
			writeError(w, http.StatusBadRequest, "VALIDATION_FAILED", err.Error())
			return
		}
		upd.Grants = cleanGrants
	}
	now := s.nowFn().Unix()
	user, err := s.store.UpdateAdmin(r.Context(), id, upd, sess.User.Username, now)
	if errors.Is(err, store.ErrNotFound) {
		writeError(w, http.StatusNotFound, "NOT_FOUND", "管理员不存在。")
		return
	}
	if errors.Is(err, store.ErrLastSuperAdmin) {
		writeError(w, http.StatusConflict, "LAST_SUPER_ADMIN", "不能禁用或降级最后一个活跃超级管理员。")
		return
	}
	if err != nil {
		writeError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "更新管理员失败。")
		return
	}
	s.store.AppendAuditLog(r.Context(), sess.User.Username, "ADMIN_UPDATE", "", user.Username, user.GlobalRole+"/"+user.Status, now)
	writeJSON(w, http.StatusOK, map[string]any{"user": user})
}

func (s *Server) handleResetAdminPassword(w http.ResponseWriter, r *http.Request, sess store.Session) {
	id := strings.TrimSpace(r.PathValue("id"))
	target, err := s.store.GetAdminByID(r.Context(), id)
	if errors.Is(err, store.ErrNotFound) {
		writeError(w, http.StatusNotFound, "NOT_FOUND", "管理员不存在。")
		return
	}
	if err != nil {
		writeError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "查询管理员失败。")
		return
	}
	pw, err := security.GenerateInitialPassword()
	if err != nil {
		writeError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "生成临时口令失败。")
		return
	}
	hash, err := security.HashPassword(pw)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "加密口令失败。")
		return
	}
	now := s.nowFn().Unix()
	if err := s.store.SetPasswordHash(r.Context(), id, hash, true, true, "", now); err != nil {
		writeError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "重置口令失败。")
		return
	}
	s.store.AppendAuditLog(r.Context(), sess.User.Username, "ADMIN_RESET_PASSWORD", "", target.Username, "OK", now)
	writeJSON(w, http.StatusOK, map[string]any{
		"username":        target.Username,
		"initialPassword": pw,
	})
}

func (s *Server) handleRevokeAdminSessions(w http.ResponseWriter, r *http.Request, sess store.Session) {
	id := strings.TrimSpace(r.PathValue("id"))
	target, err := s.store.GetAdminByID(r.Context(), id)
	if errors.Is(err, store.ErrNotFound) {
		writeError(w, http.StatusNotFound, "NOT_FOUND", "管理员不存在。")
		return
	}
	if err != nil {
		writeError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "查询管理员失败。")
		return
	}
	now := s.nowFn().Unix()
	if err := s.store.RevokeUserSessions(r.Context(), id, now); err != nil {
		writeError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "下线会话失败。")
		return
	}
	s.store.AppendAuditLog(r.Context(), sess.User.Username, "ADMIN_REVOKE_SESSIONS", "", target.Username, "OK", now)
	writeJSON(w, http.StatusOK, map[string]any{"revoked": true})
}

func (s *Server) handleListAuditLogs(w http.ResponseWriter, r *http.Request, _ store.Session) {
	q := r.URL.Query()
	limit := 100
	if raw := q.Get("limit"); raw != "" {
		if n, err := strconv.Atoi(raw); err == nil && n >= 1 && n <= 200 {
			limit = n
		}
	}
	items, err := s.store.ListAuditLogs(r.Context(), q.Get("moduleId"), q.Get("actor"), limit)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "读取审计日志失败。")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"items": items})
}
