package edge

import (
	"compress/gzip"
	"crypto/tls"
	"fmt"
	"io"
	"log/slog"
	"net"
	"net/http"
	"net/http/httputil"
	"net/url"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"time"
)

const hstsHeader = "max-age=31536000; includeSubDomains"

// PreferredCurves enforces hybrid post-quantum TLS 1.3 key exchange (ML-KEM) first,
// seamlessly falling back to classical X25519/P-256/P-384 for older clients.
var PreferredCurves = []tls.CurveID{
	tls.X25519MLKEM768,
	tls.SecP256r1MLKEM768,
	tls.SecP384r1MLKEM1024,
	tls.X25519,
	tls.CurveP256,
	tls.CurveP384,
}

func BuildTLSConfig(certs *CertStore) *tls.Config {
	return &tls.Config{
		MinVersion:       tls.VersionTLS12,
		CurvePreferences: PreferredCurves,
		NextProtos:       []string{"h2", "http/1.1"},
		GetCertificate:   certs.GetCertificate,
	}
}

type routeRuntime struct {
	cfg   RouteConfig
	proxy *httputil.ReverseProxy
}

type Server struct {
	cfg     Config
	routes  map[string]*routeRuntime
	limiter *IPLimiter
	logger  *slog.Logger
}

func NewServer(cfg Config, logger *slog.Logger) (*Server, error) {
	if logger == nil {
		logger = slog.New(slog.NewJSONHandler(io.Discard, nil))
	}
	s := &Server{
		cfg:     cfg,
		routes:  make(map[string]*routeRuntime),
		limiter: NewIPLimiter(16384, cfg.MaxConcurrentPerIP),
		logger:  logger,
	}
	for _, rc := range cfg.Routes {
		rt := &routeRuntime{cfg: rc}
		if rc.Upstream != "" {
			target, err := url.Parse(rc.Upstream)
			if err != nil {
				return nil, fmt.Errorf("parse upstream %q: %w", rc.Upstream, err)
			}
			timeout := time.Duration(rc.ReadTimeoutSec) * time.Second
			rp := &httputil.ReverseProxy{
				Rewrite: func(pr *httputil.ProxyRequest) {
					pr.SetURL(target)
					pr.Out.Host = pr.In.Host
					// Never trust client-supplied forwarding headers.
					pr.Out.Header.Del("X-Forwarded-For")
					pr.Out.Header.Del("X-Real-IP")
					pr.Out.Header.Del("Forwarded")
					peer := peerIP(pr.In.RemoteAddr)
					pr.Out.Header.Set("X-Real-IP", peer)
					pr.Out.Header.Set("X-Forwarded-For", peer)
					pr.Out.Header.Set("X-Forwarded-Proto", "https")
				},
				Transport: &http.Transport{
					DialContext: (&net.Dialer{
						Timeout:   5 * time.Second,
						KeepAlive: 30 * time.Second,
					}).DialContext,
					MaxIdleConns:          128,
					MaxIdleConnsPerHost:   32,
					IdleConnTimeout:       60 * time.Second,
					ResponseHeaderTimeout: timeout,
				},
				ModifyResponse: func(resp *http.Response) error {
					resp.Header.Set("Strict-Transport-Security", hstsHeader)
					resp.Header.Set("X-Content-Type-Options", "nosniff")
					resp.Header.Set("Referrer-Policy", "no-referrer")
					if rc.FrameDeny {
						resp.Header.Set("X-Frame-Options", "DENY")
					}
					resp.Header.Del("Server")
					return nil
				},
				ErrorHandler: func(w http.ResponseWriter, _ *http.Request, _ error) {
					writeSecurityHeaders(w, rc.FrameDeny)
					w.Header().Set("Content-Type", "application/json; charset=utf-8")
					w.WriteHeader(http.StatusBadGateway)
					_, _ = w.Write([]byte(`{"error":{"code":"BAD_GATEWAY","message":"服务暂时不可用"}}`))
				},
			}
			rt.proxy = rp
		}
		for _, h := range rc.Hosts {
			s.routes[normalizeHost(h)] = rt
		}
	}
	return s, nil
}

func (s *Server) Limiter() *IPLimiter {
	return s.limiter
}

// HTTPHandler serves ACME HTTP-01 challenges strictly inside acmeWebroot and 308-redirects known hosts to HTTPS.
func (s *Server) HTTPHandler() http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		host := normalizeHost(r.Host)
		if _, ok := s.routes[host]; !ok {
			w.WriteHeader(http.StatusMisdirectedRequest)
			return
		}
		if strings.HasPrefix(r.URL.Path, "/.well-known/acme-challenge/") {
			if s.serveACME(w, r) {
				return
			}
			http.NotFound(w, r)
			return
		}
		target := "https://" + host + r.URL.RequestURI()
		http.Redirect(w, r, target, http.StatusPermanentRedirect)
	})
}

