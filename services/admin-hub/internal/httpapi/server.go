package httpapi

import (
	"encoding/json"
	"io"
	"io/fs"
	"log/slog"
	"net/http"
	"runtime/debug"
	"strings"
	"time"

	"github.com/dlam12138/UPCPocket/services/admin-hub/internal/config"
	"github.com/dlam12138/UPCPocket/services/admin-hub/internal/proxy"
	"github.com/dlam12138/UPCPocket/services/admin-hub/internal/security"
	"github.com/dlam12138/UPCPocket/services/admin-hub/internal/store"
)

const (
	SessionCookieName = "upcpocket_hub_session"
	hubCSP            = "default-src 'self'; img-src 'self' data:; style-src 'self'; script-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'self'"
)

type ServerDeps struct {
	Config     config.Config
	Store      *store.Store
	Proxy      *proxy.Client
	IPHasher   *security.IPHasher
	LoginGuard *security.LoginGuard
	StaticFS   fs.FS
	Logger     *slog.Logger
}

type Server struct {
	cfg        config.Config
	modules    map[string]config.ModuleConfig
	store      *store.Store
	proxy      *proxy.Client
	ipHasher   *security.IPHasher
	loginGuard *security.LoginGuard
	totpKey    []byte
	staticFS   fs.FS
	logger     *slog.Logger
	nowFn      func() time.Time
	mux        *http.ServeMux
}

func NewServer(d ServerDeps) *Server {
	logger := d.Logger
	if logger == nil {
		logger = slog.New(slog.NewJSONHandler(io.Discard, nil))
	}
	modMap := make(map[string]config.ModuleConfig, len(d.Config.Modules))
	for _, m := range d.Config.Modules {
		modMap[m.ID] = m
	}
	master := d.Config.TOTPMasterSecret
	if master == "" {
		master = d.Config.IPHashSecret
	}
	totpKey, _ := security.DeriveTOTPKey(master)
	s := &Server{
		cfg:        d.Config,
		modules:    modMap,
		store:      d.Store,
		proxy:      d.Proxy,
		ipHasher:   d.IPHasher,
		loginGuard: d.LoginGuard,
		totpKey:    totpKey,
		staticFS:   d.StaticFS,
		logger:     logger,
		nowFn:      time.Now,
		mux:        http.NewServeMux(),
	}
	s.registerRoutes()
	return s
}

func (s *Server) SetClock(nowFn func() time.Time) {
	if nowFn == nil {
		return
	}
	s.nowFn = nowFn
	if s.loginGuard != nil {
		s.loginGuard.SetClock(nowFn)
	}
	if s.proxy != nil {
		s.proxy.SetClock(nowFn)
	}
}

func (s *Server) Handler() http.Handler {
	return s.withMiddleware(s.mux)
}

func (s *Server) registerRoutes() {
	s.mux.HandleFunc("GET /healthz", s.handleHealth)
	s.mux.HandleFunc("GET /{$}", s.handleStaticAsset("web/hub/index.html", "text/html; charset=utf-8"))
	s.mux.HandleFunc("GET /styles.css", s.handleStaticAsset("web/hub/styles.css", "text/css; charset=utf-8"))
	s.mux.HandleFunc("GET /app.js", s.handleStaticAsset("web/hub/app.js", "application/javascript; charset=utf-8"))

	s.mux.HandleFunc("POST /hub/api/v1/login", s.handleLogin)
	s.mux.HandleFunc("POST /hub/api/v1/logout", s.handleLogout)
	s.mux.HandleFunc("GET /hub/api/v1/session", s.handleSession)
	s.mux.HandleFunc("POST /hub/api/v1/me/password", s.handleChangeOwnPassword)
	s.mux.HandleFunc("POST /hub/api/v1/me/totp/setup", s.requireActive(true, false, s.handleTOTPSetup))
	s.mux.HandleFunc("POST /hub/api/v1/me/totp/enable", s.requireActive(true, false, s.handleTOTPEnable))
	s.mux.HandleFunc("POST /hub/api/v1/me/totp/disable", s.requireActive(true, false, s.handleTOTPDisable))

	s.mux.HandleFunc("GET /hub/api/v1/overview", s.requireActive(false, false, s.handleOverview))
	s.mux.HandleFunc("GET /hub/modules/{moduleId}/panel.js", s.requireActive(false, false, s.handleModulePanel))
	s.mux.HandleFunc("/hub/api/v1/modules/{moduleId}/{subpath...}", s.handleModuleProxy)

	s.mux.HandleFunc("GET /hub/api/v1/admins", s.requireActive(false, true, s.handleListAdmins))
	s.mux.HandleFunc("POST /hub/api/v1/admins", s.requireActive(true, true, s.handleCreateAdmin))
	s.mux.HandleFunc("PATCH /hub/api/v1/admins/{id}", s.requireActive(true, true, s.handleUpdateAdmin))
	s.mux.HandleFunc("POST /hub/api/v1/admins/{id}/reset-password", s.requireActive(true, true, s.handleResetAdminPassword))
	s.mux.HandleFunc("POST /hub/api/v1/admins/{id}/reset-totp", s.requireActive(true, true, s.handleResetAdminTOTP))
	s.mux.HandleFunc("POST /hub/api/v1/admins/{id}/revoke-sessions", s.requireActive(true, true, s.handleRevokeAdminSessions))
	s.mux.HandleFunc("GET /hub/api/v1/audit-logs", s.requireActive(false, true, s.handleListAuditLogs))
}

