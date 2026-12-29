package httpapi

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"io"
	"net/http"
	"net/url"
	"strings"
	"time"

	"github.com/dlam12138/UPCPocket/services/common/hubauth"
	"github.com/dlam12138/UPCPocket/services/common/hubcontract"
	"github.com/dlam12138/UPCPocket/services/dining/internal/domain"
	"github.com/dlam12138/UPCPocket/services/dining/internal/mailer"
	"github.com/dlam12138/UPCPocket/services/dining/internal/moderation"
	"github.com/dlam12138/UPCPocket/services/dining/internal/security"
	"github.com/dlam12138/UPCPocket/services/dining/internal/store"
)

var (
	ruleOTPEmail60s = security.Rule{Name: "otp_email_60s", Limit: 1, Window: time.Minute}
	ruleOTPEmail24h = security.Rule{Name: "otp_email_24h", Limit: 5, Window: 24 * time.Hour}
	ruleOTPIP1h     = security.Rule{Name: "otp_ip_1h", Limit: 5, Window: time.Hour}
	ruleOTPIP24h    = security.Rule{Name: "otp_ip_24h", Limit: 15, Window: 24 * time.Hour}
	ruleOTPSub1h    = security.Rule{Name: "otp_sub_1h", Limit: 30, Window: time.Hour}

	ruleAuthIP15m  = security.Rule{Name: "auth_ip_15m", Limit: 10, Window: 15 * time.Minute}
	ruleAuthSub15m = security.Rule{Name: "auth_sub_15m", Limit: 40, Window: 15 * time.Minute}
)

func (s *Server) handleSendCode(w http.ResponseWriter, r *http.Request) {
	_, ipHash, subnetHash := s.callerHashes(r)
	settings, ok := s.checkNotReadOnly(w, r)
	if !ok || !s.checkSourceBanned(w, r, ipHash, subnetHash) {
		return
	}

	powToken := strings.TrimSpace(r.Header.Get("X-PoW-Token"))
	powSol := strings.TrimSpace(r.Header.Get("X-PoW-Solution"))
	if err := s.pow.VerifyAndConsume(powToken, powSol, settings.PoWDifficulty); err != nil {
		if errors.Is(err, security.ErrPoWExpired) {
			writeError(w, http.StatusForbidden, domain.ErrCodePoWExpired, "安全验证已过期，请重试。")
			return
		}
		writeError(w, http.StatusForbidden, domain.ErrCodePoWInvalid, "安全验证未通过，请重试。")
		return
	}

	var req struct {
		Email   string            `json:"email"`
		Purpose domain.OTPPurpose `json:"purpose"`
	}
	if err := decodeJSONStrict(w, r, 4096, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "请求格式不正确。")
		return
	}
	if !req.Purpose.Valid() {
		writeError(w, http.StatusBadRequest, domain.ErrCodeValidationFailed, "验证码用途无效。")
		return
	}
	normEmail, _, err := domain.NormalizeAndValidateEmail(req.Email, s.cfg.AllowedEmailDomains)
	if err != nil {
		if errors.Is(err, domain.ErrEmailDomainNotAllowed) {
			writeError(w, http.StatusBadRequest, domain.ErrCodeEmailDomainNotAllowed, "仅支持中国石油大学校园邮箱（@s.upc.edu.cn / @upc.edu.cn）。")
			return
		}
		writeError(w, http.StatusBadRequest, domain.ErrCodeValidationFailed, "邮箱格式不正确，不支持 + 别名。")
		return
	}

	emailHash := s.emailHasher.HashEmail(normEmail)
	// Multi-tier rate limiting before any SMTP dispatch.
	if !s.checkRate(w, ruleOTPIP1h, ipHash) ||
		!s.checkRate(w, ruleOTPIP24h, ipHash) ||
		!s.checkRate(w, ruleOTPSub1h, subnetHash) ||
		!s.checkRate(w, ruleOTPEmail60s, emailHash) ||
		!s.checkRate(w, ruleOTPEmail24h, emailHash) {
		return
	}

	exists, err := s.store.UserExistsByEmailHash(r.Context(), emailHash)
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "服务暂时不可用。")
		return
	}
	// Anti-enumeration: return identical accepted response without consuming SMTP quota
	// when REGISTER sees an existing account or RESET_PASSWORD sees an unknown account.
	shouldSend := (req.Purpose == domain.OTPPurposeRegister && !exists) ||
		(req.Purpose == domain.OTPPurposeResetPassword && exists)
	if !shouldSend {
		writeJSON(w, http.StatusOK, map[string]any{
			"accepted":        true,
			"cooldownSeconds": 60,
			"message":         "如符合条件，验证码已发送。",
		})
		return
	}

	code := security.GenerateOTP6()
	codeHash := s.otpHasher.HashOTP(emailHash, string(req.Purpose), code)
	now := s.nowFn().Unix()
	ttlMinutes := int(s.cfg.OTPTTL.Minutes())
	if ttlMinutes < 1 {
		ttlMinutes = 10
	}
	expiresAt := now + int64(s.cfg.OTPTTL.Seconds())

	if err := s.store.UpsertOTP(r.Context(), emailHash, req.Purpose, codeHash, now, expiresAt); err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "服务暂时不可用。")
		return
	}
	if err := s.mailer.SendOTP(r.Context(), normEmail, req.Purpose, code, ttlMinutes, settings.SMTPDailyCap); err != nil {
		if errors.Is(err, mailer.ErrSMTPQuotaExceeded) {
			writeError(w, http.StatusTooManyRequests, domain.ErrCodeSMTPQuotaExceeded, "今日验证码发送已达上限，请明日再试。")
			return
		}
		writeError(w, http.StatusServiceUnavailable, domain.ErrCodeSMTPUnavailable, "验证码邮件服务暂时不可用，请稍后再试。")
		return
	}

	writeJSON(w, http.StatusOK, map[string]any{
		"accepted":        true,
		"cooldownSeconds": 60,
		"message":         "如符合条件，验证码已发送。",
	})
}