func (s *Server) serveACME(w http.ResponseWriter, r *http.Request) bool {
	if s.cfg.ACMEWebroot == "" || (r.Method != http.MethodGet && r.Method != http.MethodHead) {
		return false
	}
	rel := strings.TrimPrefix(r.URL.Path, "/")
	cleanRel := filepath.Clean(filepath.FromSlash(rel))
	if strings.HasPrefix(cleanRel, "..") || filepath.IsAbs(cleanRel) {
		return false
	}
	rootAbs, err := filepath.Abs(s.cfg.ACMEWebroot)
	if err != nil {
		return false
	}
	full := filepath.Join(rootAbs, cleanRel)
	if !strings.HasPrefix(full, rootAbs+string(os.PathSeparator)) {
		return false
	}
	info, err := os.Stat(full)
	if err != nil || info.IsDir() {
		return false
	}
	// Resolve symlinks to prevent escaping acmeWebroot.
	realRoot, err := filepath.EvalSymlinks(rootAbs)
	if err != nil {
		return false
	}
	realFull, err := filepath.EvalSymlinks(full)
	if err != nil || !strings.HasPrefix(realFull, realRoot+string(os.PathSeparator)) {
		return false
	}
	http.ServeFile(w, r, realFull)
	return true
}

type statusWriter struct {
	http.ResponseWriter
	status int
}

func (sw *statusWriter) WriteHeader(code int) {
	sw.status = code
	sw.ResponseWriter.WriteHeader(code)
}

func (s *Server) HTTPSHandler() http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		start := time.Now()
		host := normalizeHost(r.Host)
		sw := &statusWriter{ResponseWriter: w, status: http.StatusOK}
		defer func() {
			tlsVer := ""
			tlsCurve := ""
			if r.TLS != nil {
				tlsVer = tls.VersionName(r.TLS.Version)
				tlsCurve = r.TLS.CurveID.String()
			}
			// Strictly redacted log: no queries, cookies, auth headers, or raw IPs.
			s.logger.Info("edge_request",
				"method", r.Method,
				"host", host,
				"status", sw.status,
				"latencyMs", time.Since(start).Milliseconds(),
				"tlsVersion", tlsVer,
				"tlsCurve", tlsCurve,
			)
		}()

		rt, ok := s.routes[host]
		if !ok {
			sw.WriteHeader(http.StatusMisdirectedRequest)
			return
		}
		if rt.cfg.RedirectTo != "" {
			writeSecurityHeaders(sw, rt.cfg.FrameDeny)
			http.Redirect(sw, r, strings.TrimRight(rt.cfg.RedirectTo, "/")+r.URL.RequestURI(), http.StatusPermanentRedirect)
			return
		}

		ip := peerIP(r.RemoteAddr)
		if !s.limiter.AcquireInflight(ip) {
			writeSecurityHeaders(sw, rt.cfg.FrameDeny)
			sw.Header().Set("Retry-After", "2")
			sw.Header().Set("Content-Type", "application/json; charset=utf-8")
			sw.WriteHeader(http.StatusTooManyRequests)
			_, _ = sw.Write([]byte(`{"error":{"code":"RATE_LIMITED","message":"并发请求过多，请稍后再试。"}}`))
			return
		}
		defer s.limiter.ReleaseInflight(ip)

		if allowed, retry := s.checkRateLimits(rt.cfg, r, ip); !allowed {
			writeSecurityHeaders(sw, rt.cfg.FrameDeny)
			sw.Header().Set("Retry-After", strconv.Itoa(retry))
			sw.Header().Set("Content-Type", "application/json; charset=utf-8")
			sw.WriteHeader(http.StatusTooManyRequests)
			_, _ = sw.Write([]byte(`{"error":{"code":"RATE_LIMITED","message":"请求过于频繁，请稍后再试。"}}`))
			return
		}

		for _, blocked := range rt.cfg.BlockedPrefixes {
			if blocked != "" && strings.HasPrefix(r.URL.Path, blocked) {
				writeSecurityHeaders(sw, rt.cfg.FrameDeny)
				http.NotFound(sw, r)
				return
			}
		}

		if rt.cfg.StaticDir != "" {
			writeSecurityHeaders(sw, rt.cfg.FrameDeny)
			s.serveStatic(sw, r, rt.cfg.StaticDir)
			return
		}

		r.Body = http.MaxBytesReader(sw, r.Body, rt.cfg.MaxBodyBytes)
		rt.proxy.ServeHTTP(sw, r)
	})
}

