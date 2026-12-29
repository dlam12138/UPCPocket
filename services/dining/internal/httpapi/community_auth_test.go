package httpapi

import (
	"bytes"
	"context"
	"encoding/json"
	"math"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync"
	"sync/atomic"
	"testing"
	"time"

	"github.com/dlam12138/UPCPocket/services/common/hubauth"
	"github.com/dlam12138/UPCPocket/services/common/hubcontract"
	"github.com/dlam12138/UPCPocket/services/dining/internal/domain"
	"github.com/dlam12138/UPCPocket/services/dining/internal/security"
	"github.com/dlam12138/UPCPocket/services/dining/internal/store"
)

func registerUserDirect(t *testing.T, env *testEnv, email, nickname, password string) (token string, user store.UserPublic) {
	t.Helper()
	normEmail, dom, err := domain.NormalizeAndValidateEmail(email, env.srv.cfg.AllowedEmailDomains)
	if err != nil {
		t.Fatalf("normalize email: %v", err)
	}
	emailHash := env.srv.emailHasher.HashEmail(normEmail)
	now := env.now.Unix()
	code := "123456"
	codeHash := env.srv.otpHasher.HashOTP(emailHash, string(domain.OTPPurposeRegister), code)
	if err := env.st.UpsertOTP(context.Background(), emailHash, domain.OTPPurposeRegister, codeHash, now, now+600); err != nil {
		t.Fatalf("upsert otp: %v", err)
	}
	body, _ := json.Marshal(map[string]any{
		"email": email, "code": code, "nickname": nickname, "password": password, "deviceLabel": "test",
	})
	req := httptest.NewRequest(http.MethodPost, "/api/v1/auth/register", bytes.NewReader(body))
	req.RemoteAddr = "127.0.0.1:41001"
	req.Header.Set("Content-Type", "application/json")
	rec := httptest.NewRecorder()
	env.handler.ServeHTTP(rec, req)
	if rec.Code != http.StatusCreated {
		t.Fatalf("register %s status=%d body=%s", email, rec.Code, rec.Body.String())
	}
	var out struct {
		Token string           `json:"token"`
		User  store.UserPublic `json:"user"`
	}
	if err := json.Unmarshal(rec.Body.Bytes(), &out); err != nil {
		t.Fatalf("decode register: %v", err)
	}
	_ = dom
	return out.Token, out.User
}