func (s *Server) handleRegister(w http.ResponseWriter, r *http.Request) {
	_, ipHash, subnetHash := s.callerHashes(r)
	if _, ok := s.checkNotReadOnly(w, r); !ok || !s.checkSourceBanned(w, r, ipHash, subnetHash) {
		return
	}
	if !s.checkRate(w, ruleAuthIP15m, ipHash) || !s.checkRate(w, ruleAuthSub15m, subnetHash) {
		return
	}

	var req struct {
		Email       string `json:"email"`
		Code        string `json:"code"`
		Nickname    string `json:"nickname"`
		Password    string `json:"password"`
		DeviceLabel string `json:"deviceLabel"`
	}
	if err := decodeJSONStrict(w, r, 8192, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "请求格式不正确。")
		return
	}
	normEmail, emailDomain, err := domain.NormalizeAndValidateEmail(req.Email, s.cfg.AllowedEmailDomains)
	if err != nil {
		if errors.Is(err, domain.ErrEmailDomainNotAllowed) {
			writeError(w, http.StatusBadRequest, domain.ErrCodeEmailDomainNotAllowed, "仅支持中国石油大学校园邮箱。")
			return
		}
		writeError(w, http.StatusBadRequest, domain.ErrCodeValidationFailed, "邮箱格式不正确。")
		return
	}
	code, err := domain.ValidateOTPCode(req.Code)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeOTPInvalid, "验证码应为 6 位数字。")
		return
	}
	nickname, err := domain.ValidateNickname(req.Nickname)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeValidationFailed, "昵称长度需为 2–16 个字符。")
		return
	}
	if err := domain.ValidatePassword(req.Password); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeValidationFailed, "密码长度需为 8–72 位。")
		return
	}
	if s.textMatcher != nil && s.textMatcher.Check(nickname) != moderation.TextPass {
		writeError(w, http.StatusBadRequest, domain.ErrCodeNicknameBlocked, "昵称包含不支持的词汇，请修改后再试。")
		return
	}

	emailHash := s.emailHasher.HashEmail(normEmail)
	now := s.nowFn().Unix()
	err = s.store.VerifyAndConsumeOTP(r.Context(), emailHash, domain.OTPPurposeRegister, now, s.cfg.OTPMaxAttempts, func(storedHash string) bool {
		return s.otpHasher.VerifyOTP(emailHash, string(domain.OTPPurposeRegister), code, storedHash)
	})
	if err != nil {
		s.writeOTPError(w, err)
		return
	}

	pwHash, err := security.HashUserPassword(req.Password)
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "账号创建失败。")
		return
	}
	userID := security.NewUUID()
	accountKind := domain.AccountKindFromEmailDomain(emailDomain)
	user, err := s.store.CreateUser(r.Context(), userID, emailHash, pwHash, nickname, accountKind, now)
	if errors.Is(err, store.ErrUserAlreadyExists) {
		writeError(w, http.StatusConflict, domain.ErrCodeValidationFailed, "注册未成功，请直接登录或重置密码。")
		return
	}
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "账号创建失败。")
		return
	}

	token := security.GenerateSessionToken()
	exp := now + int64(s.cfg.UserSessionTTL.Seconds())
	if err := s.store.CreateSession(r.Context(), security.HashSessionToken(token), user.ID, domain.ValidateDeviceLabel(req.DeviceLabel), now, exp, s.cfg.UserMaxSessions); err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "会话创建失败。")
		return
	}
	writeJSON(w, http.StatusCreated, map[string]any{
		"token":     token,
		"expiresAt": exp,
		"user":      user,
	})
}

