package edge

import (
	"crypto/ecdsa"
	"crypto/elliptic"
	"crypto/rand"
	"crypto/tls"
	"crypto/x509"
	"crypto/x509/pkix"
	"math/big"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"testing"
	"time"
)

func selfSignedCert(t *testing.T, dnsNames ...string) *tls.Certificate {
	t.Helper()
	key, err := ecdsa.GenerateKey(elliptic.P256(), rand.Reader)
	if err != nil {
		t.Fatal(err)
	}
	tpl := &x509.Certificate{
		SerialNumber: big.NewInt(1),
		Subject:      pkix.Name{CommonName: dnsNames[0]},
		DNSNames:     dnsNames,
		NotBefore:    time.Now().Add(-time.Hour),
		NotAfter:     time.Now().Add(time.Hour),
		KeyUsage:     x509.KeyUsageDigitalSignature,
		ExtKeyUsage:  []x509.ExtKeyUsage{x509.ExtKeyUsageServerAuth},
	}
	der, err := x509.CreateCertificate(rand.Reader, tpl, tpl, &key.PublicKey, key)
	if err != nil {
		t.Fatal(err)
	}
	return &tls.Certificate{
		Certificate: [][]byte{der},
		PrivateKey:  key,
	}
}

func TestPQCTLSHandshakeAndEdgeGuards(t *testing.T) {
	var seenXFF, seenRealIP, seenProto string
	upstream := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		seenXFF = r.Header.Get("X-Forwarded-For")
		seenRealIP = r.Header.Get("X-Real-IP")
		seenProto = r.Header.Get("X-Forwarded-Proto")
		w.Header().Set("X-Content-Type-Options", "nosniff")
		w.WriteHeader(http.StatusOK)
		_, _ = w.Write([]byte("ok"))
	}))
	defer upstream.Close()

	acmeDir := t.TempDir()
	chalDir := filepath.Join(acmeDir, ".well-known", "acme-challenge")
	if err := os.MkdirAll(chalDir, 0o755); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(chalDir, "tok123"), []byte("proof"), 0o644); err != nil {
		t.Fatal(err)
	}

	cfg := Config{
		ACMEWebroot:        acmeDir,
		MaxConcurrentPerIP: 10,
		DefaultPerMinute:   120,
		DefaultBurst:       40,
		Routes: []RouteConfig{
			{
				Hosts:           []string{"eval.example.test"},
				CertFile:        "unused",
				KeyFile:         "unused",
				Upstream:        upstream.URL,
				BlockedPrefixes: []string{"/admin", "/internal"},
				MaxBodyBytes:    1 << 20,
				ReadTimeoutSec:  5,
			},
			{
				Hosts:     []string{"admin.example.test"},
				CertFile:  "unused",
				KeyFile:   "unused",
				Upstream:  upstream.URL,
				FrameDeny: true,
				RateRules: []RateRuleConfig{
					{Name: "login", Prefixes: []string{"/hub/api/v1/login"}, Methods: []string{"POST"}, PerMinute: 2, Burst: 2},
				},
			},
		},
	}
	srv, err := NewServer(cfg, nil)
	if err != nil {
		t.Fatal(err)
	}
	certs := NewCertStoreFromStatic(map[string]*tls.Certificate{
		"eval.example.test":  selfSignedCert(t, "eval.example.test"),
		"admin.example.test": selfSignedCert(t, "admin.example.test"),
	}, nil)

	tlsSrv := httptest.NewUnstartedServer(srv.HTTPSHandler())
	tlsSrv.TLS = BuildTLSConfig(certs)
	tlsSrv.StartTLS()
	defer tlsSrv.Close()

	// Verify TLS 1.3 X25519MLKEM768 hybrid post-quantum negotiation.
	conn, err := tls.Dial("tcp", tlsSrv.Listener.Addr().String(), &tls.Config{
		ServerName:         "eval.example.test",
		InsecureSkipVerify: true,
		CurvePreferences:   PreferredCurves,
	})
	if err != nil {
		t.Fatalf("tls dial failed: %v", err)
	}
	state := conn.ConnectionState()
	_ = conn.Close()
	if state.Version != tls.VersionTLS13 {
		t.Fatalf("expected TLS 1.3, got %x", state.Version)
	}
	if state.CurveID != tls.X25519MLKEM768 {
		t.Fatalf("expected X25519MLKEM768, got %s", state.CurveID)
	}

	client := &http.Client{
		Transport: &http.Transport{
			TLSClientConfig: &tls.Config{
				ServerName:         "eval.example.test",
				InsecureSkipVerify: true,
			},
		},
	}

	// Blocked prefixes return 404 before proxying.
	for _, path := range []string{"/admin", "/admin/api/v1/overview", "/internal/users/x/purge"} {
		req, _ := http.NewRequest(http.MethodGet, tlsSrv.URL+path, nil)
		req.Host = "eval.example.test"
		resp, err := client.Do(req)
		if err != nil {
			t.Fatal(err)
		}
		_ = resp.Body.Close()
		if resp.StatusCode != http.StatusNotFound {
			t.Fatalf("expected 404 for %s, got %d", path, resp.StatusCode)
		}
	}

	// Spoofed X-Forwarded-For is overwritten with peer IP.
	req, _ := http.NewRequest(http.MethodGet, tlsSrv.URL+"/healthz", nil)
	req.Host = "eval.example.test"
	req.Header.Set("X-Forwarded-For", "1.2.3.4")
	req.Header.Set("X-Real-IP", "5.6.7.8")
	resp, err := client.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	_ = resp.Body.Close()
	if resp.StatusCode != http.StatusOK || seenXFF != "127.0.0.1" || seenRealIP != "127.0.0.1" || seenProto != "https" {
		t.Fatalf("unexpected proxy headers: status=%d xff=%q real=%q proto=%q", resp.StatusCode, seenXFF, seenRealIP, seenProto)
	}
	if len(resp.Header.Values("X-Content-Type-Options")) != 1 {
		t.Fatalf("expected single X-Content-Type-Options header, got %v", resp.Header.Values("X-Content-Type-Options"))
	}

	// Strict login rate limit triggers 429 on 3rd POST.
	adminClient := &http.Client{
		Transport: &http.Transport{
			TLSClientConfig: &tls.Config{
				ServerName:         "admin.example.test",
				InsecureSkipVerify: true,
			},
		},
	}
	for i := 0; i < 3; i++ {
		r, _ := http.NewRequest(http.MethodPost, tlsSrv.URL+"/hub/api/v1/login", nil)
		r.Host = "admin.example.test"
		rs, err := adminClient.Do(r)
		if err != nil {
			t.Fatal(err)
		}
		_ = rs.Body.Close()
		if i < 2 && rs.StatusCode != http.StatusOK {
			t.Fatalf("expected 200 on attempt %d, got %d", i+1, rs.StatusCode)
		}
		if i == 2 && rs.StatusCode != http.StatusTooManyRequests {
			t.Fatalf("expected 429 on 3rd login attempt, got %d", rs.StatusCode)
		}
	}

	// HTTP handler: ACME challenge works, known host redirects 308, unknown host gets 421.
	httpHandler := srv.HTTPHandler()
	rec := httptest.NewRecorder()
	httpHandler.ServeHTTP(rec, httptest.NewRequest(http.MethodGet, "http://eval.example.test/.well-known/acme-challenge/tok123", nil))
	if rec.Code != http.StatusOK || rec.Body.String() != "proof" {
		t.Fatalf("acme failed: code=%d body=%q", rec.Code, rec.Body.String())
	}
	rec = httptest.NewRecorder()
	httpHandler.ServeHTTP(rec, httptest.NewRequest(http.MethodGet, "http://eval.example.test/api/v1/meta", nil))
	if rec.Code != http.StatusPermanentRedirect || rec.Header().Get("Location") != "https://eval.example.test/api/v1/meta" {
		t.Fatalf("redirect failed: code=%d loc=%q", rec.Code, rec.Header().Get("Location"))
	}
	rec = httptest.NewRecorder()
	httpHandler.ServeHTTP(rec, httptest.NewRequest(http.MethodGet, "http://evil.example.test/", nil))
	if rec.Code != http.StatusMisdirectedRequest {
		t.Fatalf("expected 421 for unknown host, got %d", rec.Code)
	}
}
