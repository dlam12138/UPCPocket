package httpapi

import (
	"context"
	"encoding/json"
	"io"
	"log/slog"
	"net/http"
	"runtime/debug"
	"strconv"
	"time"

	"github.com/dlam12138/UPCPocket/services/common/hubauth"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/config"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/domain"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/media"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/moderation"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/notify"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/security"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/store"
)

// Rate-limit rules matching docs/design/2026-12-25-lost-and-found-plan.md.
var (
	ruleListIP       = security.Rule{Name: "list_ip", Limit: 60, Window: time.Minute}
	ruleListSubnet   = security.Rule{Name: "list_sub", Limit: 300, Window: time.Minute}
	ruleDetailMinIP  = security.Rule{Name: "detail_min_ip", Limit: 20, Window: time.Minute}
	ruleDetailHourIP = security.Rule{Name: "detail_hr_ip", Limit: 120, Window: time.Hour}
	ruleDetailSubnet = security.Rule{Name: "detail_sub", Limit: 120, Window: time.Minute}
	ruleChalIP       = security.Rule{Name: "chal_ip", Limit: 10, Window: time.Minute}
	ruleChalSubnet   = security.Rule{Name: "chal_sub", Limit: 40, Window: time.Minute}
	rulePostAttemptIP     = security.Rule{Name: "post_try_ip", Limit: 15, Window: 10 * time.Minute}
	rulePostAttemptSubnet = security.Rule{Name: "post_try_sub", Limit: 60, Window: 10 * time.Minute}
	rulePostHourIP        = security.Rule{Name: "post_hr_ip", Limit: 3, Window: time.Hour}
	rulePostDayIP         = security.Rule{Name: "post_day_ip", Limit: 8, Window: 24 * time.Hour}
	rulePostSubnet        = security.Rule{Name: "post_sub", Limit: 15, Window: time.Hour}
	ruleReportHourIP = security.Rule{Name: "rep_hr_ip", Limit: 10, Window: time.Hour}
	ruleReportSubnet = security.Rule{Name: "rep_sub", Limit: 30, Window: time.Hour}
)

// Dependencies groups all services wired into the HTTP server.
type Dependencies struct {
	Config     config.Config
	Store      *store.Store
	Media      *media.Processor
	TextMod    *moderation.TextMatcher
	ImageMod   *moderation.GuardedImageModerator
	PoW        *security.PoWManager
	IPHasher   *security.IPHasher
	Limiter    *security.RateLimiter
	LoginGuard *security.LoginGuard
	Sessions   *security.SessionStore
	Notifier   *notify.Notifier
	Logger     *slog.Logger
	NowFn      func() time.Time
}

// Server serves both public student APIs and the protected admin API/UI.
type Server struct {
	cfg        config.Config
	store      *store.Store
	media      *media.Processor
	textMod    *moderation.TextMatcher
	imageMod   *moderation.GuardedImageModerator
	pow        *security.PoWManager
	ipHasher   *security.IPHasher
	limiter    *security.RateLimiter
	loginGuard *security.LoginGuard
	sessions    *security.SessionStore
	hubVerifier *hubauth.Verifier
	notifier    *notify.Notifier
	logger     *slog.Logger
	nowFn      func() time.Time
	handler    http.Handler
}

func NewServer(d Dependencies) *Server {
	nowFn := d.NowFn
	if nowFn == nil {
		nowFn = time.Now
	}
	logger := d.Logger
	if logger == nil {
		logger = slog.Default()
	}
	s := &Server{
		cfg:        d.Config,
		store:      d.Store,
		media:      d.Media,
		textMod:    d.TextMod,
		imageMod:   d.ImageMod,
		pow:        d.PoW,
		ipHasher:   d.IPHasher,
		limiter:    d.Limiter,
		loginGuard: d.LoginGuard,
		sessions:    d.Sessions,
		hubVerifier: hubauth.NewVerifier(d.Config.AdminHubSecret, 20<<20),
		notifier:    d.Notifier,
		logger:     logger,
		nowFn:      nowFn,
	}
	if s.hubVerifier != nil {
		s.hubVerifier.SetClock(nowFn)
	}
	mux := http.NewServeMux()

	// Health & public APIs
	mux.HandleFunc("GET /healthz", s.handleHealth)
	mux.HandleFunc("GET /api/v1/meta", s.handleMeta)
	mux.HandleFunc("GET /api/v1/challenge", s.handleChallenge)
	mux.HandleFunc("GET /api/v1/posts", s.handleListPosts)
	mux.HandleFunc("GET /api/v1/posts/{id}", s.handleGetPost)
	mux.HandleFunc("POST /api/v1/posts", s.handleCreatePost)
	mux.HandleFunc("POST /api/v1/posts/{id}/resolve", s.handleResolvePost)
	mux.HandleFunc("DELETE /api/v1/posts/{id}", s.handleDeletePost)
	mux.HandleFunc("POST /api/v1/posts/{id}/reports", s.handleCreateReport)
	mux.HandleFunc("POST /api/v1/my-posts/status", s.handleMyPostsStatus)
	mux.HandleFunc("GET /api/v1/images/{id}", s.handleGetPublicImage)

	// Embedded admin console & APIs
	mux.HandleFunc("GET /admin", s.handleAdminIndex)
	mux.HandleFunc("GET /admin/", s.handleAdminIndex)
	mux.HandleFunc("GET /admin/styles.css", s.handleAdminAsset("web/admin/styles.css", "text/css; charset=utf-8"))
	mux.HandleFunc("GET /admin/app.js", s.handleAdminAsset("web/admin/app.js", "application/javascript; charset=utf-8"))
	mux.HandleFunc("GET /admin/hub-panel.js", s.handleAdminHubPanel)

	mux.HandleFunc("POST /admin/api/v1/login", s.handleAdminLogin)
	mux.HandleFunc("POST /admin/api/v1/logout", s.handleAdminLogout)
	mux.HandleFunc("GET /admin/api/v1/session", s.handleAdminSession)
	mux.HandleFunc("GET /admin/api/v1/hub-summary", s.handleAdminHubSummary)
	mux.HandleFunc("GET /admin/api/v1/overview", s.handleAdminOverview)
	mux.HandleFunc("GET /admin/api/v1/posts", s.handleAdminListPosts)
	mux.HandleFunc("GET /admin/api/v1/images/{id}", s.handleAdminGetImage)
	mux.HandleFunc("POST /admin/api/v1/posts/{id}/action", s.handleAdminPostAction)
	mux.HandleFunc("GET /admin/api/v1/blocked-words", s.handleAdminListWords)
	mux.HandleFunc("POST /admin/api/v1/blocked-words", s.handleAdminAddWord)
	mux.HandleFunc("DELETE /admin/api/v1/blocked-words/{id}", s.handleAdminDeleteWord)
	mux.HandleFunc("GET /admin/api/v1/bans", s.handleAdminListBans)
	mux.HandleFunc("POST /admin/api/v1/bans", s.handleAdminAddBan)
	mux.HandleFunc("DELETE /admin/api/v1/bans/{hash}", s.handleAdminDeleteBan)
	mux.HandleFunc("GET /admin/api/v1/settings", s.handleAdminGetSettings)
	mux.HandleFunc("PUT /admin/api/v1/settings", s.handleAdminUpdateSettings)
	mux.HandleFunc("GET /admin/api/v1/audit-logs", s.handleAdminAuditLogs)

	s.handler = s.wrapMiddleware(mux)
	return s
}