func (s *Server) handleLogin(w http.ResponseWriter, r *http.Request) {
	_, ipHash, subnetHash := s.callerHashes(r)
	if !s.checkSourceBanned(w, r, ipHash, subnetHash) {
		return
	}
	if !s.checkRate(w, ruleAuthIP15m, ipHash) || !s.checkRate(w, ruleAuthSub15m, subnetHash) {
		return
	}

	var req struct {
		Email       string `json:"email"`
		Password    string `json:"password"`
		DeviceLabel string `json:"deviceLabel"`
	}
	if err := decodeJSONStrict(w, r, 4096, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "请求格式不正确。")
		return
	}
	normEmail, emailDomain, err := domain.NormalizeAndValidateEmail(req.Email, s.cfg.AllowedEmailDomains)
	if err != nil || req.Password == "" {
		writeError(w, http.StatusUnauthorized, domain.ErrCodeInvalidCredentials, "邮箱或密码错误。")
		return
	}

	emailHash := s.emailHasher.HashEmail(normEmail)
	authRec, err := s.store.GetUserAuthByEmailHash(r.Context(), emailHash)
	if errors.Is(err, store.ErrUserNotFound) {
		security.DummyVerifyUserPassword(req.Password)
		writeError(w, http.StatusUnauthorized, domain.ErrCodeInvalidCredentials, "邮箱或密码错误。")
		return
	}
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "登录失败，请稍后再试。")
		return
	}
	if !security.VerifyPassword(req.Password, authRec.PasswordHash) {
		writeError(w, http.StatusUnauthorized, domain.ErrCodeInvalidCredentials, "邮箱或密码错误。")
		return
	}
	if authRec.Status == domain.UserStatusBanned {
		writeError(w, http.StatusForbidden, domain.ErrCodeUserBanned, "账号已被封禁。")
		return
	}

	now := s.nowFn().Unix()
	if authRec.AccountKind == domain.AccountKindUnknown {
		derived := domain.AccountKindFromEmailDomain(emailDomain)
		if derived != domain.AccountKindUnknown {
			if err := s.store.BackfillUserAccountKind(r.Context(), authRec.ID, derived, now); err == nil {
				authRec.AccountKind = derived
			}
		}
	}
	token := security.GenerateSessionToken()
	exp := now + int64(s.cfg.UserSessionTTL.Seconds())
	if err := s.store.CreateSession(r.Context(), security.HashSessionToken(token), authRec.ID, domain.ValidateDeviceLabel(req.DeviceLabel), now, exp, s.cfg.UserMaxSessions); err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "会话创建失败。")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"token":     token,
		"expiresAt": exp,
		"user":      authRec.UserPublic,
	})
}

