package httpapi

import (
	"context"
	"encoding/json"
	"errors"
	"io"
	"io/fs"
	"log/slog"
	"math"
	"net/http"
	"net/netip"
	"runtime/debug"
	"strings"
	"time"

	"github.com/dlam12138/UPCPocket/services/common/hubauth"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/authclient"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/catalog"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/config"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/domain"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/moderation"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/notify"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/security"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/store"
)

type ServerDeps struct {
	Config      config.Config
	Store       *store.Store
	Catalog     *catalog.Loader
	Auth        authclient.Verifier
	TextMatcher *moderation.TextMatcher
	Notifier    *notify.Notifier
	HubPanelFS  fs.FS
	Logger      *slog.Logger
	IPHasher    *security.IPHasher
	RateLimiter *security.RateLimiter
	PoW         *security.PoWManager
}

type Server struct {
	cfg           config.Config
	store         *store.Store
	catalog       *catalog.Loader
	auth          authclient.Verifier
	textMatcher   *moderation.TextMatcher
	notifier      *notify.Notifier
	hubPanelFS    fs.FS
	logger        *slog.Logger
	ipHasher      *security.IPHasher
	rl            *security.RateLimiter
	pow           *security.PoWManager
	hubVerifier   *hubauth.Verifier
	commVerifier  *hubauth.Verifier
	nowFn         func() time.Time
	mux           *http.ServeMux
}

func NewServer(d ServerDeps) *Server {
	logger := d.Logger
	if logger == nil {
		logger = slog.New(slog.NewJSONHandler(io.Discard, nil))
	}
	powMgr := d.PoW
	if powMgr == nil {
		powMgr = security.NewPoWManager(security.DerivePoWSecret(d.Config.IPHashSecret), 120*time.Second)
	}
	s := &Server{
		cfg:          d.Config,
		store:        d.Store,
		catalog:      d.Catalog,
		auth:         d.Auth,
		textMatcher:  d.TextMatcher,
		notifier:     d.Notifier,
		hubPanelFS:   d.HubPanelFS,
		logger:       logger,
		ipHasher:     d.IPHasher,
		rl:           d.RateLimiter,
		pow:          powMgr,
		hubVerifier:  hubauth.NewVerifier(d.Config.AdminHubSecret, 2<<20),
		commVerifier: hubauth.NewVerifier(d.Config.CommunityAuthSecret, 64<<10),
		nowFn:        time.Now,
		mux:          http.NewServeMux(),
	}
	s.registerRoutes()
	return s
}

func (s *Server) SetClock(nowFn func() time.Time) {
	s.nowFn = nowFn
	if s.rl != nil {
		s.rl.SetClock(nowFn)
	}
	if s.pow != nil {
		s.pow.SetClock(nowFn)
	}
	if s.hubVerifier != nil {
		s.hubVerifier.SetClock(nowFn)
	}
	if s.commVerifier != nil {
		s.commVerifier.SetClock(nowFn)
	}
}

func (s *Server) Handler() http.Handler {
	return s.withMiddleware(s.mux)
}