func TestCommunityAuthIntrospectAndAccountKindBackfill(t *testing.T) {
	env := newTestEnv(t)

	// Unconfigured secret returns 404 on introspect.
	unconf := httptest.NewRequest(http.MethodPost, "/internal/auth/v1/introspect", strings.NewReader(`{"token":"x"}`))
	unconf.RemoteAddr = "127.0.0.1:41000"
	unconfRec := httptest.NewRecorder()
	env.handler.ServeHTTP(unconfRec, unconf)
	if unconfRec.Code != http.StatusNotFound {
		t.Fatalf("expected 404 when COMMUNITY_AUTH_SECRET unset, got %d", unconfRec.Code)
	}

	secret := strings.Repeat("c", 40)
	env.srv.cfg.CommunityAuthSecret = secret
	env.srv.communityAuthVerifier = hubauth.NewVerifier(secret, 64<<10)
	env.srv.communityAuthVerifier.SetClock(func() time.Time { return env.now })

	stuTok, stuUser := registerUserDirect(t, env, "stu1@s.upc.edu.cn", "石大学生", "PassWord#123")
	if stuUser.AccountKind != domain.AccountKindStudent {
		t.Fatalf("expected STUDENT, got %s", stuUser.AccountKind)
	}
	_, staffUser := registerUserDirect(t, env, "staff1@upc.edu.cn", "石大教工", "PassWord#123")
	if staffUser.AccountKind != domain.AccountKindStaff {
		t.Fatalf("expected STAFF, got %s", staffUser.AccountKind)
	}

	// Legacy UNKNOWN user backfills on login.
	legacyNorm, _, _ := domain.NormalizeAndValidateEmail("legacy@s.upc.edu.cn", env.srv.cfg.AllowedEmailDomains)
	legacyHash := env.srv.emailHasher.HashEmail(legacyNorm)
	pwHash, _ := security.HashUserPassword("Legacy#12345")
	if _, err := env.st.CreateUser(context.Background(), "legacy-u1", legacyHash, pwHash, "老用户", domain.AccountKindUnknown, env.now.Unix()); err != nil {
		t.Fatalf("create legacy user: %v", err)
	}
	loginBody := []byte(`{"email":"legacy@s.upc.edu.cn","password":"Legacy#12345","deviceLabel":"test"}`)
	loginReq := httptest.NewRequest(http.MethodPost, "/api/v1/auth/login", bytes.NewReader(loginBody))
	loginReq.RemoteAddr = "127.0.0.1:41002"
	loginReq.Header.Set("Content-Type", "application/json")
	loginRec := httptest.NewRecorder()
	env.handler.ServeHTTP(loginRec, loginReq)
	if loginRec.Code != http.StatusOK {
		t.Fatalf("legacy login status=%d body=%s", loginRec.Code, loginRec.Body.String())
	}
	var loginOut struct {
		Token string           `json:"token"`
		User  store.UserPublic `json:"user"`
	}
	_ = json.Unmarshal(loginRec.Body.Bytes(), &loginOut)
	if loginOut.User.AccountKind != domain.AccountKindStudent {
		t.Fatalf("expected backfilled STUDENT, got %s", loginOut.User.AccountKind)
	}

	signIntrospect := func(tok, remoteAddr, overrideSecret string) (*httptest.ResponseRecorder, *http.Request) {
		body, _ := json.Marshal(map[string]string{"token": tok})
		req := httptest.NewRequest(http.MethodPost, "http://127.0.0.1:8081/internal/auth/v1/introspect", bytes.NewReader(body))
		req.RemoteAddr = remoteAddr
		req.Header.Set("Content-Type", "application/json")
		claims := hubauth.Claims{Actor: "course-eval", Role: hubcontract.RoleSuperAdmin, Scope: hubcontract.ScopeModuleAdmin}
		if err := hubauth.SignRequest(req, body, overrideSecret, claims, env.now); err != nil {
			t.Fatalf("sign: %v", err)
		}
		rec := httptest.NewRecorder()
		env.handler.ServeHTTP(rec, req)
		return rec, req
	}

	// Valid introspect returns minimal active user (no email/password hash).
	rec, signedReq := signIntrospect(stuTok, "127.0.0.1:41010", secret)
	if rec.Code != http.StatusOK {
		t.Fatalf("introspect status=%d body=%s", rec.Code, rec.Body.String())
	}
	rawResp := rec.Body.String()
	if strings.Contains(rawResp, "emailHash") || strings.Contains(rawResp, "passwordHash") || strings.Contains(rawResp, "stu1@s.upc.edu.cn") {
		t.Fatalf("introspect leaked sensitive field: %s", rawResp)
	}
	var intro struct {
		Active bool             `json:"active"`
		User   store.UserPublic `json:"user"`
	}
	_ = json.Unmarshal(rec.Body.Bytes(), &intro)
	if !intro.Active || intro.User.ID != stuUser.ID || intro.User.AccountKind != domain.AccountKindStudent {
		t.Fatalf("unexpected introspect payload: %+v", intro)
	}

	// Nonce replay must be rejected with 401.
	replayBody, _ := json.Marshal(map[string]string{"token": stuTok})
	replayReq := httptest.NewRequest(http.MethodPost, "http://127.0.0.1:8081/internal/auth/v1/introspect", bytes.NewReader(replayBody))
	replayReq.RemoteAddr = "127.0.0.1:41010"
	replayReq.Header = signedReq.Header.Clone()
	replayRec := httptest.NewRecorder()
	env.handler.ServeHTTP(replayRec, replayReq)
	if replayRec.Code != http.StatusUnauthorized {
		t.Fatalf("replay expected 401, got %d", replayRec.Code)
	}

	// Bad HMAC rejected with 401.
	if badRec, _ := signIntrospect(stuTok, "127.0.0.1:41011", strings.Repeat("z", 40)); badRec.Code != http.StatusUnauthorized {
		t.Fatalf("bad HMAC expected 401, got %d", badRec.Code)
	}

	// Non-loopback RemoteAddr rejected with 403.
	if nlRec, _ := signIntrospect(stuTok, "10.0.0.8:41012", secret); nlRec.Code != http.StatusForbidden {
		t.Fatalf("non-loopback expected 403, got %d", nlRec.Code)
	}

	// Invalid token returns active:false.
	if invRec, _ := signIntrospect("no-such-token", "127.0.0.1:41013", secret); invRec.Code != http.StatusOK || !strings.Contains(invRec.Body.String(), `"active":false`) {
		t.Fatalf("invalid token unexpected: code=%d body=%s", invRec.Code, invRec.Body.String())
	}
}