func (s *Server) handleResetPassword(w http.ResponseWriter, r *http.Request) {
	_, ipHash, subnetHash := s.callerHashes(r)
	if _, ok := s.checkNotReadOnly(w, r); !ok || !s.checkSourceBanned(w, r, ipHash, subnetHash) {
		return
	}
	if !s.checkRate(w, ruleAuthIP15m, ipHash) || !s.checkRate(w, ruleAuthSub15m, subnetHash) {
		return
	}

	var req struct {
		Email       string `json:"email"`
		Code        string `json:"code"`
		NewPassword string `json:"newPassword"`
	}
	if err := decodeJSONStrict(w, r, 4096, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "请求格式不正确。")
		return
	}
	normEmail, emailDomain, err := domain.NormalizeAndValidateEmail(req.Email, s.cfg.AllowedEmailDomains)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeValidationFailed, "邮箱格式不正确。")
		return
	}
	code, err := domain.ValidateOTPCode(req.Code)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeOTPInvalid, "验证码应为 6 位数字。")
		return
	}
	if err := domain.ValidatePassword(req.NewPassword); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeValidationFailed, "新密码长度需为 8–72 位。")
		return
	}

	emailHash := s.emailHasher.HashEmail(normEmail)
	now := s.nowFn().Unix()
	err = s.store.VerifyAndConsumeOTP(r.Context(), emailHash, domain.OTPPurposeResetPassword, now, s.cfg.OTPMaxAttempts, func(storedHash string) bool {
		return s.otpHasher.VerifyOTP(emailHash, string(domain.OTPPurposeResetPassword), code, storedHash)
	})
	if err != nil {
		s.writeOTPError(w, err)
		return
	}

	newHash, err := security.HashUserPassword(req.NewPassword)
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "密码重置失败。")
		return
	}
	userID, err := s.store.ResetUserPasswordAndRevokeSessions(r.Context(), emailHash, newHash, now)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidCredentials, "密码重置未成功。")
		return
	}
	_ = s.store.BackfillUserAccountKindByEmailHash(r.Context(), emailHash, domain.AccountKindFromEmailDomain(emailDomain), now)
	syncErr := s.notifyDownstreamAuthRevocation(r.Context(), "USER", userID, "", "PASSWORD_RESET")
	writeJSON(w, http.StatusOK, map[string]any{"reset": true, "downstreamRevoked": syncErr == nil})
}

func (s *Server) handleLogout(w http.ResponseWriter, r *http.Request) {
	tok := extractBearerToken(r)
	if tok == "" {
		writeError(w, http.StatusUnauthorized, domain.ErrCodeAuthRequired, "请先登录校园评价账号。")
		return
	}
	tokenHash := security.HashSessionToken(tok)
	if err := s.store.DeleteSession(r.Context(), tokenHash); err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "退出登录失败，请稍后重试。")
		return
	}
	syncErr := s.notifyDownstreamAuthRevocation(r.Context(), "TOKEN", "", tokenHash, "LOGOUT")
	writeJSON(w, http.StatusOK, map[string]any{"loggedOut": true, "downstreamRevoked": syncErr == nil})
}

func (s *Server) handleLogoutAll(w http.ResponseWriter, r *http.Request) {
	u, _, ok := s.requireUser(w, r, false)
	if !ok {
		return
	}
	if err := s.store.DeleteAllUserSessions(r.Context(), u.ID); err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "退出全部设备失败，请稍后重试。")
		return
	}
	syncErr := s.notifyDownstreamAuthRevocation(r.Context(), "USER", u.ID, "", "LOGOUT_ALL")
	writeJSON(w, http.StatusOK, map[string]any{"loggedOut": true, "allDevices": true, "downstreamRevoked": syncErr == nil})
}

func (s *Server) effectiveCommunityRevokeURLs() []string {
	if s.cfg.CommunityAuthSecret == "" {
		return nil
	}
	if len(s.cfg.CommunityRevokeURLs) > 0 {
		return s.cfg.CommunityRevokeURLs
	}
	if len(s.cfg.CommunityPurgeURLs) == 0 {
		return nil
	}
	seen := make(map[string]struct{}, len(s.cfg.CommunityPurgeURLs))
	out := make([]string, 0, len(s.cfg.CommunityPurgeURLs))
	for _, purgeURL := range s.cfg.CommunityPurgeURLs {
		u, err := url.Parse(strings.ReplaceAll(purgeURL, "{id}", "user-id"))
		if err != nil || u.Host == "" {
			continue
		}
		derived := "http://" + u.Host + "/internal/auth/v1/revoke"
		if _, ok := seen[derived]; ok {
			continue
		}
		seen[derived] = struct{}{}
		out = append(out, derived)
	}
	return out
}

