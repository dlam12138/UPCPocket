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
	"github.com/dlam12138/UPCPocket/services/common/hubcontract"
	"github.com/dlam12138/UPCPocket/services/dining/internal/config"
	"github.com/dlam12138/UPCPocket/services/dining/internal/domain"
	"github.com/dlam12138/UPCPocket/services/dining/internal/mailer"
	"github.com/dlam12138/UPCPocket/services/dining/internal/media"
	"github.com/dlam12138/UPCPocket/services/dining/internal/moderation"
	"github.com/dlam12138/UPCPocket/services/dining/internal/notify"
	"github.com/dlam12138/UPCPocket/services/dining/internal/security"
	"github.com/dlam12138/UPCPocket/services/dining/internal/store"
)

type ServerDeps struct {
	Config        config.Config
	Store         *store.Store
	CatalogMedia  *media.Processor
	ReviewMedia   *media.Processor
	TextMatcher   *moderation.TextMatcher
	ImageMod      *moderation.GuardedImageModerator
	Mailer        *mailer.GuardedMailer
	Notifier      *notify.Notifier
	AdminFS       fs.FS
	Logger        *slog.Logger
	IPHasher      *security.IPHasher
	EmailHasher   *security.EmailHasher
	OTPHasher     *security.OTPHasher
	PoW           *security.PoWManager
	RateLimiter   *security.RateLimiter
	AdminGuard    *security.LoginGuard
	AdminSessions *security.SessionStore
}

type Server struct {
	cfg           config.Config
	store         *store.Store
	catalogMedia  *media.Processor
	reviewMedia   *media.Processor
	textMatcher   *moderation.TextMatcher
	imageMod      *moderation.GuardedImageModerator
	mailer        *mailer.GuardedMailer
	notifier      *notify.Notifier
	adminFS       fs.FS
	logger        *slog.Logger
	ipHasher      *security.IPHasher
	emailHasher   *security.EmailHasher
	otpHasher     *security.OTPHasher
	pow           *security.PoWManager
	rl            *security.RateLimiter
	adminGuard            *security.LoginGuard
	adminSessions         *security.SessionStore
	hubVerifier           *hubauth.Verifier
	communityAuthVerifier *hubauth.Verifier
	internalHTTPClient    *http.Client
	nowFn                 func() time.Time
	mux                   *http.ServeMux
}

func NewServer(d ServerDeps) *Server {
	logger := d.Logger
	if logger == nil {
		logger = slog.New(slog.NewJSONHandler(io.Discard, nil))
	}
	s := &Server{
		cfg:                   d.Config,
		store:                 d.Store,
		catalogMedia:          d.CatalogMedia,
		reviewMedia:           d.ReviewMedia,
		textMatcher:           d.TextMatcher,
		imageMod:              d.ImageMod,
		mailer:                d.Mailer,
		notifier:              d.Notifier,
		adminFS:               d.AdminFS,
		logger:                logger,
		ipHasher:              d.IPHasher,
		emailHasher:           d.EmailHasher,
		otpHasher:             d.OTPHasher,
		pow:                   d.PoW,
		rl:                    d.RateLimiter,
		adminGuard:            d.AdminGuard,
		adminSessions:         d.AdminSessions,
		hubVerifier:           hubauth.NewVerifier(d.Config.AdminHubSecret, 20<<20),
		communityAuthVerifier: hubauth.NewVerifier(d.Config.CommunityAuthSecret, 64<<10),
		internalHTTPClient:    &http.Client{Timeout: 5 * time.Second},
		nowFn:                 time.Now,
		mux:                   http.NewServeMux(),
	}
	s.registerRoutes()
	return s
}

func (s *Server) SetClock(nowFn func() time.Time) {
	s.nowFn = nowFn
	if s.pow != nil {
		s.pow.SetClock(nowFn)
	}
	if s.rl != nil {
		s.rl.SetClock(nowFn)
	}
	if s.adminGuard != nil {
		s.adminGuard.SetClock(nowFn)
	}
	if s.adminSessions != nil {
		s.adminSessions.SetClock(nowFn)
	}
	if s.mailer != nil {
		s.mailer.SetClock(nowFn)
	}
	if s.hubVerifier != nil {
		s.hubVerifier.SetClock(nowFn)
	}
	if s.communityAuthVerifier != nil {
		s.communityAuthVerifier.SetClock(nowFn)
	}
}

