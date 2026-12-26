package httpapi

import (
	"crypto/subtle"
	"encoding/json"
	"errors"
	"io/fs"
	"net/http"
	"strconv"
	"strings"

	"github.com/dlam12138/UPCPocket/services/common/hubauth"
	"github.com/dlam12138/UPCPocket/services/common/hubcontract"
	lostfound "github.com/dlam12138/UPCPocket/services/lost-found"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/domain"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/moderation"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/security"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/store"
)

const adminCSP = "default-src 'self'; img-src 'self'; style-src 'self'; script-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'self'"

func setAdminSecurityHeaders(w http.ResponseWriter) {
	w.Header().Set("Cache-Control", "no-store")
	w.Header().Set("X-Frame-Options", "DENY")
	w.Header().Set("X-Content-Type-Options", "nosniff")
	w.Header().Set("Content-Security-Policy", adminCSP)
}

func (s *Server) handleAdminIndex(w http.ResponseWriter, r *http.Request) {
	s.serveAdminAsset(w, "web/admin/index.html", "text/html; charset=utf-8")
}

func (s *Server) handleAdminAsset(name, contentType string) http.HandlerFunc {
	return func(w http.ResponseWriter, _ *http.Request) {
		s.serveAdminAsset(w, name, contentType)
	}
}

func (s *Server) serveAdminAsset(w http.ResponseWriter, name, contentType string) {
	data, err := fs.ReadFile(lostfound.AdminFS, name)
	if err != nil {
		writeJSONError(w, http.StatusNotFound, domain.ErrPostNotFound, "资源不存在", 0)
		return
	}
	setAdminSecurityHeaders(w)
	w.Header().Set("Content-Type", contentType)
	w.WriteHeader(http.StatusOK)
	_, _ = w.Write(data)
}

type adminPrincipal struct {
	Actor  string
	Scope  string
	ViaHub bool
	Sess   security.AdminSession
}

func (s *Server) requireAdminScope(w http.ResponseWriter, r *http.Request, requireCSRF bool, minScope string) (adminPrincipal, bool) {
	setAdminSecurityHeaders(w)
	if hubauth.HasHubHeaders(r) {
		if s.hubVerifier == nil {
			writeJSONError(w, http.StatusForbidden, domain.ErrForbidden, "未启用统一管理台接入", 0)
			return adminPrincipal{}, false
		}
		claims, err := s.hubVerifier.VerifyRequest(r)
		if err != nil {
			status := http.StatusUnauthorized
			if errors.Is(err, hubauth.ErrNonLoopback) {
				status = http.StatusForbidden
			}
			writeJSONError(w, status, domain.ErrUnauthorized, "统一管理台签名校验失败", 0)
			return adminPrincipal{}, false
		}
		if !hubcontract.ScopeAllows(claims.Scope, minScope) {
			writeJSONError(w, http.StatusForbidden, domain.ErrForbidden, "权限不足", 0)
			return adminPrincipal{}, false
		}
		return adminPrincipal{
			Actor:  "hub:" + claims.Actor,
			Scope:  claims.Scope,
			ViaHub: true,
		}, true
	}
	if s.cfg.DisableLocalAdminLogin {
		writeJSONError(w, http.StatusForbidden, domain.ErrForbidden, "本地管理登录已关闭，请通过统一管理台访问", 0)
		return adminPrincipal{}, false
	}
	cookie, err := r.Cookie(security.AdminSessionCookieName)
	if err != nil || cookie.Value == "" {
		writeJSONError(w, http.StatusUnauthorized, domain.ErrUnauthorized, "请先登录管理台", 0)
		return adminPrincipal{}, false
	}
	sess, ok := s.sessions.Get(cookie.Value)
	if !ok {
		writeJSONError(w, http.StatusUnauthorized, domain.ErrUnauthorized, "登录状态已失效，请重新登录", 0)
		return adminPrincipal{}, false
	}
	if requireCSRF {
		csrf := strings.TrimSpace(r.Header.Get("X-CSRF-Token"))
		if !s.sessions.VerifyCSRF(sess, csrf) {
			writeJSONError(w, http.StatusForbidden, domain.ErrForbidden, "CSRF 校验失败", 0)
			return adminPrincipal{}, false
		}
	}
	return adminPrincipal{
		Actor:  sess.Username,
		Scope:  hubcontract.ScopeModuleAdmin,
		ViaHub: false,
		Sess:   sess,
	}, true
}