func (s *Server) Handler() http.Handler {
	return s.handler
}

// ReloadBlockedWords refreshes the in-memory text screening snapshot from SQLite.
func (s *Server) ReloadBlockedWords(ctx context.Context) error {
	words, err := s.store.ListBlockedWords(ctx)
	if err != nil {
		return err
	}
	s.textMod.Replace(words)
	return nil
}

type statusRecorder struct {
	http.ResponseWriter
	status int
	errKey string
}

func (r *statusRecorder) WriteHeader(code int) {
	r.status = code
	r.ResponseWriter.WriteHeader(code)
}

func (s *Server) wrapMiddleware(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		start := time.Now()
		reqID := security.RandomHex(8)
		w.Header().Set("X-Request-Id", reqID)
		w.Header().Set("X-Content-Type-Options", "nosniff")
		w.Header().Set("Referrer-Policy", "no-referrer")

		rec := &statusRecorder{ResponseWriter: w, status: http.StatusOK}
		defer func() {
			if p := recover(); p != nil {
				s.logger.Error("http_panic",
					"reqId", reqID,
					"method", r.Method,
					"pattern", r.Pattern,
					"stackBytes", len(debug.Stack()),
				)
				writeJSONError(rec, http.StatusInternalServerError, domain.ErrInternalError, "服务暂时不可用", 0)
			}
			// Redacted structured log: no query strings, bodies, contacts, tokens, cookies, or raw IPs.
			attrs := []any{
				"reqId", reqID,
				"method", r.Method,
				"pattern", r.Pattern,
				"status", rec.status,
				"durationMs", time.Since(start).Milliseconds(),
			}
			if rec.errKey != "" {
				attrs = append(attrs, "errCode", rec.errKey)
			}
			s.logger.Info("http_request", attrs...)
		}()

		next.ServeHTTP(rec, r)
	})
}

func (s *Server) clientHashes(r *http.Request) (string, string) {
	addr := security.ExtractClientIP(r, s.cfg.TrustedProxies)
	return s.ipHasher.HashIP(addr), s.ipHasher.HashSubnet(addr)
}

func (s *Server) allowRules(w http.ResponseWriter, r *http.Request, ipHash, subnetHash string, ipRules []security.Rule, subnetRule security.Rule) bool {
	for _, rule := range ipRules {
		if ok, retry := s.limiter.Allow(rule, ipHash); !ok {
			writeJSONError(w, http.StatusTooManyRequests, domain.ErrRateLimited, "操作过于频繁，请稍后再试", int(retry.Seconds()))
			return false
		}
	}
	if ok, retry := s.limiter.Allow(subnetRule, subnetHash); !ok {
		writeJSONError(w, http.StatusTooManyRequests, domain.ErrRateLimited, "当前网络请求过于频繁，请稍后再试", int(retry.Seconds()))
		return false
	}
	return true
}

func drainBoundedBody(r *http.Request) {
	if r == nil || r.Body == nil {
		return
	}
	_, _ = io.Copy(io.Discard, io.LimitReader(r.Body, 2<<20))
}

func writeJSON(w http.ResponseWriter, status int, payload any) {
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.Header().Set("Cache-Control", "no-store")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(payload)
}

type apiErrorBody struct {
	Code    string `json:"code"`
	Message string `json:"message"`
}

type apiErrorResp struct {
	Error             apiErrorBody `json:"error"`
	RetryAfterSeconds int          `json:"retryAfterSeconds,omitempty"`
}

func writeJSONError(w http.ResponseWriter, status int, code, msg string, retryAfterSec int) {
	if rec, ok := w.(*statusRecorder); ok {
		rec.errKey = code
	}
	if retryAfterSec > 0 {
		w.Header().Set("Retry-After", strconv.Itoa(retryAfterSec))
	}
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.Header().Set("Cache-Control", "no-store")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(apiErrorResp{
		Error:             apiErrorBody{Code: code, Message: msg},
		RetryAfterSeconds: retryAfterSec,
	})
}