func (s *Server) Handler() http.Handler {
	return s.withMiddleware(s.mux)
}

func (s *Server) registerRoutes() {
	// Health & public read APIs
	s.mux.HandleFunc("GET /healthz", s.handleHealth)
	s.mux.HandleFunc("GET /api/v1/meta", s.handleMeta)
	s.mux.HandleFunc("GET /api/v1/challenge", s.handleChallenge)
	s.mux.HandleFunc("GET /api/v1/catalog", s.handleCatalog)
	s.mux.HandleFunc("GET /api/v1/stalls/{id}", s.handleStallDetail)
	s.mux.HandleFunc("GET /api/v1/stalls/{id}/reviews", s.handleListStallReviews)
	s.mux.HandleFunc("GET /api/v1/catalog/photos/{id}", s.handleCatalogPhoto)
	s.mux.HandleFunc("GET /api/v1/review-images/{id}", s.handleReviewImagePublic)

	// Independent school email OTP auth APIs
	s.mux.HandleFunc("POST /api/v1/auth/send-code", s.handleSendCode)
	s.mux.HandleFunc("POST /api/v1/auth/register", s.handleRegister)
	s.mux.HandleFunc("POST /api/v1/auth/login", s.handleLogin)
	s.mux.HandleFunc("POST /api/v1/auth/reset-password", s.handleResetPassword)
	s.mux.HandleFunc("POST /api/v1/auth/logout", s.handleLogout)
	s.mux.HandleFunc("POST /api/v1/auth/logout-all", s.handleLogoutAll)
	s.mux.HandleFunc("GET /api/v1/auth/me", s.handleMe)
	s.mux.HandleFunc("DELETE /api/v1/auth/me", s.handleDeleteMe)
	s.mux.HandleFunc("PATCH /api/v1/auth/profile", s.handleUpdateProfile)

	// Loopback-only internal unified community auth introspection (blocked at Nginx)
	s.mux.HandleFunc("POST /internal/auth/v1/introspect", s.handleInternalIntrospect)

	// Authenticated review & interaction APIs
	s.mux.HandleFunc("POST /api/v1/stalls/{id}/reviews", s.handleCreateReview)
	s.mux.HandleFunc("PUT /api/v1/reviews/{id}", s.handleUpdateReview)
	s.mux.HandleFunc("DELETE /api/v1/reviews/{id}", s.handleDeleteReview)
	s.mux.HandleFunc("GET /api/v1/me/reviews", s.handleListMyReviews)
	s.mux.HandleFunc("POST /api/v1/reviews/{id}/like", s.handleLikeReview)
	s.mux.HandleFunc("DELETE /api/v1/reviews/{id}/like", s.handleUnlikeReview)
	s.mux.HandleFunc("GET /api/v1/me/favorites", s.handleListFavorites)
	s.mux.HandleFunc("PUT /api/v1/me/favorites/{stallId}", s.handleAddFavorite)
	s.mux.HandleFunc("DELETE /api/v1/me/favorites/{stallId}", s.handleRemoveFavorite)
	s.mux.HandleFunc("POST /api/v1/reviews/{id}/reports", s.handleReportReview)

	// Embedded Admin SPA
	s.mux.HandleFunc("GET /admin", s.handleAdminAsset("web/admin/index.html", "text/html; charset=utf-8"))
	s.mux.HandleFunc("GET /admin/", s.handleAdminAsset("web/admin/index.html", "text/html; charset=utf-8"))
	s.mux.HandleFunc("GET /admin/styles.css", s.handleAdminAsset("web/admin/styles.css", "text/css; charset=utf-8"))
	s.mux.HandleFunc("GET /admin/app.js", s.handleAdminAsset("web/admin/app.js", "application/javascript; charset=utf-8"))
	s.mux.HandleFunc("GET /admin/hub-panel.js", s.requireAdminScope(false, hubcontract.ScopeViewer, s.handleAdminAsset("web/admin/hub-panel.js", "application/javascript; charset=utf-8")))

	// Admin Auth & APIs
	s.mux.HandleFunc("POST /admin/api/v1/login", s.handleAdminLogin)
	s.mux.HandleFunc("POST /admin/api/v1/logout", s.requireAdmin(true, s.handleAdminLogout))
	s.mux.HandleFunc("GET /admin/api/v1/session", s.requireAdmin(false, s.handleAdminSession))
	s.mux.HandleFunc("GET /admin/api/v1/hub-summary", s.requireAdminScope(false, hubcontract.ScopeViewer, s.handleAdminHubSummary))
	s.mux.HandleFunc("GET /admin/api/v1/overview", s.requireAdminScope(false, hubcontract.ScopeViewer, s.handleAdminOverview))
	s.mux.HandleFunc("GET /admin/api/v1/reviews", s.requireAdminScope(false, hubcontract.ScopeViewer, s.handleAdminListReviews))
	s.mux.HandleFunc("POST /admin/api/v1/reviews/{id}/action", s.requireAdminScope(true, hubcontract.ScopeModerator, s.handleAdminReviewAction))
	s.mux.HandleFunc("GET /admin/api/v1/review-images/{id}", s.requireAdminScope(false, hubcontract.ScopeViewer, s.handleAdminReviewImage))

	s.mux.HandleFunc("GET /admin/api/v1/catalog", s.requireAdminScope(false, hubcontract.ScopeViewer, s.handleAdminGetCatalog))
	s.mux.HandleFunc("GET /admin/api/v1/catalog/photos/{id}", s.requireAdminScope(false, hubcontract.ScopeViewer, s.handleCatalogPhoto))
	s.mux.HandleFunc("POST /admin/api/v1/canteens", s.requireAdminScope(true, hubcontract.ScopeModerator, s.handleAdminUpsertCanteen))
	s.mux.HandleFunc("PUT /admin/api/v1/canteens/{id}", s.requireAdminScope(true, hubcontract.ScopeModerator, s.handleAdminUpsertCanteen))
	s.mux.HandleFunc("POST /admin/api/v1/floors", s.requireAdminScope(true, hubcontract.ScopeModerator, s.handleAdminUpsertFloor))
	s.mux.HandleFunc("PUT /admin/api/v1/floors/{id}", s.requireAdminScope(true, hubcontract.ScopeModerator, s.handleAdminUpsertFloor))
	s.mux.HandleFunc("POST /admin/api/v1/stalls", s.requireAdminScope(true, hubcontract.ScopeModerator, s.handleAdminUpsertStall))
	s.mux.HandleFunc("PUT /admin/api/v1/stalls/{id}", s.requireAdminScope(true, hubcontract.ScopeModerator, s.handleAdminUpsertStall))
	s.mux.HandleFunc("PUT /admin/api/v1/stalls/{id}/dishes", s.requireAdminScope(true, hubcontract.ScopeModerator, s.handleAdminReplaceDishes))
	s.mux.HandleFunc("POST /admin/api/v1/catalog/photos", s.requireAdminScope(true, hubcontract.ScopeModerator, s.handleAdminUploadCatalogPhoto))

	s.mux.HandleFunc("GET /admin/api/v1/users", s.requireAdminScope(false, hubcontract.ScopeViewer, s.handleAdminListUsers))
	s.mux.HandleFunc("POST /admin/api/v1/users/{id}/status", s.requireAdminScope(true, hubcontract.ScopeModerator, s.handleAdminSetUserStatus))

	s.mux.HandleFunc("GET /admin/api/v1/blocked-words", s.requireAdminScope(false, hubcontract.ScopeViewer, s.handleAdminListWords))
	s.mux.HandleFunc("POST /admin/api/v1/blocked-words", s.requireAdminScope(true, hubcontract.ScopeModerator, s.handleAdminAddWord))
	s.mux.HandleFunc("DELETE /admin/api/v1/blocked-words/{id}", s.requireAdminScope(true, hubcontract.ScopeModerator, s.handleAdminDeleteWord))

	s.mux.HandleFunc("GET /admin/api/v1/bans", s.requireAdminScope(false, hubcontract.ScopeViewer, s.handleAdminListBans))
	s.mux.HandleFunc("POST /admin/api/v1/bans", s.requireAdminScope(true, hubcontract.ScopeModerator, s.handleAdminAddBan))
	s.mux.HandleFunc("DELETE /admin/api/v1/bans/{hash}", s.requireAdminScope(true, hubcontract.ScopeModerator, s.handleAdminDeleteBan))

	s.mux.HandleFunc("GET /admin/api/v1/settings", s.requireAdminScope(false, hubcontract.ScopeViewer, s.handleAdminGetSettings))
	s.mux.HandleFunc("PUT /admin/api/v1/settings", s.requireAdminScope(true, hubcontract.ScopeModuleAdmin, s.handleAdminUpdateSettings))
	s.mux.HandleFunc("GET /admin/api/v1/audit-logs", s.requireAdminScope(false, hubcontract.ScopeViewer, s.handleAdminAuditLogs))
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
			w.Header().Set("Content-Security-Policy", "default-src 'self'; img-src 'self' data:; style-src 'self'; script-src 'self'; frame-ancestors 'none'")
		} else {
			w.Header().Set("Cache-Control", "no-store")
		}

		rec := &statusRecorder{ResponseWriter: w, status: http.StatusOK}
		defer func() {
			if p := recover(); p != nil {
				s.logger.Error("http_panic", "method", r.Method, "pattern", r.Pattern, "stackBytes", len(debug.Stack()))
				writeError(rec, http.StatusInternalServerError, domain.ErrCodeInternalError, "服务暂时不可用。")
			}
			// Strictly redacted request log: method, matched route pattern, status, latency only.
			// Never log query strings, headers, cookies, tokens, emails, OTPs, raw IPs, or bodies.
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
		maxBytes = 64 * 1024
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

func (s *Server) callerHashes(r *http.Request) (addr netip.Addr, ipHash, subnetHash string) {
	addr = security.ExtractClientIP(r, s.cfg.TrustedProxyCIDRs)
	ipHash = s.ipHasher.HashIP(addr)
	subnetHash = s.ipHasher.HashSubnet(addr)
	return
}

func (s *Server) checkRate(w http.ResponseWriter, rule security.Rule, key string) bool {
	ok, retry := s.rl.Allow(rule, key)
	if !ok {
		writeRateLimited(w, retry)
		return false
	}
	return true
}

func (s *Server) reloadWords(ctx context.Context) {
	words, err := s.store.ListBlockedWords(ctx)
	if err == nil && s.textMatcher != nil {
		s.textMatcher.Replace(words)
	}
}

func (s *Server) alert(key, title, message string) {
	if s.notifier != nil {
		s.notifier.Send(key, title, message)
	}
}

func extractBearerToken(r *http.Request) string {
	auth := strings.TrimSpace(r.Header.Get("Authorization"))
	if auth == "" {
		return ""
	}
	if len(auth) > 7 && strings.EqualFold(auth[:7], "Bearer ") {
		return strings.TrimSpace(auth[7:])
	}
	return ""
}

func (s *Server) optionalUser(r *http.Request) (store.UserPublic, string, bool) {
	tok := extractBearerToken(r)
	if tok == "" {
		return store.UserPublic{}, "", false
	}
	tokenHash := security.HashSessionToken(tok)
	ttlSec := int64(s.cfg.UserSessionTTL.Seconds())
	u, _, err := s.store.GetSessionWithUser(r.Context(), tokenHash, s.nowFn().Unix(), ttlSec)
	if err != nil {
		return store.UserPublic{}, "", false
	}
	return u, tokenHash, true
}

func (s *Server) requireUser(w http.ResponseWriter, r *http.Request, checkWritable bool) (store.UserPublic, string, bool) {
	u, tokenHash, ok := s.optionalUser(r)
	if !ok {
		writeError(w, http.StatusUnauthorized, domain.ErrCodeAuthRequired, "请先登录校园评价账号。")
		return store.UserPublic{}, "", false
	}
	if u.Status == domain.UserStatusBanned {
		writeError(w, http.StatusForbidden, domain.ErrCodeUserBanned, "账号已被封禁，无法操作。")
		return store.UserPublic{}, "", false
	}
	if checkWritable && u.Status == domain.UserStatusMuted && u.MuteUntil > s.nowFn().Unix() {
		writeError(w, http.StatusForbidden, domain.ErrCodeUserMuted, "账号禁言中，暂不可发布或修改评价。")
		return store.UserPublic{}, "", false
	}
	return u, tokenHash, true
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