func TestDeleteMeFailClosedAndCascadesDiningData(t *testing.T) {
	env := newTestEnv(t)
	secret := strings.Repeat("s", 40)
	env.srv.cfg.CommunityAuthSecret = secret
	env.srv.communityAuthVerifier = hubauth.NewVerifier(secret, 64<<10)

	var confirm atomic.Bool
	var purgeStatus atomic.Int32
	var purgeCalls atomic.Int32
	var purgeVerifier = hubauth.NewVerifier(secret, 64<<10)
	purgeVerifier.SetClock(func() time.Time { return env.now })
	downstream := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if _, err := purgeVerifier.VerifyRequest(r); err != nil {
			w.WriteHeader(http.StatusUnauthorized)
			return
		}
		purgeCalls.Add(1)
		w.WriteHeader(int(purgeStatus.Load()))
		id := "unrelated"
		if confirm.Load() {
			id = strings.TrimSuffix(strings.TrimPrefix(r.URL.Path, "/internal/users/"), "/purge")
		}
		_ = json.NewEncoder(w).Encode(map[string]any{"purged": true, "userId": id})
	}))
	defer downstream.Close()
	env.srv.cfg.CommunityPurgeURLs = []string{downstream.URL + "/internal/users/{id}/purge"}

	tok, user := registerUserDirect(t, env, "delme@s.upc.edu.cn", "待注销同学", "Secret#2026")
	tokOther, otherUser := registerUserDirect(t, env, "other@s.upc.edu.cn", "其他同学", "Secret#2026")
	_ = tokOther

	// Create reviews from both users, like + favorite from user to be deleted.
	if _, _, err := env.st.CreateReview(context.Background(), store.CreateReviewParams{
		ID: "r-del", StallID: "zhushan-2-1", UserID: user.ID,
		TasteScore: 2, ValueScore: 2, SpeedScore: 2, Content: "待删评价内容测试。",
		Status: domain.ReviewStatusPublished, Now: env.now.Unix(),
	}); err != nil {
		t.Fatalf("create r-del: %v", err)
	}
	if _, _, err := env.st.CreateReview(context.Background(), store.CreateReviewParams{
		ID: "r-other", StallID: "zhushan-2-1", UserID: otherUser.ID,
		TasteScore: 5, ValueScore: 5, SpeedScore: 5, Content: "保留的其他同学评价。",
		Status: domain.ReviewStatusPublished, Now: env.now.Unix(),
	}); err != nil {
		t.Fatalf("create r-other: %v", err)
	}
	_, _, _ = env.st.SetReviewLike(context.Background(), "r-other", user.ID, true, env.now.Unix())
	_ = env.st.SetFavorite(context.Background(), user.ID, "zhushan-2-1", true, env.now.Unix())

	doDelete := func(password string) *httptest.ResponseRecorder {
		body, _ := json.Marshal(map[string]string{"password": password})
		req := httptest.NewRequest(http.MethodDelete, "/api/v1/auth/me", bytes.NewReader(body))
		req.RemoteAddr = "127.0.0.1:41020"
		req.Header.Set("Authorization", "Bearer "+tok)
		req.Header.Set("Content-Type", "application/json")
		rec := httptest.NewRecorder()
		env.handler.ServeHTTP(rec, req)
		return rec
	}

	// Wrong password fails with 401 before calling downstream.
	if rec := doDelete("wrong-pass"); rec.Code != http.StatusUnauthorized || purgeCalls.Load() != 0 {
		t.Fatalf("wrong pw expected 401 and 0 purge calls, got code=%d calls=%d", rec.Code, purgeCalls.Load())
	}

	// Downstream 500 fails closed with 503 and preserves local account.
	purgeStatus.Store(http.StatusInternalServerError)
	if rec := doDelete("Secret#2026"); rec.Code != http.StatusServiceUnavailable {
		t.Fatalf("downstream 500 expected 503, got %d body=%s", rec.Code, rec.Body.String())
	}
	if _, err := env.st.GetUserByID(context.Background(), user.ID); err != nil {
		t.Fatalf("user must remain intact when downstream purge fails: %v", err)
	}

	// Downstream 200 succeeds, removes user & reviews, decrements like_count, recalculates stall avg.
	purgeStatus.Store(http.StatusOK)
	if rec := doDelete("Secret#2026"); rec.Code != http.StatusServiceUnavailable {
		t.Fatalf("mismatched purge acknowledgement expected 503, got %d", rec.Code)
	}
	confirm.Store(true)
	if rec := doDelete("Secret#2026"); rec.Code != http.StatusOK {
		t.Fatalf("expected 200 on delete, got %d body=%s", rec.Code, rec.Body.String())
	}
	if _, err := env.st.GetUserByID(context.Background(), user.ID); err == nil {
		t.Fatal("user should have been deleted")
	}
	detail, err := env.st.GetStallDetail(context.Background(), "zhushan-2-1")
	if err != nil {
		t.Fatalf("detail: %v", err)
	}
	if detail.ReviewCount != 1 || detail.AvgScore == nil || math.Abs(*detail.AvgScore-5.0) > 1e-6 {
		t.Fatalf("expected stall recalc to 1 review avg 5.0, got count=%d avg=%v", detail.ReviewCount, detail.AvgScore)
	}
	revs, _, err := env.st.ListStallReviews(context.Background(), "zhushan-2-1", "latest", "", 10, "")
	if err != nil || len(revs) != 1 || revs[0].LikeCount != 0 {
		t.Fatalf("expected remaining review with likeCount=0, got %+v err=%v", revs, err)
	}
}