func (s *Server) notifyDownstreamAuthRevocation(ctx context.Context, scope, userID, tokenHash, reason string) error {
	targets := s.effectiveCommunityRevokeURLs()
	if len(targets) == 0 {
		return nil
	}
	payloadMap := map[string]string{
		"scope":  scope,
		"reason": reason,
	}
	if scope == "USER" {
		payloadMap["userId"] = userID
	} else {
		payloadMap["tokenHash"] = tokenHash
	}
	body, err := json.Marshal(payloadMap)
	if err != nil {
		return err
	}
	baseClient := s.internalHTTPClient
	if baseClient == nil {
		baseClient = &http.Client{Timeout: 3 * time.Second}
	}
	revokeClient := *baseClient
	if revokeClient.Timeout <= 0 || revokeClient.Timeout > 3*time.Second {
		revokeClient.Timeout = 3 * time.Second
	}
	revokeClient.CheckRedirect = func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse }

	var errs []error
	now := s.nowFn()
	claims := hubauth.Claims{
		Actor: "dining-auth",
		Role:  hubcontract.RoleSuperAdmin,
		Scope: hubcontract.ScopeModuleAdmin,
	}
	for _, targetURL := range targets {
		req, reqErr := http.NewRequestWithContext(ctx, http.MethodPost, targetURL, bytes.NewReader(body))
		if reqErr != nil {
			errs = append(errs, reqErr)
			continue
		}
		req.Header.Set("Content-Type", "application/json")
		if signErr := hubauth.SignRequest(req, body, s.cfg.CommunityAuthSecret, claims, now); signErr != nil {
			errs = append(errs, signErr)
			continue
		}
		resp, doErr := revokeClient.Do(req)
		if doErr != nil {
			errs = append(errs, doErr)
			continue
		}
		raw, readErr := io.ReadAll(io.LimitReader(resp.Body, 4097))
		_ = resp.Body.Close()
		var ack struct {
			Revoked bool   `json:"revoked"`
			Scope   string `json:"scope"`
		}
		if resp.StatusCode != http.StatusOK || readErr != nil || len(raw) > 4096 ||
			json.Unmarshal(raw, &ack) != nil || !ack.Revoked || ack.Scope != scope {
			errs = append(errs, errors.New("downstream revocation unconfirmed"))
		}
	}
	if len(errs) > 0 {
		s.logger.Warn("community_auth_revoke_sync_failed", "reason", reason, "scope", scope)
		return errors.Join(errs...)
	}
	return nil
}

func (s *Server) handleMe(w http.ResponseWriter, r *http.Request) {
	u, _, ok := s.requireUser(w, r, false)
	if !ok {
		return
	}
	writeJSON(w, http.StatusOK, u)
}

func (s *Server) handleDeleteMe(w http.ResponseWriter, r *http.Request) {
	u, _, ok := s.requireUser(w, r, false)
	if !ok {
		return
	}
	if _, writable := s.checkNotReadOnly(w, r); !writable {
		return
	}
	var req struct {
		Password string `json:"password"`
	}
	if err := decodeJSONStrict(w, r, 4096, &req); err != nil || req.Password == "" {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "请输入当前密码以确认注销。")
		return
	}
	pwHash, err := s.store.GetUserPasswordHashByID(r.Context(), u.ID)
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "注销失败，请稍后重试。")
		return
	}
	if !security.VerifyPassword(req.Password, pwHash) {
		writeError(w, http.StatusUnauthorized, domain.ErrCodeInvalidCredentials, "密码不正确。")
		return
	}

	now := s.nowFn()
	// Fail-closed cascade purge to downstream community services before removing local account.
	if s.cfg.CommunityAuthSecret != "" && len(s.cfg.CommunityPurgeURLs) == 0 {
		writeError(w, http.StatusServiceUnavailable, domain.ErrCodeDownstreamUnavailable, "关联服务未配置，暂时无法注销。")
		return
	}
	for _, tpl := range s.cfg.CommunityPurgeURLs {
		targetURL := strings.ReplaceAll(tpl, "{id}", u.ID)
		body := []byte("{}")
		pReq, err := http.NewRequestWithContext(r.Context(), http.MethodPost, targetURL, bytes.NewReader(body))
		if err != nil {
			writeError(w, http.StatusServiceUnavailable, domain.ErrCodeDownstreamUnavailable, "关联服务清理失败，请稍后重试。")
			return
		}
		pReq.Header.Set("Content-Type", "application/json")
		claims := hubauth.Claims{
			Actor: "dining-auth",
			Role:  hubcontract.RoleSuperAdmin,
			Scope: hubcontract.ScopeModuleAdmin,
		}
		if err := hubauth.SignRequest(pReq, body, s.cfg.CommunityAuthSecret, claims, now); err != nil {
			writeError(w, http.StatusServiceUnavailable, domain.ErrCodeDownstreamUnavailable, "关联服务签名失败，请稍后重试。")
			return
		}
		client := s.internalHTTPClient
		if client == nil {
			client = &http.Client{Timeout: 5 * time.Second}
		}
		purgeClient := *client
		purgeClient.CheckRedirect = func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse }
		resp, err := purgeClient.Do(pReq)
		if err != nil {
			writeError(w, http.StatusServiceUnavailable, domain.ErrCodeDownstreamUnavailable, "关联服务暂不可达，请稍后重试注销。")
			return
		}
		payload, readErr := io.ReadAll(io.LimitReader(resp.Body, 4097))
		_ = resp.Body.Close()
		var ack struct {
			Purged bool   `json:"purged"`
			UserID string `json:"userId"`
		}
		if resp.StatusCode != http.StatusOK || readErr != nil || len(payload) > 4096 ||
			json.Unmarshal(payload, &ack) != nil || !ack.Purged || ack.UserID != u.ID {
			writeError(w, http.StatusServiceUnavailable, domain.ErrCodeDownstreamUnavailable, "关联服务清理未完成，请稍后重试注销。")
			return
		}
	}

	imgPaths, err := s.store.DeleteUserAndData(r.Context(), u.ID, now.Unix())
	if err != nil {
		if errors.Is(err, store.ErrUserNotFound) {
			writeError(w, http.StatusUnauthorized, domain.ErrCodeAuthRequired, "账号已不存在。")
			return
		}
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "注销失败，请稍后重试。")
		return
	}
	if s.reviewMedia != nil && len(imgPaths) > 0 {
		s.reviewMedia.DeleteRelPaths(imgPaths)
	}
	writeJSON(w, http.StatusOK, map[string]any{"deleted": true})
}