func (s *Server) handleAdminHubPanel(w http.ResponseWriter, r *http.Request) {
	if _, ok := s.requireAdminScope(w, r, false, hubcontract.ScopeViewer); !ok {
		return
	}
	s.serveAdminAsset(w, "web/admin/hub-panel.js", "application/javascript; charset=utf-8")
}

func (s *Server) handleAdminHubSummary(w http.ResponseWriter, r *http.Request) {
	if _, ok := s.requireAdminScope(w, r, false, hubcontract.ScopeViewer); !ok {
		return
	}
	now := s.nowFn().Unix()
	ov, err := s.store.GetAdminOverview(r.Context(), now, s.media.UsedBytes(), s.imageMod.BackendName())
	if err != nil {
		writeJSONError(w, http.StatusInternalServerError, domain.ErrInternalError, "读取概览失败", 0)
		return
	}
	writeJSON(w, http.StatusOK, hubcontract.Summary{
		ModuleID:          "lost-found",
		Healthy:           true,
		ServiceMode:       string(ov.Settings.ServiceMode),
		PendingCount:      ov.PendingCount,
		ReportedCount:     ov.FoldedCount,
		StorageUsedBytes:  ov.DiskUsedBytes,
		StorageQuotaBytes: ov.Settings.DiskQuotaBytes,
		Metrics: []hubcontract.MetricItem{
			{Label: "已发布", Value: strconv.Itoa(ov.PublishedCount)},
			{Label: "近 1 小时新增", Value: strconv.Itoa(ov.PostsLastHour) + "/" + strconv.Itoa(ov.Settings.MaxPostsPerHour)},
			{Label: "审图日用", Value: strconv.Itoa(ov.DailyModUsed) + "/" + strconv.Itoa(ov.Settings.ImageModDailyCap)},
		},
		ServerTime: now,
	})
}

func (s *Server) requireAdmin(w http.ResponseWriter, r *http.Request, requireCSRF bool) (security.AdminSession, bool) {
	p, ok := s.requireAdminScope(w, r, requireCSRF, hubcontract.ScopeViewer)
	return p.Sess, ok
}

func (s *Server) handleAdminLogin(w http.ResponseWriter, r *http.Request) {
	setAdminSecurityHeaders(w)
	if s.cfg.DisableLocalAdminLogin {
		writeJSONError(w, http.StatusForbidden, domain.ErrForbidden, "本地管理登录已关闭，请通过统一管理台访问", 0)
		return
	}
	ipHash, _ := s.clientHashes(r)
	if ok, retry := s.loginGuard.Check(ipHash); !ok {
		writeJSONError(w, http.StatusTooManyRequests, domain.ErrRateLimited, "登录失败次数过多，请稍后再试", int(retry.Seconds()))
		return
	}

	r.Body = http.MaxBytesReader(w, r.Body, 4096)
	var body struct {
		Username string `json:"username"`
		Password string `json:"password"`
	}
	if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
		writeJSONError(w, http.StatusBadRequest, domain.ErrInvalidRequest, "请求格式无效", 0)
		return
	}

	userMatch := subtle.ConstantTimeCompare([]byte(body.Username), []byte(s.cfg.AdminUsername)) == 1
	passMatch := security.VerifyPassword(body.Password, s.cfg.AdminPasswordHash)
	now := s.nowFn().Unix()
	if !userMatch || !passMatch {
		s.loginGuard.RecordFailure(ipHash)
		s.store.RecordAudit(r.Context(), "ADMIN_LOGIN", "SESSION", "admin", "FAILED", now)
		writeJSONError(w, http.StatusUnauthorized, domain.ErrUnauthorized, "账号或口令错误", 0)
		return
	}

	s.loginGuard.RecordSuccess(ipHash)
	sess := s.sessions.Create(s.cfg.AdminUsername)
	s.store.RecordAudit(r.Context(), "ADMIN_LOGIN", "SESSION", "admin", "OK", now)

	http.SetCookie(w, &http.Cookie{
		Name:     security.AdminSessionCookieName,
		Value:    sess.ID,
		Path:     "/admin",
		HttpOnly: true,
		Secure:   s.cfg.AdminCookieSecure,
		SameSite: http.SameSiteStrictMode,
		MaxAge:   int(s.cfg.AdminSessionMaxTTL.Seconds()),
	})
	writeJSON(w, http.StatusOK, map[string]string{
		"username":  sess.Username,
		"csrfToken": sess.CSRFToken,
	})
}

