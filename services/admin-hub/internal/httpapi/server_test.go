package httpapi

import (
	"bytes"
	"context"
	"database/sql"
	"encoding/base32"
	"encoding/base64"
	"encoding/json"
	"image/png"
	"io"
	"net/http"
	"net/http/httptest"
	"path/filepath"
	"strings"
	"testing"
	"time"

	_ "modernc.org/sqlite"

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

func TestHubLogoutRevocationAndErrorHandling(t *testing.T) {
	ctx := context.Background()
	now := time.Unix(1798280000, 0)
	dbPath := filepath.Join(t.TempDir(), "hub.db")

	st, err := store.Open(ctx, dbPath)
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

	// 1. Login and change initial password.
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
	if rSess, _ := doReq("GET", "/hub/api/v1/session", nil, cookie, ""); rSess.StatusCode != http.StatusOK {
		t.Fatalf("expected active session 200, got %d", rSess.StatusCode)
	}

	// 2. Missing CSRF rejects logout and preserves active session.
	if rNoCSRF, dNoCSRF := doReq("POST", "/hub/api/v1/logout", nil, cookie, ""); rNoCSRF.StatusCode != http.StatusForbidden {
		t.Fatalf("expected 403 CSRF_FAILED, got %d %v", rNoCSRF.StatusCode, dNoCSRF)
	}
	if rSess, _ := doReq("GET", "/hub/api/v1/session", nil, cookie, ""); rSess.StatusCode != http.StatusOK {
		t.Fatalf("session must stay active after CSRF failure, got %d", rSess.StatusCode)
	}

	// 3. Inject trigger to fail RevokeSessionByHash update on admin_sessions.
	dsn := "file:" + filepath.ToSlash(dbPath) + "?_pragma=busy_timeout(5000)"
	auxDB, err := sql.Open("sqlite", dsn)
	if err != nil {
		t.Fatalf("open aux sqlite: %v", err)
	}
	defer func() { _ = auxDB.Close() }()
	if _, err := auxDB.ExecContext(ctx, `
		CREATE TRIGGER test_fail_revoke BEFORE UPDATE ON admin_sessions
		WHEN NEW.revoked_at IS NOT NULL
		BEGIN
			SELECT RAISE(ABORT, 'simulated_revoke_error');
		END;
	`); err != nil {
		t.Fatalf("create trigger: %v", err)
	}

	rFailLogout, dFailLogout := doReq("POST", "/hub/api/v1/logout", nil, cookie, csrf)
	if rFailLogout.StatusCode != http.StatusInternalServerError {
		t.Fatalf("expected 500 on revoke error, got %d %v", rFailLogout.StatusCode, dFailLogout)
	}
	for _, sc := range rFailLogout.Cookies() {
		if sc.Name == SessionCookieName && sc.MaxAge < 0 {
			t.Fatalf("session cookie must not be cleared on failed revoke")
		}
	}
	if rSess, _ := doReq("GET", "/hub/api/v1/session", nil, cookie, ""); rSess.StatusCode != http.StatusOK {
		t.Fatalf("session must remain valid when revoke fails, got %d", rSess.StatusCode)
	}
	rAuditFail, dAuditFail := doReq("GET", "/hub/api/v1/audit-logs?limit=20", nil, cookie, "")
	if rAuditFail.StatusCode != http.StatusOK {
		t.Fatalf("audit logs failed %d: %v", rAuditFail.StatusCode, dAuditFail)
	}
	sawRevokeFailed := false
	for _, rawItem := range dAuditFail["items"].([]any) {
		item := rawItem.(map[string]any)
		if item["action"] == "HUB_LOGOUT" {
			if item["detail"] == "OK" {
				t.Fatalf("HUB_LOGOUT must not record OK when revoke failed: %v", item)
			}
			if item["detail"] == "REVOKE_FAILED" {
				sawRevokeFailed = true
			}
		}
	}
	if !sawRevokeFailed {
		t.Fatalf("expected HUB_LOGOUT REVOKE_FAILED audit record, got %v", dAuditFail["items"])
	}

	// 4. Drop trigger and confirm successful logout revokes session, clears cookie, and audits OK.
	if _, err := auxDB.ExecContext(ctx, `DROP TRIGGER test_fail_revoke;`); err != nil {
		t.Fatalf("drop trigger: %v", err)
	}
	rOK, dOK := doReq("POST", "/hub/api/v1/logout", nil, cookie, csrf)
	if rOK.StatusCode != http.StatusOK || dOK["ok"] != true || dOK["revoked"] != true {
		t.Fatalf("expected 200 ok/revoked true, got %d %v", rOK.StatusCode, dOK)
	}
	cleared := false
	for _, sc := range rOK.Cookies() {
		if sc.Name == SessionCookieName && sc.MaxAge < 0 {
			cleared = true
		}
	}
	if !cleared {
		t.Fatal("expected session cookie to be cleared on successful logout")
	}
	if rAfter, _ := doReq("GET", "/hub/api/v1/session", nil, cookie, ""); rAfter.StatusCode != http.StatusUnauthorized {
		t.Fatalf("revoked session must return 401, got %d", rAfter.StatusCode)
	}
	logs, err := st.ListAuditLogs(ctx, "", "admin", 20)
	if err != nil {
		t.Fatalf("list audit logs: %v", err)
	}
	sawOK := false
	for _, l := range logs {
		if l.Action == "HUB_LOGOUT" && l.Detail == "OK" {
			sawOK = true
		}
	}
	if !sawOK {
		t.Fatalf("expected HUB_LOGOUT OK audit log after revoke succeeded")
	}

	// 5. Missing cookie and already-revoked cookie return alreadyExpired:true.
	rMissing, dMissing := doReq("POST", "/hub/api/v1/logout", nil, nil, "")
	if rMissing.StatusCode != http.StatusOK || dMissing["ok"] != true || dMissing["revoked"] != false || dMissing["alreadyExpired"] != true {
		t.Fatalf("missing cookie logout unexpected: %d %v", rMissing.StatusCode, dMissing)
	}
	rExpired, dExpired := doReq("POST", "/hub/api/v1/logout", nil, cookie, csrf)
	if rExpired.StatusCode != http.StatusOK || dExpired["ok"] != true || dExpired["revoked"] != false || dExpired["alreadyExpired"] != true {
		t.Fatalf("revoked cookie logout unexpected: %d %v", rExpired.StatusCode, dExpired)
	}

	// 6. Frontend hygiene markers present in embedded app.js.
	jsResp, err := http.Get(hubSrv.URL + "/app.js")
	if err != nil {
		t.Fatalf("fetch app.js: %v", err)
	}
	defer func() { _ = jsResp.Body.Close() }()
	jsBytes, _ := io.ReadAll(jsResp.Body)
	jsText := string(jsBytes)
	for _, marker := range []string{"resetSensitiveUi", "totpModalGen", "剪贴板", "退出未确认"} {
		if !strings.Contains(jsText, marker) {
			t.Fatalf("app.js missing expected security hygiene marker %q", marker)
		}
	}

	// 7. Closed DB during VerifySession returns 500 INTERNAL_ERROR (not swallowed as alreadyExpired).
	errDBPath := filepath.Join(t.TempDir(), "hub-err.db")
	errSt, err := store.Open(ctx, errDBPath)
	if err != nil {
		t.Fatal(err)
	}
	_, errInitPW, _, err := errSt.EnsureSuperAdmin(ctx, "admin", "超管", now.Unix())
	if err != nil {
		t.Fatal(err)
	}
	errPx := proxy.NewClient(cfg.UpstreamTimeout, cfg.SummaryTimeout, cfg.MaxProxyBodyBytes)
	errSrv := NewServer(ServerDeps{
		Config:     cfg,
		Store:      errSt,
		Proxy:      errPx,
		IPHasher:   security.NewIPHasher(strings.Repeat("j", 32)),
		LoginGuard: security.NewLoginGuard(5, time.Minute),
		StaticFS:   adminhub.HubFS,
	})
	errSrv.SetClock(func() time.Time { return now })
	errHTTP := httptest.NewServer(errSrv.Handler())
	defer errHTTP.Close()

	lReq, _ := http.NewRequest("POST", errHTTP.URL+"/hub/api/v1/login", strings.NewReader(`{"username":"admin","password":"`+errInitPW+`"}`))
	lReq.Header.Set("Content-Type", "application/json")
	lResp, err := http.DefaultClient.Do(lReq)
	if err != nil {
		t.Fatal(err)
	}
	errCookie := lResp.Cookies()[0]
	var lBody map[string]any
	_ = json.NewDecoder(lResp.Body).Decode(&lBody)
	_ = lResp.Body.Close()
	errCSRF := lBody["csrfToken"].(string)

	_ = errSt.Close()

	outReq, _ := http.NewRequest("POST", errHTTP.URL+"/hub/api/v1/logout", nil)
	outReq.AddCookie(errCookie)
	outReq.Header.Set("X-CSRF-Token", errCSRF)
	outResp, err := http.DefaultClient.Do(outReq)
	if err != nil {
		t.Fatal(err)
	}
	defer func() { _ = outResp.Body.Close() }()
	if outResp.StatusCode != http.StatusInternalServerError {
		t.Fatalf("expected 500 when VerifySession fails on closed DB, got %d", outResp.StatusCode)
	}
}