func (s *Server) registerRoutes() {
	// Public read APIs
	s.mux.HandleFunc("GET /healthz", s.handleHealth)
	s.mux.HandleFunc("GET /api/v1/meta", s.handleMeta)
	s.mux.HandleFunc("GET /api/v1/challenge", s.handleChallenge)
	s.mux.HandleFunc("GET /api/v1/teachers", s.handleListTeachers)
	s.mux.HandleFunc("GET /api/v1/teachers/{id}", s.handleGetTeacher)
	s.mux.HandleFunc("GET /api/v1/teachers/{id}/reviews", s.handleListTeacherReviews)

	// Authenticated review & interaction APIs (unified community account)
	s.mux.HandleFunc("POST /api/v1/reviews", s.handleCreateReview)
	s.mux.HandleFunc("PUT /api/v1/reviews/{id}", s.handleUpdateReview)
	s.mux.HandleFunc("POST /api/v1/reviews/{id}/withdraw", s.handleWithdrawReview)
	s.mux.HandleFunc("GET /api/v1/me/reviews", s.handleListMyReviews)
	s.mux.HandleFunc("PUT /api/v1/reviews/{id}/like", s.handleSetLike(true))
	s.mux.HandleFunc("DELETE /api/v1/reviews/{id}/like", s.handleSetLike(false))
	s.mux.HandleFunc("POST /api/v1/reviews/{id}/reports", s.handleReportReview)

	// Authenticated governance APIs (STUDENT and STAFF allowed)
	s.mux.HandleFunc("POST /api/v1/governance/requests", s.handleCreateGovernanceRequest)
	s.mux.HandleFunc("GET /api/v1/me/governance/requests", s.handleListMyGovernanceRequests)
	s.mux.HandleFunc("POST /api/v1/governance/requests/{id}/withdraw", s.handleWithdrawGovernanceRequest)

	// Loopback internal auth revocation & purge endpoints (blocked at Nginx)
	s.mux.HandleFunc("POST /internal/auth/v1/revoke", s.handleInternalRevokeAuth)
	s.mux.HandleFunc("POST /internal/users/{id}/purge", s.handleInternalPurgeUser)

	// admin-hub loopback HMAC endpoints (blocked at Nginx)
	s.mux.HandleFunc("GET /admin/hub-panel.js", s.requireAdminScope("VIEWER", s.handleHubPanelJS))
	s.mux.HandleFunc("GET /admin/api/v1/hub-summary", s.requireAdminScope("VIEWER", s.handleAdminHubSummary))
	s.mux.HandleFunc("GET /admin/api/v1/overview", s.requireAdminScope("VIEWER", s.handleAdminOverview))
	s.mux.HandleFunc("GET /admin/api/v1/reviews", s.requireAdminScope("VIEWER", s.handleAdminListReviews))
	s.mux.HandleFunc("POST /admin/api/v1/reviews/{id}/action", s.requireAdminScope("MODERATOR", s.handleAdminReviewAction))
	s.mux.HandleFunc("GET /admin/api/v1/governance", s.requireAdminScope("VIEWER", s.handleAdminListGovernance))
	s.mux.HandleFunc("POST /admin/api/v1/governance/{id}/process", s.requireAdminScope("MODERATOR", s.handleAdminProcessGovernance))
	s.mux.HandleFunc("POST /admin/api/v1/governance/{id}/apply-correction", s.requireAdminScope("MODERATOR", s.handleAdminApplyCorrection))
	s.mux.HandleFunc("GET /admin/api/v1/corrections", s.requireAdminScope("VIEWER", s.handleAdminListCorrections))
	s.mux.HandleFunc("GET /admin/api/v1/import-batches", s.requireAdminScope("VIEWER", s.handleAdminListImportBatches))
	s.mux.HandleFunc("GET /admin/api/v1/blocked-words", s.requireAdminScope("VIEWER", s.handleAdminListWords))
	s.mux.HandleFunc("POST /admin/api/v1/blocked-words", s.requireAdminScope("MODERATOR", s.handleAdminAddWord))
	s.mux.HandleFunc("DELETE /admin/api/v1/blocked-words/{id}", s.requireAdminScope("MODERATOR", s.handleAdminDeleteWord))
	s.mux.HandleFunc("GET /admin/api/v1/bans", s.requireAdminScope("VIEWER", s.handleAdminListBans))
	s.mux.HandleFunc("POST /admin/api/v1/bans", s.requireAdminScope("MODERATOR", s.handleAdminAddBan))
	s.mux.HandleFunc("DELETE /admin/api/v1/bans/{hash}", s.requireAdminScope("MODERATOR", s.handleAdminDeleteBan))
	s.mux.HandleFunc("GET /admin/api/v1/settings", s.requireAdminScope("VIEWER", s.handleAdminGetSettings))
	s.mux.HandleFunc("PUT /admin/api/v1/settings", s.requireAdminScope("MODULE_ADMIN", s.handleAdminUpdateSettings))
	s.mux.HandleFunc("POST /admin/api/v1/catalog/reload", s.requireAdminScope("MODULE_ADMIN", s.handleAdminReloadCatalog))
	s.mux.HandleFunc("GET /admin/api/v1/audit-logs", s.requireAdminScope("VIEWER", s.handleAdminAuditLogs))
}

type statusRecorder struct {
	http.ResponseWriter
	status int
}

func (sr *statusRecorder) WriteHeader(code int) {
	sr.status = code
	sr.ResponseWriter.WriteHeader(code)
}