func TestLogoutRevocationAndLogoutAll(t *testing.T) {
	env := newTestEnv(t)
	secret := strings.Repeat("l", 40)
	env.srv.cfg.CommunityAuthSecret = secret
	env.srv.communityAuthVerifier = hubauth.NewVerifier(secret, 64<<10)
	env.srv.communityAuthVerifier.SetClock(func() time.Time { return env.now })

	tok1, user := registerUserDirect(t, env, "logoutuser@s.upc.edu.cn", "退出测试同学", "PassWord#123")

	loginSecond := func() string {
		body := []byte(`{"email":"logoutuser@s.upc.edu.cn","password":"PassWord#123","deviceLabel":"second"}`)
		req := httptest.NewRequest(http.MethodPost, "/api/v1/auth/login", bytes.NewReader(body))
		req.RemoteAddr = "127.0.0.1:42001"
		req.Header.Set("Content-Type", "application/json")
		rec := httptest.NewRecorder()
		env.handler.ServeHTTP(rec, req)
		if rec.Code != http.StatusOK {
			t.Fatalf("second login status=%d body=%s", rec.Code, rec.Body.String())
		}
		var out struct {
			Token string `json:"token"`
		}
		if err := json.Unmarshal(rec.Body.Bytes(), &out); err != nil {
			t.Fatalf("decode login: %v", err)
		}
		return out.Token
	}

	introspect := func(tok, addr string) bool {
		body, _ := json.Marshal(map[string]string{"token": tok})
		req := httptest.NewRequest(http.MethodPost, "http://127.0.0.1:8081/internal/auth/v1/introspect", bytes.NewReader(body))
		req.RemoteAddr = addr
		req.Header.Set("Content-Type", "application/json")
		claims := hubauth.Claims{Actor: "course-eval", Role: hubcontract.RoleSuperAdmin, Scope: hubcontract.ScopeModuleAdmin}
		if err := hubauth.SignRequest(req, body, secret, claims, env.now); err != nil {
			t.Fatalf("sign: %v", err)
		}
		rec := httptest.NewRecorder()
		env.handler.ServeHTTP(rec, req)
		if rec.Code != http.StatusOK {
			t.Fatalf("introspect status=%d body=%s", rec.Code, rec.Body.String())
		}
		var out struct {
			Active bool `json:"active"`
		}
		_ = json.Unmarshal(rec.Body.Bytes(), &out)
		return out.Active
	}

	callAuth := func(method, path, tok string) *httptest.ResponseRecorder {
		req := httptest.NewRequest(method, path, strings.NewReader("{}"))
		req.RemoteAddr = "127.0.0.1:42002"
		if tok != "" {
			req.Header.Set("Authorization", "Bearer "+tok)
		}
		req.Header.Set("Content-Type", "application/json")
		rec := httptest.NewRecorder()
		env.handler.ServeHTTP(rec, req)
		return rec
	}

	// Logout without bearer token returns 401 AUTH_REQUIRED.
	if rec := callAuth(http.MethodPost, "/api/v1/auth/logout", ""); rec.Code != http.StatusUnauthorized || !strings.Contains(rec.Body.String(), domain.ErrCodeAuthRequired) {
		t.Fatalf("logout without token expected 401 AUTH_REQUIRED, got %d %s", rec.Code, rec.Body.String())
	}

	// Logout revokes token; /me returns 401 and introspect returns active:false.
	if rec := callAuth(http.MethodPost, "/api/v1/auth/logout", tok1); rec.Code != http.StatusOK || !strings.Contains(rec.Body.String(), `"loggedOut":true`) {
		t.Fatalf("logout expected 200 loggedOut:true, got %d %s", rec.Code, rec.Body.String())
	}
	if rec := callAuth(http.MethodGet, "/api/v1/auth/me", tok1); rec.Code != http.StatusUnauthorized {
		t.Fatalf("revoked /me expected 401, got %d", rec.Code)
	}
	if introspect(tok1, "127.0.0.1:42010") {
		t.Fatal("revoked token must be inactive on introspect")
	}
	// Repeating logout with already-revoked token is idempotent 200.
	if rec := callAuth(http.MethodPost, "/api/v1/auth/logout", tok1); rec.Code != http.StatusOK {
		t.Fatalf("idempotent logout expected 200, got %d %s", rec.Code, rec.Body.String())
	}

	// Create two active sessions, switch user to MUTED and service to READ_ONLY.
	sA := loginSecond()
	sB := loginSecond()
	if _, err := env.st.SetUserStatus(context.Background(), user.ID, domain.UserStatusMuted, env.now.Unix()+3600, env.now.Unix()); err != nil {
		t.Fatalf("mute user: %v", err)
	}
	if err := env.st.UpdateSettings(context.Background(), store.SystemSettings{
		ServiceMode:         domain.ServiceModeReadOnly,
		PoWDifficulty:       8,
		SMTPDailyCap:        300,
		ReportFoldThreshold: 3,
		ImageModDailyCap:    100,
		ImageModMonthlyCap:  1000,
	}, env.now.Unix()); err != nil {
		t.Fatalf("set read-only: %v", err)
	}

	// logout-all with invalid token returns 401 and keeps valid sessions intact.
	if rec := callAuth(http.MethodPost, "/api/v1/auth/logout-all", "invalid-token"); rec.Code != http.StatusUnauthorized || !strings.Contains(rec.Body.String(), domain.ErrCodeAuthRequired) {
		t.Fatalf("invalid logout-all expected 401 AUTH_REQUIRED, got %d %s", rec.Code, rec.Body.String())
	}
	if rec := callAuth(http.MethodGet, "/api/v1/auth/me", sB); rec.Code != http.StatusOK {
		t.Fatalf("valid session B must remain active after invalid logout-all, got %d", rec.Code)
	}

	// logout-all succeeds for muted user during READ_ONLY and revokes both sessions.
	recAll := callAuth(http.MethodPost, "/api/v1/auth/logout-all", sA)
	if recAll.Code != http.StatusOK || !strings.Contains(recAll.Body.String(), `"loggedOut":true`) || !strings.Contains(recAll.Body.String(), `"allDevices":true`) {
		t.Fatalf("logout-all expected 200 allDevices:true, got %d %s", recAll.Code, recAll.Body.String())
	}
	if rec := callAuth(http.MethodGet, "/api/v1/auth/me", sA); rec.Code != http.StatusUnauthorized {
		t.Fatalf("session A expected 401 after logout-all, got %d", rec.Code)
	}
	if rec := callAuth(http.MethodGet, "/api/v1/auth/me", sB); rec.Code != http.StatusUnauthorized {
		t.Fatalf("session B expected 401 after logout-all, got %d", rec.Code)
	}
	if introspect(sA, "127.0.0.1:42011") || introspect(sB, "127.0.0.1:42012") {
		t.Fatal("all sessions must be inactive on introspect after logout-all")
	}

	// Isolated env: DB error during logout must return 500 INTERNAL_ERROR (not 200).
	errEnv := newTestEnv(t)
	errTok, _ := registerUserDirect(t, errEnv, "dberr@s.upc.edu.cn", "库错测试", "PassWord#123")
	if err := errEnv.st.Close(); err != nil {
		t.Fatalf("close db: %v", err)
	}
	reqErr := httptest.NewRequest(http.MethodPost, "/api/v1/auth/logout", strings.NewReader("{}"))
	reqErr.RemoteAddr = "127.0.0.1:42020"
	reqErr.Header.Set("Authorization", "Bearer "+errTok)
	recErr := httptest.NewRecorder()
	errEnv.handler.ServeHTTP(recErr, reqErr)
	if recErr.Code != http.StatusInternalServerError || !strings.Contains(recErr.Body.String(), domain.ErrCodeInternalError) {
		t.Fatalf("logout on closed DB expected 500 INTERNAL_ERROR, got %d %s", recErr.Code, recErr.Body.String())
	}
}