func (s *Server) handleAdminLogout(w http.ResponseWriter, r *http.Request) {
	sess, ok := s.requireAdmin(w, r, true)
	if !ok {
		return
	}
	s.sessions.Delete(sess.ID)
	http.SetCookie(w, &http.Cookie{
		Name:     security.AdminSessionCookieName,
		Value:    "",
		Path:     "/admin",
		HttpOnly: true,
		Secure:   s.cfg.AdminCookieSecure,
		SameSite: http.SameSiteStrictMode,
		MaxAge:   -1,
	})
	writeJSON(w, http.StatusOK, map[string]bool{"ok": true})
}

func (s *Server) handleAdminSession(w http.ResponseWriter, r *http.Request) {
	sess, ok := s.requireAdmin(w, r, false)
	if !ok {
		return
	}
	writeJSON(w, http.StatusOK, map[string]string{
		"username":  sess.Username,
		"csrfToken": sess.CSRFToken,
	})
}

func (s *Server) handleAdminOverview(w http.ResponseWriter, r *http.Request) {
	if _, ok := s.requireAdmin(w, r, false); !ok {
		return
	}
	ov, err := s.store.GetAdminOverview(r.Context(), s.nowFn().Unix(), s.media.UsedBytes(), s.imageMod.BackendName())
	if err != nil {
		writeJSONError(w, http.StatusInternalServerError, domain.ErrInternalError, "读取概览失败", 0)
		return
	}
	writeJSON(w, http.StatusOK, ov)
}

func (s *Server) handleAdminListPosts(w http.ResponseWriter, r *http.Request) {
	if _, ok := s.requireAdmin(w, r, false); !ok {
		return
	}
	q := r.URL.Query()
	status := strings.TrimSpace(q.Get("status"))
	if status != "" {
		switch domain.PostStatus(status) {
		case domain.StatusPublished, domain.StatusPendingReview, domain.StatusFoldedByReports,
			domain.StatusRejected, domain.StatusResolved, domain.StatusRemoved:
		default:
			writeJSONError(w, http.StatusBadRequest, domain.ErrInvalidRequest, "无效的状态筛选", 0)
			return
		}
	}
	limit := 20
	if raw := q.Get("limit"); raw != "" {
		if n, err := strconv.Atoi(raw); err == nil && n >= 1 && n <= 50 {
			limit = n
		}
	}
	offset := 0
	if raw := q.Get("offset"); raw != "" {
		if n, err := strconv.Atoi(raw); err == nil && n >= 0 {
			offset = n
		}
	}
	items, err := s.store.ListAdminPosts(r.Context(), status, limit, offset)
	if err != nil {
		writeJSONError(w, http.StatusInternalServerError, domain.ErrInternalError, "读取审核列表失败", 0)
		return
	}
	if items == nil {
		items = []store.AdminPostView{}
	}
	writeJSON(w, http.StatusOK, map[string]any{"items": items})
}

func (s *Server) handleAdminGetImage(w http.ResponseWriter, r *http.Request) {
	if _, ok := s.requireAdmin(w, r, false); !ok {
		return
	}
	id := r.PathValue("id")
	if !security.IsValidUUID(id) {
		writeJSONError(w, http.StatusBadRequest, domain.ErrInvalidRequest, "无效的图片编号", 0)
		return
	}
	meta, err := s.store.GetImageMeta(r.Context(), id)
	if err != nil {
		writeJSONError(w, http.StatusNotFound, domain.ErrPostNotFound, "图片不存在", 0)
		return
	}
	s.serveImageFile(w, r, meta, "no-store")
}