func (s *Server) withMiddleware(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		start := time.Now()
		w.Header().Set("X-Content-Type-Options", "nosniff")
		w.Header().Set("Referrer-Policy", "no-referrer")
		if strings.HasPrefix(r.URL.Path, "/admin") {
			w.Header().Set("X-Frame-Options", "DENY")
			w.Header().Set("Cache-Control", "no-store")
			w.Header().Set("Content-Security-Policy", "default-src 'self'; script-src 'self'; frame-ancestors 'none'")
		} else {
			w.Header().Set("Cache-Control", "no-store")
		}

		rec := &statusRecorder{ResponseWriter: w, status: http.StatusOK}
		defer func() {
			if p := recover(); p != nil {
				s.logger.Error("http_panic", "method", r.Method, "pattern", r.Pattern, "stackBytes", len(debug.Stack()))
				writeError(rec, http.StatusInternalServerError, domain.ErrCodeInternalError, "服务暂时不可用。")
			}
			route := r.Pattern
			if route == "" {
				route = "unmatched"
			}
			s.logger.Info("http_request",
				"method", r.Method,
				"route", route,
				"status", rec.status,
				"latencyMs", time.Since(start).Milliseconds(),
			)
		}()
		next.ServeHTTP(rec, r)
	})
}

type apiErrorBody struct {
	Error             apiErrorDetail `json:"error"`
	RetryAfterSeconds int            `json:"retryAfterSeconds,omitempty"`
}

type apiErrorDetail struct {
	Code    string `json:"code"`
	Message string `json:"message"`
}

func writeJSON(w http.ResponseWriter, status int, payload any) {
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(payload)
}

func writeError(w http.ResponseWriter, status int, code, message string) {
	writeJSON(w, status, apiErrorBody{
		Error: apiErrorDetail{Code: code, Message: message},
	})
}

func writeRateLimited(w http.ResponseWriter, retry time.Duration) {
	sec := int(math.Ceil(retry.Seconds()))
	if sec < 1 {
		sec = 1
	}
	writeJSON(w, http.StatusTooManyRequests, apiErrorBody{
		Error: apiErrorDetail{
			Code:    domain.ErrCodeRateLimited,
			Message: "操作过于频繁，请稍后再试。",
		},
		RetryAfterSeconds: sec,
	})
}

func decodeJSONStrict(w http.ResponseWriter, r *http.Request, maxBytes int64, dst any) error {
	if maxBytes <= 0 {
		maxBytes = 32 * 1024
	}
	r.Body = http.MaxBytesReader(w, r.Body, maxBytes)
	dec := json.NewDecoder(r.Body)
	dec.DisallowUnknownFields()
	if err := dec.Decode(dst); err != nil {
		return err
	}
	var trailing any
	if err := dec.Decode(&trailing); !errors.Is(err, io.EOF) {
		return errors.New("unexpected trailing json")
	}
	return nil
}

func (s *Server) callerHashes(r *http.Request) (netip.Addr, string, string) {
	addr := security.ExtractClientIP(r, s.cfg.TrustedProxyCIDRs)
	return addr, s.ipHasher.HashIP(addr), s.ipHasher.HashSubnet(addr)
}

func (s *Server) checkRate(w http.ResponseWriter, rule security.Rule, key string) bool {
	if s.rl == nil {
		return true
	}
	ok, retry := s.rl.Allow(rule, key)
	if !ok {
		writeRateLimited(w, retry)
		return false
	}
	return true
}

func (s *Server) checkSourceBanned(w http.ResponseWriter, r *http.Request, ipHash, subnetHash string) bool {
	banned, err := s.store.IsSourceBanned(r.Context(), ipHash, subnetHash, s.nowFn().Unix())
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "服务暂时不可用。")
		return false
	}
	if banned {
		writeError(w, http.StatusForbidden, domain.ErrCodeSourceBanned, "当前网络已被临时限制访问。")
		return false
	}
	return true
}

func (s *Server) checkNotReadOnly(w http.ResponseWriter, r *http.Request) (store.SystemSettings, bool) {
	settings, err := s.store.GetSettings(r.Context())
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "服务暂时不可用。")
		return settings, false
	}
	if settings.ServiceMode == domain.ServiceModeReadOnly {
		writeError(w, http.StatusServiceUnavailable, domain.ErrCodeServiceReadOnly, "服务当前处于只读维护状态，请稍后再试。")
		return settings, false
	}
	return settings, true
}

