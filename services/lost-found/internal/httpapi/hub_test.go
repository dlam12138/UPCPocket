package httpapi

import (
	"bytes"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"

	"github.com/dlam12138/UPCPocket/services/common/hubauth"
	"github.com/dlam12138/UPCPocket/services/common/hubcontract"
)

func TestLostFoundHubAuthSummaryPanelAndScopes(t *testing.T) {
	env := newTestEnv(t)
	secret := strings.Repeat("h", 40)
	env.srv.cfg.AdminHubSecret = secret
	env.srv.hubVerifier = hubauth.NewVerifier(secret, 20<<20)
	env.srv.hubVerifier.SetClock(func() time.Time { return env.now })

	signedReq := func(method, target string, body []byte, remoteAddr, scope string) *http.Response {
		req := httptest.NewRequest(method, target, bytes.NewReader(body))
		req.RemoteAddr = remoteAddr
		if len(body) > 0 {
			req.Header.Set("Content-Type", "application/json")
		}
		claims := hubauth.Claims{Actor: "alice", Role: hubcontract.RoleMember, Scope: scope}
		if err := hubauth.SignRequest(req, body, secret, claims, env.now); err != nil {
			t.Fatalf("SignRequest: %v", err)
		}
		rec := httptest.NewRecorder()
		env.srv.Handler().ServeHTTP(rec, req)
		return rec.Result()
	}

	// Valid hub-summary for VIEWER
	resp := signedReq(http.MethodGet, "http://127.0.0.1:8080/admin/api/v1/hub-summary", nil, "127.0.0.1:44444", hubcontract.ScopeViewer)
	if resp.StatusCode != http.StatusOK {
		t.Fatalf("hub-summary status=%d", resp.StatusCode)
	}
	var sum hubcontract.Summary
	if err := json.NewDecoder(resp.Body).Decode(&sum); err != nil {
		t.Fatalf("decode summary: %v", err)
	}
	if sum.ModuleID != "lost-found" || !sum.Healthy {
		t.Fatalf("unexpected summary: %+v", sum)
	}

	// Valid hub-panel.js for VIEWER
	pResp := signedReq(http.MethodGet, "http://127.0.0.1:8080/admin/hub-panel.js", nil, "127.0.0.1:44445", hubcontract.ScopeViewer)
	if pResp.StatusCode != http.StatusOK || !strings.Contains(pResp.Header.Get("Content-Type"), "javascript") {
		t.Fatalf("hub-panel.js unexpected response: status=%d ct=%q", pResp.StatusCode, pResp.Header.Get("Content-Type"))
	}

	// Non-loopback rejected with 403
	badAddr := signedReq(http.MethodGet, "http://127.0.0.1:8080/admin/api/v1/hub-summary", nil, "10.0.0.2:44446", hubcontract.ScopeViewer)
	if badAddr.StatusCode != http.StatusForbidden {
		t.Fatalf("expected 403 for non-loopback, got %d", badAddr.StatusCode)
	}

	// Forged signature rejected with 401
	forged := httptest.NewRequest(http.MethodGet, "http://127.0.0.1:8080/admin/api/v1/hub-summary", nil)
	forged.RemoteAddr = "127.0.0.1:44447"
	_ = hubauth.SignRequest(forged, nil, strings.Repeat("x", 40), hubauth.Claims{Actor: "alice", Role: hubcontract.RoleMember, Scope: hubcontract.ScopeViewer}, env.now)
	fRec := httptest.NewRecorder()
	env.srv.Handler().ServeHTTP(fRec, forged)
	if fRec.Code != http.StatusUnauthorized {
		t.Fatalf("expected 401 for forged signature, got %d", fRec.Code)
	}

	// MODERATOR blocked from PUT /settings (requires MODULE_ADMIN)
	settingsBody := []byte(`{"serviceMode":"READ_ONLY","powDifficulty":16,"reportFoldThreshold":3,"maxPostsPerHour":60,"diskQuotaBytes":104857600,"imageModDailyCap":100,"imageModMonthlyCap":1000}`)
	modDenied := signedReq(http.MethodPut, "http://127.0.0.1:8080/admin/api/v1/settings", settingsBody, "127.0.0.1:44448", hubcontract.ScopeModerator)
	if modDenied.StatusCode != http.StatusForbidden {
		t.Fatalf("expected 403 for MODERATOR on PUT /settings, got %d", modDenied.StatusCode)
	}

	// MODULE_ADMIN allowed on PUT /settings and writes HUB_UPDATE_SETTINGS audit entry
	adminOk := signedReq(http.MethodPut, "http://127.0.0.1:8080/admin/api/v1/settings", settingsBody, "127.0.0.1:44449", hubcontract.ScopeModuleAdmin)
	if adminOk.StatusCode != http.StatusOK {
		t.Fatalf("expected 200 for MODULE_ADMIN on PUT /settings, got %d", adminOk.StatusCode)
	}
	logs, err := env.store.ListAuditLogs(t.Context(), 10)
	if err != nil {
		t.Fatal(err)
	}
	found := false
	for _, l := range logs {
		if l.Action == "HUB_UPDATE_SETTINGS" && l.Result == "hub:alice" {
			found = true
			break
		}
	}
	if !found {
		t.Fatalf("expected HUB_UPDATE_SETTINGS audit log with hub:alice, got %+v", logs)
	}

	// Local login disabled rejects /admin/api/v1/login and cookie-less direct access
	env.srv.cfg.DisableLocalAdminLogin = true
	loginReq := httptest.NewRequest(http.MethodPost, "http://127.0.0.1:8080/admin/api/v1/login", strings.NewReader(`{"username":"admin","password":"x"}`))
	loginRec := httptest.NewRecorder()
	env.srv.Handler().ServeHTTP(loginRec, loginReq)
	if loginRec.Code != http.StatusForbidden {
		t.Fatalf("expected 403 when local login disabled, got %d", loginRec.Code)
	}
}