func (s *Server) handleAdminPostAction(w http.ResponseWriter, r *http.Request) {
	p, ok := s.requireAdminScope(w, r, true, hubcontract.ScopeModerator)
	if !ok {
		return
	}
	id := r.PathValue("id")
	if !security.IsValidUUID(id) {
		writeJSONError(w, http.StatusBadRequest, domain.ErrInvalidRequest, "无效的信息编号", 0)
		return
	}
	r.Body = http.MaxBytesReader(w, r.Body, 4096)
	var body struct {
		Action     domain.AdminAction `json:"action"`
		ReasonCode string             `json:"reasonCode"`
	}
	if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
		writeJSONError(w, http.StatusBadRequest, domain.ErrInvalidRequest, "请求格式无效", 0)
		return
	}
	if !body.Action.Valid() {
		writeJSONError(w, http.StatusBadRequest, domain.ErrValidationFailed, "无效的管理操作", 0)
		return
	}
	paths, err := s.store.ApplyAdminPostAction(r.Context(), id, body.Action, body.ReasonCode, s.nowFn().Unix())
	if errors.Is(err, store.ErrNotFound) {
		writeJSONError(w, http.StatusNotFound, domain.ErrPostNotFound, "未找到该信息", 0)
		return
	}
	if err != nil {
		writeJSONError(w, http.StatusInternalServerError, domain.ErrInternalError, "执行操作失败", 0)
		return
	}
	if len(paths) > 0 {
		s.media.DeleteRelPaths(paths)
	}
	if p.ViaHub {
		s.store.RecordAudit(r.Context(), "HUB_"+string(body.Action), "POST", id, p.Actor, s.nowFn().Unix())
	}
	writeJSON(w, http.StatusOK, map[string]any{"ok": true, "deletedImages": len(paths) / 2})
}

func (s *Server) handleAdminListWords(w http.ResponseWriter, r *http.Request) {
	if _, ok := s.requireAdmin(w, r, false); !ok {
		return
	}
	words, err := s.store.ListBlockedWords(r.Context())
	if err != nil {
		writeJSONError(w, http.StatusInternalServerError, domain.ErrInternalError, "读取词库失败", 0)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"items": words})
}

func (s *Server) handleAdminAddWord(w http.ResponseWriter, r *http.Request) {
	p, ok := s.requireAdminScope(w, r, true, hubcontract.ScopeModerator)
	if !ok {
		return
	}
	r.Body = http.MaxBytesReader(w, r.Body, 4096)
	var body struct {
		Word     string              `json:"word"`
		Severity domain.WordSeverity `json:"severity"`
		Note     string              `json:"note"`
	}
	if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
		writeJSONError(w, http.StatusBadRequest, domain.ErrInvalidRequest, "请求格式无效", 0)
		return
	}
	norm := moderation.NormalizeText(body.Word)
	if len(norm) < 2 || len(norm) > 64 {
		writeJSONError(w, http.StatusBadRequest, domain.ErrValidationFailed, "归一化后的词条长度须在 2–64 字节之间", 0)
		return
	}
	if !body.Severity.Valid() {
		writeJSONError(w, http.StatusBadRequest, domain.ErrValidationFailed, "severity 须为 BLOCK 或 REVIEW", 0)
		return
	}
	word, err := s.store.AddBlockedWord(r.Context(), norm, body.Severity, strings.TrimSpace(body.Note), s.nowFn().Unix())
	if err != nil {
		writeJSONError(w, http.StatusInternalServerError, domain.ErrInternalError, "保存词条失败", 0)
		return
	}
	_ = s.ReloadBlockedWords(r.Context())
	if p.ViaHub {
		s.store.RecordAudit(r.Context(), "HUB_ADD_WORD", "WORD", strconv.FormatInt(word.ID, 10), p.Actor, s.nowFn().Unix())
	}
	writeJSON(w, http.StatusCreated, word)
}

