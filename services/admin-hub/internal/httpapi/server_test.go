package httpapi

import (
	"bytes"
	"context"
	"encoding/base32"
	"encoding/base64"
	"encoding/json"
	"image/png"
	"net/http"
	"net/http/httptest"
	"path/filepath"
	"strings"
	"testing"
	"time"

	adminhub "github.com/dlam12138/UPCPocket/services/admin-hub"
	"github.com/dlam12138/UPCPocket/services/admin-hub/internal/config"
	"github.com/dlam12138/UPCPocket/services/admin-hub/internal/proxy"
	"github.com/dlam12138/UPCPocket/services/admin-hub/internal/security"
	"github.com/dlam12138/UPCPocket/services/admin-hub/internal/store"
	"github.com/dlam12138/UPCPocket/services/common/hubauth"
	"github.com/dlam12138/UPCPocket/services/common/hubcontract"
)

func TestHubEndToEndRBACProxyAndOverviewIsolation(t *testing.T) {
	ctx := context.Background()
	now := time.Unix(1798280000, 0)
	lfSecret := strings.Repeat("L", 40)
	dnSecret := strings.Repeat("D", 40)

	// Downstream mock for lost-found (healthy, enforces hub HMAC).
	lfVerifier := hubauth.NewVerifier(lfSecret, 1024*1024)
	lfVerifier.SetClock(func() time.Time { return now })
	lfMux := http.NewServeMux()
	lfMux.HandleFunc("GET /admin/api/v1/hub-summary", func(w http.ResponseWriter, r *http.Request) {
		if _, err := lfVerifier.VerifyRequest(r); err != nil {
			http.Error(w, err.Error(), http.StatusUnauthorized)
			return
		}
		writeJSON(w, http.StatusOK, hubcontract.Summary{
			ModuleID: "lost-found", Healthy: true, ServiceMode: "NORMAL", PendingCount: 4, ReportedCount: 1,
		})
	})
	lfMux.HandleFunc("POST /admin/api/v1/posts/abc/action", func(w http.ResponseWriter, r *http.Request) {
		claims, err := lfVerifier.VerifyRequest(r)
		if err != nil {
			http.Error(w, err.Error(), http.StatusUnauthorized)
			return
		}
		writeJSON(w, http.StatusOK, map[string]any{"actor": claims.Actor, "scope": claims.Scope})
	})
	lfMux.HandleFunc("GET /admin/hub-panel.js", func(w http.ResponseWriter, r *http.Request) {
		if _, err := lfVerifier.VerifyRequest(r); err != nil {
			http.Error(w, err.Error(), http.StatusUnauthorized)
			return
		}
		w.Header().Set("Content-Type", "application/javascript")
		_, _ = w.Write([]byte("window.HubModules.register('lost-found',{mount(){},unmount(){}});"))
	})
	lfSrv := httptest.NewServer(lfMux)
	defer lfSrv.Close()

	// Downstream dining intentionally closed to verify overview isolation.
	dnSrv := httptest.NewServer(http.NewServeMux())
	dnURL := dnSrv.URL
	dnSrv.Close()

	st, err := store.Open(ctx, filepath.Join(t.TempDir(), "hub.db"))
	if err != nil {
		t.Fatal(err)
	}
	defer func() { _ = st.Close() }()

	_, initPW, created, err := st.EnsureSuperAdmin(ctx, "admin", "超管", now.Unix())
	if err != nil || !created {
		t.Fatalf("bootstrap failed: %v", err)
	}

	cfg := config.Config{
		AdminCookieSecure: false,
		SessionIdleTTL:    time.Hour,
		SessionMaxTTL:     4 * time.Hour,
		MaxProxyBodyBytes: 1024 * 1024,
		UpstreamTimeout:   5 * time.Second,
		SummaryTimeout:    time.Second,
		Modules: []config.ModuleConfig{
			{
				ID: "lost-found", Name: "失物招领", Description: "失物",
				BaseURL: lfSrv.URL, Secret: lfSecret,
				SummaryPath: "/admin/api/v1/hub-summary", PanelPath: "/admin/hub-panel.js", APIPrefix: "/admin/api/v1",
				Policies: []config.RoutePolicy{
					{Method: "POST", PathPrefix: "/posts/", Scope: hubcontract.ScopeModerator},
					{Method: "PUT", PathPrefix: "/settings", Exact: true, Scope: hubcontract.ScopeModuleAdmin},
				},
			},
			{
				ID: "dining", Name: "食堂评价", Description: "食堂",
				BaseURL: dnURL, Secret: dnSecret,
				SummaryPath: "/admin/api/v1/hub-summary", PanelPath: "/admin/hub-panel.js", APIPrefix: "/admin/api/v1",
				Policies: []config.RoutePolicy{
					{Method: "GET", PathPrefix: "/reviews", Exact: true, Scope: hubcontract.ScopeViewer},
				},
			},
		},
	}

	px := proxy.NewClient(cfg.UpstreamTimeout, cfg.SummaryTimeout, cfg.MaxProxyBodyBytes)
	px.SetClock(func() time.Time { return now })
	srv := NewServer(ServerDeps{
		Config: cfg, Store: st, Proxy: px,
		IPHasher: security.NewIPHasher(strings.Repeat("i", 32)),
		LoginGuard: security.NewLoginGuard(5, time.Minute),
		StaticFS: adminhub.HubFS,
	})
	srv.SetClock(func() time.Time { return now })
	hubSrv := httptest.NewServer(srv.Handler())
	defer hubSrv.Close()

	doReq := func(method, path string, body any, cookie *http.Cookie, csrf string) (*http.Response, map[string]any) {
		var buf bytes.Buffer
		if body != nil {
			_ = json.NewEncoder(&buf).Encode(body)
		}
		req, _ := http.NewRequest(method, hubSrv.URL+path, &buf)
		if body != nil {
			req.Header.Set("Content-Type", "application/json")
		}
		if cookie != nil {
			req.AddCookie(cookie)
		}
		if csrf != "" {
			req.Header.Set("X-CSRF-Token", csrf)
		}
		resp, err := http.DefaultClient.Do(req)
		if err != nil {
			t.Fatalf("%s %s failed: %v", method, path, err)
		}
		defer func() { _ = resp.Body.Close() }()
		var data map[string]any
		_ = json.NewDecoder(resp.Body).Decode(&data)
		return resp, data
	}

	// 1. Login as superadmin (mustChangePassword=true initially).
	resp, data := doReq("POST", "/hub/api/v1/login", map[string]string{"username": "admin", "password": initPW}, nil, "")
	if resp.StatusCode != 200 {
		t.Fatalf("login status %d: %v", resp.StatusCode, data)
	}
	cookie := resp.Cookies()[0]
	csrf := data["csrfToken"].(string)

	// Blocked until password is changed.
	if r2, _ := doReq("GET", "/hub/api/v1/overview", nil, cookie, ""); r2.StatusCode != 403 {
		t.Fatalf("expected 403 PASSWORD_CHANGE_REQUIRED, got %d", r2.StatusCode)
	}

	// 2. Change password.
	rChg, dChg := doReq("POST", "/hub/api/v1/me/password", map[string]string{
		"currentPassword": initPW, "newPassword": "SuperNewPassword#2026",
	}, cookie, csrf)
	if rChg.StatusCode != 200 {
		t.Fatalf("password change failed %d: %v", rChg.StatusCode, dChg)
	}
	cookie = rChg.Cookies()[0]
	csrf = dChg["csrfToken"].(string)

	// 3. Overview aggregates healthy lost-found + unreachable dining without failing.
	rOv, dOv := doReq("GET", "/hub/api/v1/overview", nil, cookie, "")
	if rOv.StatusCode != 200 {
		t.Fatalf("overview failed %d", rOv.StatusCode)
	}
	mods := dOv["modules"].([]any)
	if len(mods) != 2 {
		t.Fatalf("expected 2 modules, got %d", len(mods))
	}
	lfSum := mods[0].(map[string]any)["summary"].(map[string]any)
	dnSum := mods[1].(map[string]any)["summary"].(map[string]any)
	if lfSum["healthy"] != true || dnSum["healthy"] != false {
		t.Fatalf("unexpected overview health: lf=%v dn=%v", lfSum, dnSum)
	}

	// 4. Create member with MODERATOR only on lost-found.
	rCr, dCr := doReq("POST", "/hub/api/v1/admins", map[string]any{
		"username": "alice", "displayName": "Alice", "globalRole": "MEMBER",
		"grants": map[string]string{"lost-found": "MODERATOR"},
	}, cookie, csrf)
	if rCr.StatusCode != 201 {
		t.Fatalf("create admin failed %d: %v", rCr.StatusCode, dCr)
	}
	aliceID := dCr["user"].(map[string]any)["id"].(string)
	alicePW := dCr["initialPassword"].(string)

	// 5. Alice logs in & changes password.
	rAL, dAL := doReq("POST", "/hub/api/v1/login", map[string]string{"username": "alice", "password": alicePW}, nil, "")
	aCookie := rAL.Cookies()[0]
	aCSRF := dAL["csrfToken"].(string)
	rAC, dAC := doReq("POST", "/hub/api/v1/me/password", map[string]string{
		"currentPassword": alicePW, "newPassword": "AliceNewPass#2026",
	}, aCookie, aCSRF)
	if rAC.StatusCode != 200 {
		t.Fatalf("alice password change failed %d", rAC.StatusCode)
	}
	aCookie = rAC.Cookies()[0]
	aCSRF = dAC["csrfToken"].(string)

	// Alice allowed on lost-found MODERATOR action -> downstream sees hub-signed actor "alice".
	rAct, dAct := doReq("POST", "/hub/api/v1/modules/lost-found/posts/abc/action", map[string]string{"action": "APPROVE"}, aCookie, aCSRF)
	if rAct.StatusCode != 200 || dAct["actor"] != "alice" || dAct["scope"] != "MODERATOR" {
		t.Fatalf("alice moderator action failed: %d %v", rAct.StatusCode, dAct)
	}
	// Alice denied on lost-found PUT /settings (requires MODULE_ADMIN).
	if rSet, _ := doReq("PUT", "/hub/api/v1/modules/lost-found/settings", map[string]any{}, aCookie, aCSRF); rSet.StatusCode != 403 {
		t.Fatalf("alice must get 403 on PUT /settings, got %d", rSet.StatusCode)
	}
	// Alice denied on ungranted dining module.
	if rDn, _ := doReq("GET", "/hub/api/v1/modules/dining/reviews", nil, aCookie, ""); rDn.StatusCode != 403 {
		t.Fatalf("alice must get 403 on dining, got %d", rDn.StatusCode)
	}
	// Alice denied on unmatched route (default deny).
	if rUn, _ := doReq("DELETE", "/hub/api/v1/modules/lost-found/posts/abc", nil, aCookie, aCSRF); rUn.StatusCode != 403 {
		t.Fatalf("unmatched route must return 403, got %d", rUn.StatusCode)
	}
	// Alice denied on SUPER_ADMIN endpoint.
	if rAdm, _ := doReq("GET", "/hub/api/v1/admins", nil, aCookie, ""); rAdm.StatusCode != 403 {
		t.Fatalf("alice must get 403 on /admins, got %d", rAdm.StatusCode)
	}

	// 6. Disabling alice immediately revokes her session.
	if rDis, _ := doReq("PATCH", "/hub/api/v1/admins/"+aliceID, map[string]string{"status": "DISABLED"}, cookie, csrf); rDis.StatusCode != 200 {
		t.Fatalf("disable alice failed: %d", rDis.StatusCode)
	}
	if rAfter, _ := doReq("GET", "/hub/api/v1/session", nil, aCookie, ""); rAfter.StatusCode != 401 {
		t.Fatalf("disabled alice session must return 401, got %d", rAfter.StatusCode)
	}
}