type statusRecorder struct {
	http.ResponseWriter
	status int
}

func (r *statusRecorder) WriteHeader(code int) {
	r.status = code
	r.ResponseWriter.WriteHeader(code)
}

func (s *Server) withMiddleware(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		start := time.Now()
		w.Header().Set("X-Content-Type-Options", "nosniff")
		w.Header().Set("Referrer-Policy", "no-referrer")
		w.Header().Set("X-Frame-Options", "DENY")
		w.Header().Set("Cache-Control", "no-store")
		w.Header().Set("Content-Security-Policy", hubCSP)

		rec := &statusRecorder{ResponseWriter: w, status: http.StatusOK}
		defer func() {
			if p := recover(); p != nil {
				s.logger.Error("http_panic", "method", r.Method, "pattern", r.Pattern, "stackBytes", len(debug.Stack()))
				writeError(rec, http.StatusInternalServerError, "INTERNAL_ERROR", "服务暂时不可用。")
			}
			route := r.Pattern
			if route == "" {
				route = "unmatched"
			}
			// Strictly redacted log: no queries, bodies, passwords, cookies, or raw IPs.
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

func (s *Server) handleHealth(w http.ResponseWriter, _ *http.Request) {
	writeJSON(w, http.StatusOK, map[string]any{"ok": true})
}

func (s *Server) handleStaticAsset(name, contentType string) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != "/" && name == "web/hub/index.html" {
			writeError(w, http.StatusNotFound, "NOT_FOUND", "页面不存在。")
			return
		}
		if s.staticFS == nil {
			http.NotFound(w, r)
			return
		}
		data, err := fs.ReadFile(s.staticFS, name)
		if err != nil {
			writeError(w, http.StatusNotFound, "NOT_FOUND", "资源不存在。")
			return
		}
		w.Header().Set("Content-Type", contentType)
		w.WriteHeader(http.StatusOK)
		_, _ = w.Write(data)
	}
}

func writeJSON(w http.ResponseWriter, status int, payload any) {
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(payload)
}

func writeError(w http.ResponseWriter, status int, code, msg string) {
	writeJSON(w, status, map[string]any{
		"error": map[string]string{
			"code":    code,
			"message": msg,
		},
	})
}

func decodeJSONStrict(w http.ResponseWriter, r *http.Request, limit int64, dst any) error {
	r.Body = http.MaxBytesReader(w, r.Body, limit)
	dec := json.NewDecoder(r.Body)
	dec.DisallowUnknownFields()
	if err := dec.Decode(dst); err != nil {
		return err
	}
	return nil
}

func isValidHeaderCSRF(expected, actual string) bool {
	if expected == "" || actual == "" || len(expected) != len(actual) {
		return false
	}
	var diff byte
	for i := 0; i < len(expected); i++ {
		diff |= expected[i] ^ actual[i]
	}
	return diff == 0
}

func cleanClientIPHash(s *Server, r *http.Request) string {
	ip := security.ExtractClientIP(r, s.cfg.TrustedProxies)
	return s.ipHasher.HashIP(ip)
}

func isMutatingMethod(method string) bool {
	m := strings.ToUpper(method)
	return m != http.MethodGet && m != http.MethodHead && m != http.MethodOptions
}