func (s *Server) handleAdminDeleteWord(w http.ResponseWriter, r *http.Request) {
	p, ok := s.requireAdminScope(w, r, true, hubcontract.ScopeModerator)
	if !ok {
		return
	}
	id, err := strconv.ParseInt(r.PathValue("id"), 10, 64)
	if err != nil || id <= 0 {
		writeJSONError(w, http.StatusBadRequest, domain.ErrInvalidRequest, "无效的词条编号", 0)
		return
	}
	if err := s.store.DeleteBlockedWord(r.Context(), id, s.nowFn().Unix()); err != nil {
		if errors.Is(err, store.ErrNotFound) {
			writeJSONError(w, http.StatusNotFound, domain.ErrPostNotFound, "词条不存在", 0)
			return
		}
		writeJSONError(w, http.StatusInternalServerError, domain.ErrInternalError, "删除词条失败", 0)
		return
	}
	_ = s.ReloadBlockedWords(r.Context())
	if p.ViaHub {
		s.store.RecordAudit(r.Context(), "HUB_DEL_WORD", "WORD", strconv.FormatInt(id, 10), p.Actor, s.nowFn().Unix())
	}
	writeJSON(w, http.StatusOK, map[string]bool{"deleted": true})
}

func (s *Server) handleAdminListBans(w http.ResponseWriter, r *http.Request) {
	if _, ok := s.requireAdmin(w, r, false); !ok {
		return
	}
	bans, err := s.store.ListSourceBans(r.Context(), s.nowFn().Unix())
	if err != nil {
		writeJSONError(w, http.StatusInternalServerError, domain.ErrInternalError, "读取封禁列表失败", 0)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"items": bans})
}

func (s *Server) handleAdminAddBan(w http.ResponseWriter, r *http.Request) {
	p, ok := s.requireAdminScope(w, r, true, hubcontract.ScopeModerator)
	if !ok {
		return
	}
	r.Body = http.MaxBytesReader(w, r.Body, 4096)
	var body struct {
		PostID        string `json:"postId"`
		TargetHash    string `json:"targetHash"`
		Scope         string `json:"scope"`
		Reason        string `json:"reason"`
		DurationHours int    `json:"durationHours"`
	}
	if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
		writeJSONError(w, http.StatusBadRequest, domain.ErrInvalidRequest, "请求格式无效", 0)
		return
	}
	scope := strings.ToUpper(strings.TrimSpace(body.Scope))
	if scope != "IP" && scope != "SUBNET" {
		scope = "IP"
	}
	if body.DurationHours < 1 || body.DurationHours > 720 {
		body.DurationHours = 24
	}
	target := strings.TrimSpace(body.TargetHash)
	if target == "" && body.PostID != "" {
		if !security.IsValidUUID(body.PostID) {
			writeJSONError(w, http.StatusBadRequest, domain.ErrInvalidRequest, "无效的帖子编号", 0)
			return
		}
		ipHash, subnetHash, err := s.store.GetPostSourceHashes(r.Context(), body.PostID)
		if err != nil {
			writeJSONError(w, http.StatusNotFound, domain.ErrPostNotFound, "未找到该信息", 0)
			return
		}
		if scope == "SUBNET" {
			target = subnetHash
		} else {
			target = ipHash
		}
	}
	if len(target) != 64 {
		writeJSONError(w, http.StatusBadRequest, domain.ErrValidationFailed, "封禁目标摘要无效", 0)
		return
	}
	now := s.nowFn().Unix()
	ban := store.SourceBan{
		TargetHash: target,
		Scope:      scope,
		Reason:     strings.TrimSpace(body.Reason),
		CreatedAt:  now,
		ExpiresAt:  now + int64(body.DurationHours)*3600,
	}
	if err := s.store.UpsertSourceBan(r.Context(), ban); err != nil {
		writeJSONError(w, http.StatusInternalServerError, domain.ErrInternalError, "写入封禁失败", 0)
		return
	}
	if p.ViaHub {
		s.store.RecordAudit(r.Context(), "HUB_ADD_BAN", ban.Scope, ban.TargetHash[:8], p.Actor, now)
	}
	writeJSON(w, http.StatusCreated, ban)
}

