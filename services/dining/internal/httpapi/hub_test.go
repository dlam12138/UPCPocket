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

func TestDiningHubAuthSummaryPanelAndScopes(t *testing.T) {
	env := newTestEnv(t)
	secret := strings.Repeat("d", 40)
	env.srv.cfg.AdminHubSecret = secret
	env.srv.hubVerifier = hubauth.NewVerifier(secret, 20<<20)
	env.srv.hubVerifier.SetClock(func() time.Time { return env.now })

	signedReq := func(method, target string, body []byte, remoteAddr, scope string) *http.Response {
		req := httptest.NewRequest(method, target, bytes.NewReader(body))
		req.RemoteAddr = remoteAddr
		if len(body) > 0 {
			req.Header.Set("Content-Type", "application/json")
		}
		claims := hubauth.Claims{Actor: "bob", Role: hubcontract.RoleMember, Scope: scope}
		if err := hubauth.SignRequest(req, body, secret, claims, env.now); err != nil {
			t.Fatalf("SignRequest: %v", err)
		}
		rec := httptest.NewRecorder()
		env.handler.ServeHTTP(rec, req)
		return rec.Result()
	}

	// hub-summary
	resp := signedReq(http.MethodGet, "http://127.0.0.1:8081/admin/api/v1/hub-summary", nil, "127.0.0.1:55501", hubcontract.ScopeViewer)
	if resp.StatusCode != http.StatusOK {
		t.Fatalf("hub-summary status=%d", resp.StatusCode)
	}
	var sum hubcontract.Summary
	if err := json.NewDecoder(resp.Body).Decode(&sum); err != nil {
		t.Fatalf("decode summary: %v", err)
	}
	if sum.ModuleID != "dining" || !sum.Healthy {
		t.Fatalf("unexpected summary: %+v", sum)
	}

	// hub-panel.js requires VIEWER and returns JS
	pResp := signedReq(http.MethodGet, "http://127.0.0.1:8081/admin/hub-panel.js", nil, "127.0.0.1:55502", hubcontract.ScopeViewer)
	if pResp.StatusCode != http.StatusOK || !strings.Contains(pResp.Header.Get("Content-Type"), "javascript") {
		t.Fatalf("hub-panel.js unexpected: status=%d ct=%q", pResp.StatusCode, pResp.Header.Get("Content-Type"))
	}

	// VIEWER cannot add blocked words (requires MODERATOR)
	wBody := []byte(`{"word":"spamword","severity":"BLOCK","note":"t"}`)
	if r := signedReq(http.MethodPost, "http://127.0.0.1:8081/admin/api/v1/blocked-words", wBody, "127.0.0.1:55503", hubcontract.ScopeViewer); r.StatusCode != http.StatusForbidden {
		t.Fatalf("VIEWER must get 403 on POST /blocked-words, got %d", r.StatusCode)
	}
	// MODERATOR can add blocked words and actor is recorded
	if r := signedReq(http.MethodPost, "http://127.0.0.1:8081/admin/api/v1/blocked-words", wBody, "127.0.0.1:55504", hubcontract.ScopeModerator); r.StatusCode != http.StatusCreated {
		t.Fatalf("MODERATOR expected 201 on POST /blocked-words, got %d", r.StatusCode)
	}
	// MODERATOR cannot PUT /settings (requires MODULE_ADMIN)
	stBody := []byte(`{"serviceMode":"READ_ONLY","powDifficulty":16,"smtpDailyCap":100,"reportFoldThreshold":3,"imageModDailyCap":100,"imageModMonthlyCap":1000}`)
	if r := signedReq(http.MethodPut, "http://127.0.0.1:8081/admin/api/v1/settings", stBody, "127.0.0.1:55505", hubcontract.ScopeModerator); r.StatusCode != http.StatusForbidden {
		t.Fatalf("MODERATOR must get 403 on PUT /settings, got %d", r.StatusCode)
	}
	// MODULE_ADMIN allowed on PUT /settings
	if r := signedReq(http.MethodPut, "http://127.0.0.1:8081/admin/api/v1/settings", stBody, "127.0.0.1:55506", hubcontract.ScopeModuleAdmin); r.StatusCode != http.StatusOK {
		t.Fatalf("MODULE_ADMIN expected 200 on PUT /settings, got %d", r.StatusCode)
	}

	// Verify audit logs contain hub:bob actor marker
	logs, err := env.st.ListAuditLogs(t.Context(), 10)
	if err != nil {
		t.Fatal(err)
	}
	foundWord := false
	foundSettings := false
	for _, l := range logs {
		if l.Action == "ADD_WORD" && strings.Contains(l.Result, "hub:bob") {
			foundWord = true
		}
		if l.Action == "UPDATE_SETTINGS" && strings.Contains(l.Result, "hub:bob") {
			foundSettings = true
		}
	}
	if !foundWord || !foundSettings {
		t.Fatalf("expected hub:bob in audit logs, got %+v", logs)
	}

	// Non-loopback rejected with 403
	if r := signedReq(http.MethodGet, "http://127.0.0.1:8081/admin/api/v1/hub-summary", nil, "192.168.1.9:55507", hubcontract.ScopeViewer); r.StatusCode != http.StatusForbidden {
		t.Fatalf("non-loopback expected 403, got %d", r.StatusCode)
	}

	// Disabling local admin login rejects direct password login
	env.srv.cfg.DisableLocalAdminLogin = true
	loginReq := httptest.NewRequest(http.MethodPost, "http://127.0.0.1:8081/admin/api/v1/login", strings.NewReader(`{"username":"admin","password":"x"}`))
	loginRec := httptest.NewRecorder()
	env.handler.ServeHTTP(loginRec, loginReq)
	if loginRec.Code != http.StatusForbidden {
		t.Fatalf("expected 403 when local login disabled, got %d", loginRec.Code)
	}
}