func TestUnifiedDownstreamRevocationNotifications(t *testing.T) {
	env := newTestEnv(t)
	secret := strings.Repeat("r", 40)
	env.srv.cfg.CommunityAuthSecret = secret
	env.srv.communityAuthVerifier = hubauth.NewVerifier(secret, 64<<10)
	env.srv.communityAuthVerifier.SetClock(func() time.Time { return env.now })

	type revokeEvent struct {
		Scope     string `json:"scope"`
		UserID    string `json:"userId"`
		TokenHash string `json:"tokenHash"`
		Reason    string `json:"reason"`
	}
	var mu sync.Mutex
	var events []revokeEvent
	var revokeStatus atomic.Int32
	revokeStatus.Store(http.StatusOK)

	revokeVerifier := hubauth.NewVerifier(secret, 64<<10)
	revokeVerifier.SetClock(func() time.Time { return env.now })
	downstream := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != "/internal/auth/v1/revoke" {
			http.NotFound(w, r)
			return
		}
		if _, err := revokeVerifier.VerifyRequest(r); err != nil {
			w.WriteHeader(http.StatusUnauthorized)
			return
		}
		var ev revokeEvent
		_ = json.NewDecoder(r.Body).Decode(&ev)
		mu.Lock()
		events = append(events, ev)
		mu.Unlock()
		code := int(revokeStatus.Load())
		w.WriteHeader(code)
		if code == http.StatusOK {
			_ = json.NewEncoder(w).Encode(map[string]any{"revoked": true, "scope": ev.Scope})
		}
	}))
	defer downstream.Close()
	env.srv.cfg.CommunityPurgeURLs = []string{downstream.URL + "/internal/users/{id}/purge"}

	tok1, user := registerUserDirect(t, env, "syncuser@s.upc.edu.cn", "同步撤销", "PassWord#123")

	// 1. Logout dispatches TOKEN/LOGOUT with token hash.
	outReq := httptest.NewRequest(http.MethodPost, "/api/v1/auth/logout", strings.NewReader("{}"))
	outReq.RemoteAddr = "127.0.0.1:43001"
	outReq.Header.Set("Authorization", "Bearer "+tok1)
	outRec := httptest.NewRecorder()
	env.handler.ServeHTTP(outRec, outReq)
	if outRec.Code != http.StatusOK || !strings.Contains(outRec.Body.String(), `"downstreamRevoked":true`) {
		t.Fatalf("logout expected 200 downstreamRevoked:true, got %d %s", outRec.Code, outRec.Body.String())
	}

	// Login again and trigger logout-all.
	loginReq := httptest.NewRequest(http.MethodPost, "/api/v1/auth/login", strings.NewReader(`{"email":"syncuser@s.upc.edu.cn","password":"PassWord#123","deviceLabel":"d2"}`))
	loginReq.RemoteAddr = "127.0.0.1:43002"
	loginReq.Header.Set("Content-Type", "application/json")
	loginRec := httptest.NewRecorder()
	env.handler.ServeHTTP(loginRec, loginReq)
	var loginOut struct {
		Token string `json:"token"`
	}
	_ = json.Unmarshal(loginRec.Body.Bytes(), &loginOut)

	allReq := httptest.NewRequest(http.MethodPost, "/api/v1/auth/logout-all", strings.NewReader("{}"))
	allReq.RemoteAddr = "127.0.0.1:43003"
	allReq.Header.Set("Authorization", "Bearer "+loginOut.Token)
	allRec := httptest.NewRecorder()
	env.handler.ServeHTTP(allRec, allReq)
	if allRec.Code != http.StatusOK || !strings.Contains(allRec.Body.String(), `"downstreamRevoked":true`) {
		t.Fatalf("logout-all expected 200 downstreamRevoked:true, got %d %s", allRec.Code, allRec.Body.String())
	}

	// 2. Password reset dispatches USER/PASSWORD_RESET.
	normEmail, _, _ := domain.NormalizeAndValidateEmail("syncuser@s.upc.edu.cn", env.srv.cfg.AllowedEmailDomains)
	emailHash := env.srv.emailHasher.HashEmail(normEmail)
	codeHash := env.srv.otpHasher.HashOTP(emailHash, string(domain.OTPPurposeResetPassword), "654321")
	if err := env.st.UpsertOTP(context.Background(), emailHash, domain.OTPPurposeResetPassword, codeHash, env.now.Unix(), env.now.Unix()+600); err != nil {
		t.Fatalf("upsert reset otp: %v", err)
	}
	resetReq := httptest.NewRequest(http.MethodPost, "/api/v1/auth/reset-password", strings.NewReader(`{"email":"syncuser@s.upc.edu.cn","code":"654321","newPassword":"NewPassWord#456"}`))
	resetReq.RemoteAddr = "127.0.0.1:43004"
	resetReq.Header.Set("Content-Type", "application/json")
	resetRec := httptest.NewRecorder()
	env.handler.ServeHTTP(resetRec, resetReq)
	if resetRec.Code != http.StatusOK || !strings.Contains(resetRec.Body.String(), `"downstreamRevoked":true`) {
		t.Fatalf("reset-password expected 200 downstreamRevoked:true, got %d %s", resetRec.Code, resetRec.Body.String())
	}

	// 3. Admin MUTED and BANNED status changes dispatch USER/USER_STATUS_CHANGED and USER/USER_BANNED.
	adminSess := env.srv.adminSessions.Create("admin")
	adminStatus := func(body string, addr string) *httptest.ResponseRecorder {
		req := httptest.NewRequest(http.MethodPost, "/admin/api/v1/users/"+user.ID+"/status", strings.NewReader(body))
		req.RemoteAddr = addr
		req.Header.Set("Content-Type", "application/json")
		req.Header.Set("X-CSRF-Token", adminSess.CSRFToken)
		req.AddCookie(&http.Cookie{Name: security.AdminSessionCookieName, Value: adminSess.ID})
		rec := httptest.NewRecorder()
		env.handler.ServeHTTP(rec, req)
		return rec
	}
	if rec := adminStatus(`{"status":"MUTED","muteHours":2}`, "127.0.0.1:43005"); rec.Code != http.StatusOK {
		t.Fatalf("admin mute failed: %d %s", rec.Code, rec.Body.String())
	}
	if rec := adminStatus(`{"status":"BANNED"}`, "127.0.0.1:43006"); rec.Code != http.StatusOK {
		t.Fatalf("admin ban failed: %d %s", rec.Code, rec.Body.String())
	}

	mu.Lock()
	got := append([]revokeEvent(nil), events...)
	mu.Unlock()
	if len(got) != 5 {
		t.Fatalf("expected 5 revoke notifications, got %d: %+v", len(got), got)
	}
	if got[0].Scope != "TOKEN" || got[0].Reason != "LOGOUT" || got[0].TokenHash != security.HashSessionToken(tok1) || got[0].UserID != "" {
		t.Fatalf("event 0 mismatch: %+v", got[0])
	}
	if got[1].Scope != "USER" || got[1].Reason != "LOGOUT_ALL" || got[1].UserID != user.ID {
		t.Fatalf("event 1 mismatch: %+v", got[1])
	}
	if got[2].Scope != "USER" || got[2].Reason != "PASSWORD_RESET" || got[2].UserID != user.ID {
		t.Fatalf("event 2 mismatch: %+v", got[2])
	}
	if got[3].Scope != "USER" || got[3].Reason != "USER_STATUS_CHANGED" || got[3].UserID != user.ID {
		t.Fatalf("event 3 mismatch: %+v", got[3])
	}
	if got[4].Scope != "USER" || got[4].Reason != "USER_BANNED" || got[4].UserID != user.ID {
		t.Fatalf("event 4 mismatch: %+v", got[4])
	}

	// 4. When downstream returns 500, local revocation still succeeds with downstreamRevoked:false and SYNC_DEGRADED audit.
	revokeStatus.Store(http.StatusInternalServerError)
	outDegraded := httptest.NewRequest(http.MethodPost, "/api/v1/auth/logout", strings.NewReader("{}"))
	outDegraded.RemoteAddr = "127.0.0.1:43007"
	outDegraded.Header.Set("Authorization", "Bearer "+tok1)
	outDegRec := httptest.NewRecorder()
	env.handler.ServeHTTP(outDegRec, outDegraded)
	if outDegRec.Code != http.StatusOK || !strings.Contains(outDegRec.Body.String(), `"downstreamRevoked":false`) {
		t.Fatalf("degraded logout expected 200 downstreamRevoked:false, got %d %s", outDegRec.Code, outDegRec.Body.String())
	}
	if rec := adminStatus(`{"status":"BANNED"}`, "127.0.0.1:43008"); rec.Code != http.StatusOK {
		t.Fatalf("degraded admin ban failed: %d", rec.Code)
	}
	logs, err := env.st.ListAuditLogs(context.Background(), 20)
	if err != nil {
		t.Fatalf("list audit logs: %v", err)
	}
	sawDegraded := false
	for _, l := range logs {
		if l.Action == "USER_STATUS" && l.TargetID == user.ID && strings.Contains(l.Result, "BANNED/SYNC_DEGRADED") {
			sawDegraded = true
		}
	}
	if !sawDegraded {
		t.Fatalf("expected BANNED/SYNC_DEGRADED audit entry, got %+v", logs)
	}
}