func (s *Server) handleAdminDeleteBan(w http.ResponseWriter, r *http.Request) {
	p, ok := s.requireAdminScope(w, r, true, hubcontract.ScopeModerator)
	if !ok {
		return
	}
	hash := strings.TrimSpace(r.PathValue("hash"))
	if len(hash) != 64 {
		writeJSONError(w, http.StatusBadRequest, domain.ErrInvalidRequest, "无效的封禁摘要", 0)
		return
	}
	if err := s.store.DeleteSourceBan(r.Context(), hash, s.nowFn().Unix()); err != nil {
		writeJSONError(w, http.StatusInternalServerError, domain.ErrInternalError, "解除封禁失败", 0)
		return
	}
	if p.ViaHub {
		s.store.RecordAudit(r.Context(), "HUB_DEL_BAN", "BAN", hash[:8], p.Actor, s.nowFn().Unix())
	}
	writeJSON(w, http.StatusOK, map[string]bool{"deleted": true})
}

func (s *Server) handleAdminGetSettings(w http.ResponseWriter, r *http.Request) {
	if _, ok := s.requireAdmin(w, r, false); !ok {
		return
	}
	settings, err := s.store.GetSettings(r.Context())
	if err != nil {
		writeJSONError(w, http.StatusInternalServerError, domain.ErrInternalError, "读取设置失败", 0)
		return
	}
	writeJSON(w, http.StatusOK, settings)
}

func (s *Server) handleAdminUpdateSettings(w http.ResponseWriter, r *http.Request) {
	p, ok := s.requireAdminScope(w, r, true, hubcontract.ScopeModuleAdmin)
	if !ok {
		return
	}
	r.Body = http.MaxBytesReader(w, r.Body, 4096)
	var next store.RuntimeSettings
	if err := json.NewDecoder(r.Body).Decode(&next); err != nil {
		writeJSONError(w, http.StatusBadRequest, domain.ErrInvalidRequest, "请求格式无效", 0)
		return
	}
	if !next.ServiceMode.Valid() {
		writeJSONError(w, http.StatusBadRequest, domain.ErrValidationFailed, "serviceMode 无效", 0)
		return
	}
	if next.PoWDifficulty < security.MinPoWDifficulty || next.PoWDifficulty > security.MaxPoWDifficulty {
		writeJSONError(w, http.StatusBadRequest, domain.ErrValidationFailed, "PoW 难度须在 8–26 之间", 0)
		return
	}
	if next.ReportFoldThreshold < 1 || next.ReportFoldThreshold > 20 {
		writeJSONError(w, http.StatusBadRequest, domain.ErrValidationFailed, "举报折叠阈值须在 1–20 之间", 0)
		return
	}
	if next.MaxPostsPerHour < 1 || next.MaxPostsPerHour > 1000 {
		writeJSONError(w, http.StatusBadRequest, domain.ErrValidationFailed, "每小时全局上限须在 1–1000 之间", 0)
		return
	}
	if next.DiskQuotaBytes < 10*1024*1024 || next.DiskQuotaBytes > 100*1024*1024*1024 {
		writeJSONError(w, http.StatusBadRequest, domain.ErrValidationFailed, "磁盘配额范围无效", 0)
		return
	}
	if next.ImageModDailyCap < 0 || next.ImageModDailyCap > 100_000 || next.ImageModMonthlyCap < 0 || next.ImageModMonthlyCap > 1_000_000 {
		writeJSONError(w, http.StatusBadRequest, domain.ErrValidationFailed, "审图配额范围无效", 0)
		return
	}
	if err := s.store.UpdateSettings(r.Context(), next, s.nowFn().Unix()); err != nil {
		writeJSONError(w, http.StatusInternalServerError, domain.ErrInternalError, "保存设置失败", 0)
		return
	}
	if p.ViaHub {
		s.store.RecordAudit(r.Context(), "HUB_UPDATE_SETTINGS", "SYSTEM", string(next.ServiceMode), p.Actor, s.nowFn().Unix())
	}
	writeJSON(w, http.StatusOK, next)
}

func (s *Server) handleAdminAuditLogs(w http.ResponseWriter, r *http.Request) {
	if _, ok := s.requireAdmin(w, r, false); !ok {
		return
	}
	limit := 50
	if raw := r.URL.Query().Get("limit"); raw != "" {
		if n, err := strconv.Atoi(raw); err == nil && n >= 1 && n <= 200 {
			limit = n
		}
	}
	items, err := s.store.ListAuditLogs(r.Context(), limit)
	if err != nil {
		writeJSONError(w, http.StatusInternalServerError, domain.ErrInternalError, "读取审计日志失败", 0)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"items": items})
}