func (s *Server) handleInternalIntrospect(w http.ResponseWriter, r *http.Request) {
	if s.communityAuthVerifier == nil {
		http.NotFound(w, r)
		return
	}
	if _, err := s.communityAuthVerifier.VerifyRequest(r); err != nil {
		status := http.StatusUnauthorized
		if errors.Is(err, hubauth.ErrNonLoopback) {
			status = http.StatusForbidden
		}
		writeError(w, status, domain.ErrCodeAuthRequired, "内部认证签名无效。")
		return
	}
	var req struct {
		Token string `json:"token"`
	}
	if err := decodeJSONStrict(w, r, 4096, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "请求格式不正确。")
		return
	}
	tok := strings.TrimSpace(req.Token)
	if tok == "" {
		writeJSON(w, http.StatusOK, map[string]any{"active": false})
		return
	}
	u, exp, err := s.store.GetSessionWithUser(r.Context(), security.HashSessionToken(tok), s.nowFn().Unix(), int64(s.cfg.UserSessionTTL.Seconds()))
	if err != nil {
		if errors.Is(err, store.ErrSessionNotFound) {
			writeJSON(w, http.StatusOK, map[string]any{"active": false})
			return
		}
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "会话校验失败。")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"active":    true,
		"expiresAt": exp,
		"user":      u,
	})
}

func (s *Server) handleUpdateProfile(w http.ResponseWriter, r *http.Request) {
	u, _, ok := s.requireUser(w, r, true)
	if !ok {
		return
	}
	if _, writable := s.checkNotReadOnly(w, r); !writable {
		return
	}
	var req struct {
		Nickname string `json:"nickname"`
	}
	if err := decodeJSONStrict(w, r, 4096, &req); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "请求格式不正确。")
		return
	}
	nick, err := domain.ValidateNickname(req.Nickname)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeValidationFailed, "昵称长度需为 2–16 个字符。")
		return
	}
	if s.textMatcher != nil && s.textMatcher.Check(nick) != moderation.TextPass {
		writeError(w, http.StatusBadRequest, domain.ErrCodeNicknameBlocked, "昵称包含不支持的词汇。")
		return
	}
	updated, err := s.store.UpdateUserNickname(r.Context(), u.ID, nick, s.nowFn().Unix())
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "资料更新失败。")
		return
	}
	writeJSON(w, http.StatusOK, updated)
}

func (s *Server) writeOTPError(w http.ResponseWriter, err error) {
	switch {
	case errors.Is(err, store.ErrOTPExpired):
		writeError(w, http.StatusBadRequest, domain.ErrCodeOTPExpired, "验证码已过期，请重新获取。")
	case errors.Is(err, store.ErrOTPAttemptsExceeded):
		writeError(w, http.StatusTooManyRequests, domain.ErrCodeOTPAttemptsExceeded, "验证码错误次数过多，已失效，请重新获取。")
	default:
		writeError(w, http.StatusBadRequest, domain.ErrCodeOTPInvalid, "验证码不正确。")
	}
}
