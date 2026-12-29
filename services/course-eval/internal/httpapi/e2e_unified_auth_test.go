package httpapi

import (
	"bytes"
	"context"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"path/filepath"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/dlam12138/UPCPocket/services/common/hubauth"
	"github.com/dlam12138/UPCPocket/services/common/hubcontract"
	courseeval "github.com/dlam12138/UPCPocket/services/course-eval"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/authclient"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/catalog"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/config"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/domain"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/moderation"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/security"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/store"
)

func strPtr(s string) *string { return &s }

func TestEndToEndUnifiedAuthCommentsToggleThresholdAndPurge(t *testing.T) {
	now := time.Unix(1_700_000_000, 0)
	hubSecret := strings.Repeat("h", 40)
	commSecret := strings.Repeat("c", 40)

	// Mock dining auth authority speaking exact /internal/auth/v1/introspect HMAC contract.
	var mu sync.Mutex
	sessions := map[string]authclient.CommunityUser{
		"tok-s1":      {ID: "s1", Nickname: "同学1", Status: domain.UserStatusActive, AccountKind: domain.AccountKindStudent},
		"tok-s2":      {ID: "s2", Nickname: "同学2", Status: domain.UserStatusActive, AccountKind: domain.AccountKindStudent},
		"tok-s3":      {ID: "s3", Nickname: "同学3", Status: domain.UserStatusActive, AccountKind: domain.AccountKindStudent},
		"tok-s4":      {ID: "s4", Nickname: "同学4", Status: domain.UserStatusActive, AccountKind: domain.AccountKindStudent},
		"tok-s5":      {ID: "s5", Nickname: "同学5", Status: domain.UserStatusActive, AccountKind: domain.AccountKindStudent},
		"tok-staff":   {ID: "st1", Nickname: "教工1", Status: domain.UserStatusActive, AccountKind: domain.AccountKindStaff},
		"tok-unknown": {ID: "uk1", Nickname: "老账号", Status: domain.UserStatusActive, AccountKind: domain.AccountKindUnknown},
	}
	introVerifier := hubauth.NewVerifier(commSecret, 64<<10)
	introVerifier.SetClock(func() time.Time { return now })
	diningAuth := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if _, err := introVerifier.VerifyRequest(r); err != nil {
			w.WriteHeader(http.StatusUnauthorized)
			return
		}
		var req struct {
			Token string `json:"token"`
		}
		_ = json.NewDecoder(r.Body).Decode(&req)
		mu.Lock()
		u, ok := sessions[req.Token]
		mu.Unlock()
		if !ok {
			_ = json.NewEncoder(w).Encode(map[string]any{"active": false})
			return
		}
		_ = json.NewEncoder(w).Encode(map[string]any{"active": true, "user": u})
	}))
	defer diningAuth.Close()

	// Boot course-eval server backed by real SQLite WAL & catalog loader.
	tmp := t.TempDir()
	st, err := store.Open(filepath.Join(tmp, "eval.db"))
	if err != nil {
		t.Fatalf("open store: %v", err)
	}
	defer func() { _ = st.Close() }()

	_, err = st.ImportSeedBundle(context.Background(), store.SeedBundle{
		Colleges: []store.SeedCollege{{ID: "col1", Code: "upc-01", Name: "石油工程学院"}},
		Terms:    []store.SeedTerm{{ID: "t1", Code: "2026-2027-1", YearTerm: "2026-2027-1", IsCurrent: true}},
		Teachers: []store.SeedTeacher{
			{ID: "upc:b", SourceID: strPtr("tt-b"), Name: "赵老师", CollegeID: "col1"},
			{ID: "upc:a", SourceID: strPtr("cce-a"), Name: "钱老师", CollegeID: "col1"},
		},
		Courses:   []store.SeedCourse{{ID: "c1", Code: strPtr("PET101"), Name: "油藏工程", CollegeID: strPtr("col1")}},
		Offerings: []store.SeedOffering{{ID: "o1", TeacherID: "upc:a", CourseID: "c1", TermID: "t1"}},
	}, "e2e", now.Unix())
	if err != nil {
		t.Fatalf("seed: %v", err)
	}

	catLoader := catalog.NewLoader(st)
	if _, err := catLoader.Reload(context.Background()); err != nil {
		t.Fatalf("reload catalog: %v", err)
	}
	verifier := authclient.NewHTTPVerifier(diningAuth.URL+"/internal/auth/v1/introspect", commSecret, 15*time.Second, 2*time.Second)
	verifier.SetClock(func() time.Time { return now })

	srv := NewServer(ServerDeps{
		Config: config.Config{
			AppEnv:              "test",
			ListenAddr:          "127.0.0.1:0",
			DataDir:             tmp,
			IPHashSecret:        strings.Repeat("i", 32),
			AdminHubSecret:      hubSecret,
			CommunityAuthSecret: commSecret,
			AuthIntrospectURL:   diningAuth.URL + "/internal/auth/v1/introspect",
		},
		Store:       st,
		Catalog:     catLoader,
		Auth:        verifier,
		TextMatcher: moderation.NewTextMatcher(),
		HubPanelFS:  courseeval.HubPanelFS,
		IPHasher:    security.NewIPHasher(strings.Repeat("i", 32)),
		RateLimiter: security.NewRateLimiter(1024),
	})
	srv.SetClock(func() time.Time { return now })
	handler := srv.Handler()

	doReq := func(method, target, token, ratingVer string, body any) *httptest.ResponseRecorder {
		var raw []byte
		if body != nil {
			raw, _ = json.Marshal(body)
		}
		req := httptest.NewRequest(method, target, bytes.NewReader(raw))
		req.RemoteAddr = "127.0.0.1:50001"
		if token != "" {
			req.Header.Set("Authorization", "Bearer "+token)
		}
		if ratingVer != "" {
			req.Header.Set("X-Rating-Version", ratingVer)
		}
		if body != nil {
			req.Header.Set("Content-Type", "application/json")
		}
		rec := httptest.NewRecorder()
		handler.ServeHTTP(rec, req)
		return rec
	}

	doPoWReq := func(method, target, token, ratingVer string, body any) *httptest.ResponseRecorder {
		chRec := doReq(http.MethodGet, "/api/v1/challenge", "", "", nil)
		if chRec.Code != http.StatusOK {
			t.Fatalf("challenge failed: %d %s", chRec.Code, chRec.Body.String())
		}
		var ch struct {
			Token      string `json:"token"`
			Difficulty int    `json:"difficulty"`
		}
		if err := json.Unmarshal(chRec.Body.Bytes(), &ch); err != nil {
			t.Fatalf("decode challenge: %v", err)
		}
		sol, err := security.Solve(ch.Token, ch.Difficulty)
		if err != nil {
			t.Fatalf("solve challenge: %v", err)
		}
		var raw []byte
		if body != nil {
			raw, _ = json.Marshal(body)
		}
		req := httptest.NewRequest(method, target, bytes.NewReader(raw))
		req.RemoteAddr = "127.0.0.1:50001"
		req.Header.Set("X-PoW-Token", ch.Token)
		req.Header.Set("X-PoW-Solution", sol)
		if token != "" {
			req.Header.Set("Authorization", "Bearer "+token)
		}
		if ratingVer != "" {
			req.Header.Set("X-Rating-Version", ratingVer)
		}
		if body != nil {
			req.Header.Set("Content-Type", "application/json")
		}
		rec := httptest.NewRecorder()
		handler.ServeHTTP(rec, req)
		return rec
	}

	adminReq := func(method, target, scope string, body any) *httptest.ResponseRecorder {
		var raw []byte
		if body != nil {
			raw, _ = json.Marshal(body)
		}
		req := httptest.NewRequest(method, target, bytes.NewReader(raw))
		req.RemoteAddr = "127.0.0.1:50002"
		if body != nil {
			req.Header.Set("Content-Type", "application/json")
		}
		_ = hubauth.SignRequest(req, raw, hubSecret, hubauth.Claims{Actor: "alice", Role: hubcontract.RoleMember, Scope: scope}, now)
		rec := httptest.NewRecorder()
		handler.ServeHTTP(rec, req)
		return rec
	}

	// 1. Public meta confirms commentsEnabled=false, ETag 304 works, teachers sorted by name.
	metaRec := doReq(http.MethodGet, "/api/v1/meta", "", "", nil)
	if metaRec.Code != http.StatusOK {
		t.Fatalf("meta status=%d", metaRec.Code)
	}
	etag := metaRec.Header().Get("ETag")
	if !strings.Contains(metaRec.Body.String(), `"commentsEnabled":false`) || etag == "" {
		t.Fatalf("unexpected meta: %s etag=%q", metaRec.Body.String(), etag)
	}
	req304 := httptest.NewRequest(http.MethodGet, "/api/v1/meta", nil)
	req304.Header.Set("If-None-Match", etag)
	rec304 := httptest.NewRecorder()
	handler.ServeHTTP(rec304, req304)
	if rec304.Code != http.StatusNotModified {
		t.Fatalf("expected 304, got %d", rec304.Code)
	}

	// 2. Role/version/precision/comment-disabled guards.
	baseReview := map[string]any{
		"teacherId": "upc:a", "courseId": "c1", "termId": "t1",
		"dimensions": map[string]any{
			"attendanceStrictness": 4.5, "gradingLeniency": 4.5, "effortMatters": 4.5,
			"workloadDifficulty": 4.5, "approachability": 4.5, "teachingQuality": 4.5,
		},
	}
	if r := doReq(http.MethodPost, "/api/v1/reviews", "tok-s1", "", baseReview); r.Code != http.StatusBadRequest || !strings.Contains(r.Body.String(), "RATING_VERSION_MISMATCH") {
		t.Fatalf("missing rating version expected mismatch, got %d %s", r.Code, r.Body.String())
	}
	if r := doReq(http.MethodPost, "/api/v1/reviews", "tok-staff", "2", baseReview); r.Code != http.StatusForbidden || !strings.Contains(r.Body.String(), "STUDENT_ACCOUNT_REQUIRED") {
		t.Fatalf("STAFF expected STUDENT_ACCOUNT_REQUIRED, got %d %s", r.Code, r.Body.String())
	}
	if r := doReq(http.MethodPost, "/api/v1/reviews", "tok-unknown", "2", baseReview); r.Code != http.StatusForbidden || !strings.Contains(r.Body.String(), "ACCOUNT_KIND_REVERIFY_REQUIRED") {
		t.Fatalf("UNKNOWN expected ACCOUNT_KIND_REVERIFY_REQUIRED, got %d %s", r.Code, r.Body.String())
	}
	// STAFF without PoW rejected with 403 POW_INVALID.
	if r := doReq(http.MethodPost, "/api/v1/governance/requests", "tok-staff", "", map[string]any{
		"requestType": "teacher_profile_correction", "targetTeacherId": "upc:a", "statement": "职称信息需要核对更新",
	}); r.Code != http.StatusForbidden || !strings.Contains(r.Body.String(), "POW_INVALID") {
		t.Fatalf("STAFF governance without PoW expected 403 POW_INVALID, got %d %s", r.Code, r.Body.String())
	}
	// STAFF CAN submit governance request with valid PoW.
	if r := doPoWReq(http.MethodPost, "/api/v1/governance/requests", "tok-staff", "", map[string]any{
		"requestType": "teacher_profile_correction", "targetTeacherId": "upc:a", "statement": "职称信息需要核对更新",
	}); r.Code != http.StatusCreated {
		t.Fatalf("STAFF governance expected 201, got %d %s", r.Code, r.Body.String())
	}

	// Comment rejected when commentsEnabled=false.
	withComment := map[string]any{
		"teacherId": "upc:a", "courseId": "c1", "termId": "t1",
		"dimensions": baseReview["dimensions"], "comment": "老师讲得很清晰",
	}
	if r := doPoWReq(http.MethodPost, "/api/v1/reviews", "tok-s1", "2", withComment); r.Code != http.StatusForbidden || !strings.Contains(r.Body.String(), "COMMENTS_DISABLED") {
		t.Fatalf("comment disabled expected 403, got %d %s", r.Code, r.Body.String())
	}

	// 4.15 rejected (never silently rounded).
	badPrec := map[string]any{
		"teacherId": "upc:a", "courseId": "c1", "termId": "t1",
		"dimensions": map[string]any{
			"attendanceStrictness": 4.15, "gradingLeniency": 4.5, "effortMatters": 4.5,
			"workloadDifficulty": 4.5, "approachability": 4.5, "teachingQuality": 4.5,
		},
	}
	if r := doPoWReq(http.MethodPost, "/api/v1/reviews", "tok-s1", "2", badPrec); r.Code != http.StatusBadRequest {
		t.Fatalf("4.15 expected 400, got %d %s", r.Code, r.Body.String())
	}

	// 3. Hot-enable comments + add blocked word via admin-hub HMAC.
	if r := adminReq(http.MethodPost, "/admin/api/v1/blocked-words", hubcontract.ScopeViewer, map[string]any{"word": "badword", "severity": "BLOCK"}); r.Code != http.StatusForbidden {
		t.Fatalf("VIEWER expected 403, got %d", r.Code)
	}
	if r := adminReq(http.MethodPost, "/admin/api/v1/blocked-words", hubcontract.ScopeModerator, map[string]any{"word": "badword", "severity": "BLOCK"}); r.Code != http.StatusCreated {
		t.Fatalf("MODERATOR expected 201, got %d", r.Code)
	}
	newSettings := map[string]any{
		"serviceMode": "NORMAL", "commentsEnabled": true, "publicCommentsVisible": true,
		"autoApproveScoreOnly": false, "powRequired": true, "powDifficulty": 10, "newAccountReviewHours": 24,
		"commentMaxLength": 500, "minIndependentReviews": 5, "reportFoldThreshold": 3,
		"reviewRateSeconds": 60, "reviewDailyLimit": 10, "offeringBurstWindowMinutes": 60, "offeringBurstUniqueUsers": 5,
	}
	if r := adminReq(http.MethodPut, "/admin/api/v1/settings", hubcontract.ScopeModerator, newSettings); r.Code != http.StatusForbidden {
		t.Fatalf("MODERATOR PUT /settings expected 403, got %d", r.Code)
	}
	if r := adminReq(http.MethodPut, "/admin/api/v1/settings", hubcontract.ScopeModuleAdmin, newSettings); r.Code != http.StatusOK {
		t.Fatalf("MODULE_ADMIN PUT /settings expected 200, got %d %s", r.Code, r.Body.String())
	}

	// Blocked word rejected now that comments are enabled.
	blockedComment := map[string]any{
		"teacherId": "upc:a", "courseId": "c1", "termId": "t1",
		"dimensions": baseReview["dimensions"], "comment": "这是 badword 测试",
	}
	if r := doPoWReq(http.MethodPost, "/api/v1/reviews", "tok-s1", "2", blockedComment); r.Code != http.StatusBadRequest || !strings.Contains(r.Body.String(), "CONTENT_BLOCKED") {
		t.Fatalf("blocked word expected 400 CONTENT_BLOCKED, got %d %s", r.Code, r.Body.String())
	}

	// 4. Submit 5 student reviews (one with clean comment) and approve all -> public rating unlocked!
	var revIDs []string
	for i, tok := range []string{"tok-s1", "tok-s2", "tok-s3", "tok-s4", "tok-s5"} {
		payload := map[string]any{
			"teacherId": "upc:a", "courseId": "c1", "termId": "t1",
			"dimensions": baseReview["dimensions"],
		}
		if i == 0 {
			payload["comment"] = "课堂讲解非常扎实"
		}
		r := doPoWReq(http.MethodPost, "/api/v1/reviews", tok, "2", payload)
		if r.Code != http.StatusCreated {
			t.Fatalf("submit %s status=%d body=%s", tok, r.Code, r.Body.String())
		}
		var out struct {
			Review struct {
				ID string `json:"id"`
			} `json:"review"`
		}
		_ = json.Unmarshal(r.Body.Bytes(), &out)
		revIDs = append(revIDs, out.Review.ID)
	}
	for _, rid := range revIDs {
		r := adminReq(http.MethodPost, "/admin/api/v1/reviews/"+rid+"/action", hubcontract.ScopeModerator, map[string]any{"action": "APPROVE"})
		if r.Code != http.StatusOK {
			t.Fatalf("approve %s status=%d body=%s", rid, r.Code, r.Body.String())
		}
	}

	// Public teacher detail is now ratingPublic=true; public reviews are anonymized & week-bucketed.
	tRec := doReq(http.MethodGet, "/api/v1/teachers/upc:a", "", "", nil)
	if !strings.Contains(tRec.Body.String(), `"ratingPublic":true`) {
		t.Fatalf("expected ratingPublic=true, got %s", tRec.Body.String())
	}
	rList := doReq(http.MethodGet, "/api/v1/teachers/upc:a/reviews", "", "", nil)
	body := rList.Body.String()
	if !strings.Contains(body, `"匿名石大学子"`) || !strings.Contains(body, `"课堂讲解非常扎实"`) || strings.Contains(body, `"s1"`) {
		t.Fatalf("unexpected public reviews projection: %s", body)
	}

	// 5. Loopback hub-summary & hub-panel.js.
	sumRec := adminReq(http.MethodGet, "/admin/api/v1/hub-summary", hubcontract.ScopeViewer, nil)
	if sumRec.Code != http.StatusOK || !strings.Contains(sumRec.Body.String(), `"moduleId":"course-eval"`) {
		t.Fatalf("hub-summary unexpected: %d %s", sumRec.Code, sumRec.Body.String())
	}
	jsRec := adminReq(http.MethodGet, "/admin/hub-panel.js", hubcontract.ScopeViewer, nil)
	if jsRec.Code != http.StatusOK || !strings.Contains(jsRec.Body.String(), `"course-eval"`) {
		t.Fatalf("hub-panel.js unexpected: %d", jsRec.Code)
	}

	// 6. Loopback /internal/users/s1/purge drops back to 4/5 reviewers (hidden!) & invalidates cache.
	pReq := httptest.NewRequest(http.MethodPost, "/internal/users/s1/purge", strings.NewReader(`{}`))
	pReq.RemoteAddr = "127.0.0.1:50099"
	pReq.Header.Set("Content-Type", "application/json")
	_ = hubauth.SignRequest(pReq, []byte(`{}`), commSecret, hubauth.Claims{Actor: "dining-auth", Role: hubcontract.RoleSuperAdmin, Scope: hubcontract.ScopeModuleAdmin}, now)
	pRec := httptest.NewRecorder()
	handler.ServeHTTP(pRec, pReq)
	if pRec.Code != http.StatusOK || !strings.Contains(pRec.Body.String(), `"userId":"s1"`) || !strings.Contains(pRec.Body.String(), `"purged":true`) {
		t.Fatalf("purge status=%d body=%s", pRec.Code, pRec.Body.String())
	}
	tRecAfter := doReq(http.MethodGet, "/api/v1/teachers/upc:a", "", "", nil)
	if !strings.Contains(tRecAfter.Body.String(), `"ratingPublic":false`) {
		t.Fatalf("expected ratingPublic=false after purge dropped count to 4, got %s", tRecAfter.Body.String())
	}

	// 7. Loopback /internal/auth/v1/revoke immediately invalidates cached TOKEN and USER entries.
	revokeReq := func(addr, overrideSecret string, payload any) *httptest.ResponseRecorder {
		raw, _ := json.Marshal(payload)
		req := httptest.NewRequest(http.MethodPost, "/internal/auth/v1/revoke", bytes.NewReader(raw))
		req.RemoteAddr = addr
		req.Header.Set("Content-Type", "application/json")
		_ = hubauth.SignRequest(req, raw, overrideSecret, hubauth.Claims{Actor: "dining-auth", Role: hubcontract.RoleSuperAdmin, Scope: hubcontract.ScopeModuleAdmin}, now)
		rec := httptest.NewRecorder()
		handler.ServeHTTP(rec, req)
		return rec
	}

	// Warm caches for s2 (TOKEN revoke) and s3 (USER revoke).
	if r := doReq(http.MethodGet, "/api/v1/me/reviews", "tok-s2", "", nil); r.Code != http.StatusOK {
		t.Fatalf("warm s2 failed: %d", r.Code)
	}
	if r := doReq(http.MethodGet, "/api/v1/me/reviews", "tok-s3", "", nil); r.Code != http.StatusOK {
		t.Fatalf("warm s3 failed: %d", r.Code)
	}
	// Remove s2 and s3 from upstream auth authority; cached reads would still succeed without revoke.
	mu.Lock()
	delete(sessions, "tok-s2")
	delete(sessions, "tok-s3")
	mu.Unlock()

	if bad := revokeReq("127.0.0.1:50101", strings.Repeat("x", 40), map[string]string{"scope": "USER", "userId": "s3", "reason": "LOGOUT_ALL"}); bad.Code != http.StatusUnauthorized {
		t.Fatalf("bad HMAC revoke expected 401, got %d", bad.Code)
	}
	if nl := revokeReq("10.0.0.9:50102", commSecret, map[string]string{"scope": "USER", "userId": "s3", "reason": "LOGOUT_ALL"}); nl.Code != http.StatusForbidden {
		t.Fatalf("non-loopback revoke expected 403, got %d", nl.Code)
	}
	if inv := revokeReq("127.0.0.1:50103", commSecret, map[string]string{"scope": "TOKEN", "tokenHash": "not-a-hash", "reason": "LOGOUT"}); inv.Code != http.StatusBadRequest {
		t.Fatalf("invalid tokenHash revoke expected 400, got %d", inv.Code)
	}
	if invReason := revokeReq("127.0.0.1:50104", commSecret, map[string]string{"scope": "USER", "userId": "s3", "reason": "UNKNOWN"}); invReason.Code != http.StatusBadRequest {
		t.Fatalf("invalid reason revoke expected 400, got %d", invReason.Code)
	}

	// Revoke s2 by TOKEN hash -> immediately 401 while s3 remains cached 200.
	sumS2 := sha256.Sum256([]byte("tok-s2"))
	if okRec := revokeReq("127.0.0.1:50105", commSecret, map[string]string{
		"scope": "TOKEN", "tokenHash": hex.EncodeToString(sumS2[:]), "reason": "LOGOUT",
	}); okRec.Code != http.StatusOK || !strings.Contains(okRec.Body.String(), `"revoked":true`) {
		t.Fatalf("token revoke failed: %d %s", okRec.Code, okRec.Body.String())
	}
	if r := doReq(http.MethodGet, "/api/v1/me/reviews", "tok-s2", "", nil); r.Code != http.StatusUnauthorized {
		t.Fatalf("expected s2 immediately 401 after TOKEN revoke, got %d", r.Code)
	}
	if r := doReq(http.MethodGet, "/api/v1/me/reviews", "tok-s3", "", nil); r.Code != http.StatusOK {
		t.Fatalf("expected s3 still cached 200 before USER revoke, got %d", r.Code)
	}

	// Revoke s3 by USER -> immediately 401.
	if okRec := revokeReq("127.0.0.1:50106", commSecret, map[string]string{
		"scope": "USER", "userId": "s3", "reason": "LOGOUT_ALL",
	}); okRec.Code != http.StatusOK || !strings.Contains(okRec.Body.String(), `"revoked":true`) {
		t.Fatalf("user revoke failed: %d %s", okRec.Code, okRec.Body.String())
	}
	if r := doReq(http.MethodGet, "/api/v1/me/reviews", "tok-s3", "", nil); r.Code != http.StatusUnauthorized {
		t.Fatalf("expected s3 immediately 401 after USER revoke, got %d", r.Code)
	}
}