func TestHubTOTPSetupQRCodeAndEnable(t *testing.T) {
	ctx := context.Background()
	now := time.Unix(1798280000, 0)

	st, err := store.Open(ctx, filepath.Join(t.TempDir(), "hub.db"))
	if err != nil {
		t.Fatal(err)
	}
	defer func() { _ = st.Close() }()

	_, initPW, created, err := st.EnsureSuperAdmin(ctx, "admin", "超管", now.Unix())
	if err != nil || !created {
		t.Fatalf("bootstrap failed: %v", err)
	}

	cfg := config.Config{
		AdminCookieSecure: false,
		SessionIdleTTL:    time.Hour,
		SessionMaxTTL:     4 * time.Hour,
		MaxProxyBodyBytes: 1024 * 1024,
		UpstreamTimeout:   5 * time.Second,
		SummaryTimeout:    time.Second,
		TOTPMasterSecret:  strings.Repeat("T", 32),
	}

	px := proxy.NewClient(cfg.UpstreamTimeout, cfg.SummaryTimeout, cfg.MaxProxyBodyBytes)
	px.SetClock(func() time.Time { return now })
	srv := NewServer(ServerDeps{
		Config:     cfg,
		Store:      st,
		Proxy:      px,
		IPHasher:   security.NewIPHasher(strings.Repeat("i", 32)),
		LoginGuard: security.NewLoginGuard(5, time.Minute),
		StaticFS:   adminhub.HubFS,
	})
	srv.SetClock(func() time.Time { return now })
	hubSrv := httptest.NewServer(srv.Handler())
	defer hubSrv.Close()

	doReq := func(method, path string, body any, cookie *http.Cookie, csrf string) (*http.Response, map[string]any) {
		var buf bytes.Buffer
		if body != nil {
			_ = json.NewEncoder(&buf).Encode(body)
		}
		req, _ := http.NewRequest(method, hubSrv.URL+path, &buf)
		if body != nil {
			req.Header.Set("Content-Type", "application/json")
		}
		if cookie != nil {
			req.AddCookie(cookie)
		}
		if csrf != "" {
			req.Header.Set("X-CSRF-Token", csrf)
		}
		resp, err := http.DefaultClient.Do(req)
		if err != nil {
			t.Fatalf("%s %s failed: %v", method, path, err)
		}
		defer func() { _ = resp.Body.Close() }()
		var data map[string]any
		_ = json.NewDecoder(resp.Body).Decode(&data)
		return resp, data
	}

	rLogin, dLogin := doReq("POST", "/hub/api/v1/login", map[string]string{"username": "admin", "password": initPW}, nil, "")
	if rLogin.StatusCode != http.StatusOK {
		t.Fatalf("login failed %d: %v", rLogin.StatusCode, dLogin)
	}
	cookie := rLogin.Cookies()[0]
	csrf := dLogin["csrfToken"].(string)

	rChg, dChg := doReq("POST", "/hub/api/v1/me/password", map[string]string{
		"currentPassword": initPW, "newPassword": "SuperNewPassword#2026",
	}, cookie, csrf)
	if rChg.StatusCode != http.StatusOK {
		t.Fatalf("password change failed %d: %v", rChg.StatusCode, dChg)
	}
	cookie = rChg.Cookies()[0]
	csrf = dChg["csrfToken"].(string)

	rSetup, dSetup := doReq("POST", "/hub/api/v1/me/totp/setup", nil, cookie, csrf)
	if rSetup.StatusCode != http.StatusOK {
		t.Fatalf("totp setup failed %d: %v", rSetup.StatusCode, dSetup)
	}
	if cc := rSetup.Header.Get("Cache-Control"); cc != "no-store" {
		t.Fatalf("expected Cache-Control no-store, got %q", cc)
	}
	secret, _ := dSetup["secret"].(string)
	uri, _ := dSetup["otpauthUri"].(string)
	qrDataURL, _ := dSetup["qrPngDataUrl"].(string)
	if secret == "" {
		t.Fatalf("expected non-empty secret")
	}
	if !strings.Contains(uri, "issuer=UPC%20Pocket%20Admin") || strings.Contains(uri, "+") {
		t.Fatalf("unexpected otpauthUri: %q", uri)
	}
	const prefix = "data:image/png;base64,"
	if !strings.HasPrefix(qrDataURL, prefix) {
		t.Fatalf("expected qrPngDataUrl starting with %q", prefix)
	}
	pngBytes, err := base64.StdEncoding.DecodeString(strings.TrimPrefix(qrDataURL, prefix))
	if err != nil {
		t.Fatalf("decode qr base64: %v", err)
	}
	imgCfg, err := png.DecodeConfig(bytes.NewReader(pngBytes))
	if err != nil {
		t.Fatalf("decode qr png: %v", err)
	}
	if imgCfg.Width != 240 || imgCfg.Height != 240 {
		t.Fatalf("expected 240x240 qr png, got %dx%d", imgCfg.Width, imgCfg.Height)
	}

	rawSecret, err := base32.StdEncoding.WithPadding(base32.NoPadding).DecodeString(secret)
	if err != nil {
		t.Fatalf("decode base32 secret: %v", err)
	}
	code := security.ComputeTOTP(rawSecret, now.Unix()/security.TOTPPeriodSec)
	rEnable, dEnable := doReq("POST", "/hub/api/v1/me/totp/enable", map[string]string{"code": code}, cookie, csrf)
	if rEnable.StatusCode != http.StatusOK {
		t.Fatalf("totp enable failed %d: %v", rEnable.StatusCode, dEnable)
	}
	if dEnable["totpEnabled"] != true {
		t.Fatalf("expected totpEnabled true, got %v", dEnable["totpEnabled"])
	}
	codes, ok := dEnable["recoveryCodes"].([]any)
	if !ok || len(codes) != 8 {
		t.Fatalf("expected 8 recoveryCodes, got %v", dEnable["recoveryCodes"])
	}
}