func (s *Server) verifyPoWIfRequired(w http.ResponseWriter, r *http.Request, settings store.SystemSettings) bool {
	if !settings.PowRequired || s.pow == nil {
		return true
	}
	token := strings.TrimSpace(r.Header.Get("X-PoW-Token"))
	sol := strings.TrimSpace(r.Header.Get("X-PoW-Solution"))
	if err := s.pow.VerifyAndConsume(token, sol, settings.PowDifficulty); err != nil {
		if errors.Is(err, security.ErrPoWExpired) {
			writeError(w, http.StatusForbidden, domain.ErrCodePoWExpired, "安全验证已过期，请重试。")
			return false
		}
		writeError(w, http.StatusForbidden, domain.ErrCodePoWInvalid, "安全验证未通过，请重试。")
		return false
	}
	return true
}

func extractBearerToken(r *http.Request) string {
	auth := strings.TrimSpace(r.Header.Get("Authorization"))
	if len(auth) > 7 && strings.EqualFold(auth[:7], "Bearer ") {
		return strings.TrimSpace(auth[7:])
	}
	return ""
}

func (s *Server) optionalUser(r *http.Request) (authclient.CommunityUser, bool) {
	tok := extractBearerToken(r)
	if tok == "" || s.auth == nil {
		return authclient.CommunityUser{}, false
	}
	u, active, err := s.auth.Introspect(r.Context(), tok)
	if err != nil || !active {
		return authclient.CommunityUser{}, false
	}
	return u, true
}

func (s *Server) requireUser(w http.ResponseWriter, r *http.Request, checkWritable, requireStudent bool) (authclient.CommunityUser, bool) {
	tok := extractBearerToken(r)
	if tok == "" {
		writeError(w, http.StatusUnauthorized, domain.ErrCodeAuthRequired, "请先登录校园邮箱账号。")
		return authclient.CommunityUser{}, false
	}
	if s.auth == nil {
		writeError(w, http.StatusServiceUnavailable, domain.ErrCodeAuthServiceUnavailable, "社区认证服务暂不可用。")
		return authclient.CommunityUser{}, false
	}
	u, active, err := s.auth.Introspect(r.Context(), tok)
	if err != nil {
		writeError(w, http.StatusServiceUnavailable, domain.ErrCodeAuthServiceUnavailable, "社区认证服务暂不可用，请稍后重试。")
		return authclient.CommunityUser{}, false
	}
	if !active {
		writeError(w, http.StatusUnauthorized, domain.ErrCodeAuthRequired, "登录状态已失效，请重新登录。")
		return authclient.CommunityUser{}, false
	}
	if u.Status == domain.UserStatusBanned {
		writeError(w, http.StatusForbidden, domain.ErrCodeUserBanned, "账号已被封禁。")
		return authclient.CommunityUser{}, false
	}
	if checkWritable && u.Status == domain.UserStatusMuted && u.MuteUntil > s.nowFn().Unix() {
		writeError(w, http.StatusForbidden, domain.ErrCodeUserMuted, "账号禁言中，暂不可提交评价。")
		return authclient.CommunityUser{}, false
	}
	if requireStudent {
		switch u.AccountKind {
		case domain.AccountKindStudent:
		case domain.AccountKindStaff:
			writeError(w, http.StatusForbidden, domain.ErrCodeStudentAccountRequired, "仅限学生邮箱（@s.upc.edu.cn）账号提交或点赞课程评价；资料纠错与举报不受限制。")
			return authclient.CommunityUser{}, false
		default:
			writeError(w, http.StatusForbidden, domain.ErrCodeAccountKindReverifyRequired, "请退出并重新登录一次社区账号，以核验校园邮箱类型。")
			return authclient.CommunityUser{}, false
		}
	}
	return u, true
}

func (s *Server) reloadWords(ctx context.Context) {
	words, err := s.store.ListBlockedWords(ctx)
	if err == nil && s.textMatcher != nil {
		s.textMatcher.Replace(words)
	}
}

func (s *Server) reloadCatalog(ctx context.Context) {
	if s.catalog != nil {
		_, _ = s.catalog.Reload(ctx)
	}
}

func (s *Server) alert(key, title, message string) {
	if s.notifier != nil {
		s.notifier.Send(key, title, message)
	}
}