func (s *Server) checkRateLimits(rc RouteConfig, r *http.Request, ip string) (bool, int) {
	path := r.URL.Path
	for _, rule := range rc.RateRules {
		if !methodMatches(rule.Methods, r.Method) {
			continue
		}
		for _, pfx := range rule.Prefixes {
			if strings.HasPrefix(path, pfx) {
				if ok, retry := s.limiter.Allow(rc.Hosts[0]+":"+rule.Name, ip, rule.PerMinute, rule.Burst); !ok {
					return false, retry
				}
				break
			}
		}
	}
	return s.limiter.Allow(rc.Hosts[0]+":default", ip, s.cfg.DefaultPerMinute, s.cfg.DefaultBurst)
}

func methodMatches(allowed []string, actual string) bool {
	if len(allowed) == 0 {
		return true
	}
	for _, m := range allowed {
		if strings.EqualFold(m, actual) {
			return true
		}
	}
	return false
}

func (s *Server) serveStatic(w http.ResponseWriter, r *http.Request, staticDir string) {
	if r.Method != http.MethodGet && r.Method != http.MethodHead {
		w.WriteHeader(http.StatusMethodNotAllowed)
		return
	}
	rootAbs, err := filepath.Abs(staticDir)
	if err != nil {
		http.NotFound(w, r)
		return
	}
	reqPath := strings.TrimPrefix(r.URL.Path, "/")
	cleanRel := filepath.Clean(filepath.FromSlash(reqPath))
	if strings.HasPrefix(cleanRel, "..") || filepath.IsAbs(cleanRel) {
		http.NotFound(w, r)
		return
	}
	full := rootAbs
	if cleanRel != "." && cleanRel != "" {
		full = filepath.Join(rootAbs, cleanRel)
	}
	info, err := os.Stat(full)
	if err != nil {
		http.NotFound(w, r)
		return
	}
	if info.IsDir() {
		full = filepath.Join(full, "index.html")
		info, err = os.Stat(full)
		if err != nil || info.IsDir() {
			http.NotFound(w, r)
			return
		}
	}
	realRoot, err := filepath.EvalSymlinks(rootAbs)
	if err != nil {
		http.NotFound(w, r)
		return
	}
	realFull, err := filepath.EvalSymlinks(full)
	if err != nil || (realFull != realRoot && !strings.HasPrefix(realFull, realRoot+string(os.PathSeparator))) {
		http.NotFound(w, r)
		return
	}
	w.Header().Set("Cache-Control", "no-cache")
	ext := strings.ToLower(filepath.Ext(realFull))
	compressible := ext == ".css" || ext == ".js" || ext == ".json" || ext == ".svg" || ext == ".html"
	if compressible && info.Size() >= 1024 && strings.Contains(r.Header.Get("Accept-Encoding"), "gzip") && r.Method == http.MethodGet {
		w.Header().Add("Vary", "Accept-Encoding")
		w.Header().Set("Content-Encoding", "gzip")
		f, err := os.Open(realFull)
		if err != nil {
			http.NotFound(w, r)
			return
		}
		defer f.Close()
		switch ext {
		case ".html":
			w.Header().Set("Content-Type", "text/html; charset=utf-8")
		case ".css":
			w.Header().Set("Content-Type", "text/css; charset=utf-8")
		case ".js":
			w.Header().Set("Content-Type", "application/javascript; charset=utf-8")
		case ".json":
			w.Header().Set("Content-Type", "application/json; charset=utf-8")
		case ".svg":
			w.Header().Set("Content-Type", "image/svg+xml")
		}
		gz := gzip.NewWriter(w)
		defer gz.Close()
		_, _ = io.Copy(gz, f)
		return
	}
	http.ServeFile(w, r, realFull)
}

func writeSecurityHeaders(w http.ResponseWriter, frameDeny bool) {
	w.Header().Set("Strict-Transport-Security", hstsHeader)
	w.Header().Set("X-Content-Type-Options", "nosniff")
	w.Header().Set("Referrer-Policy", "no-referrer")
	if frameDeny {
		w.Header().Set("X-Frame-Options", "DENY")
	}
}

func peerIP(remoteAddr string) string {
	host, _, err := net.SplitHostPort(strings.TrimSpace(remoteAddr))
	if err != nil {
		return strings.TrimSpace(remoteAddr)
	}
	return host
}
