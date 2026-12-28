package httpapi

import (
	"bytes"
	"encoding/json"
	"image"
	"image/color"
	"image/jpeg"
	"io"
	"log/slog"
	"mime/multipart"
	"net/http"
	"net/http/httptest"
	"net/netip"
	"os"
	"path/filepath"
	"strings"
	"testing"
	"time"

	"github.com/dlam12138/UPCPocket/services/lost-found/internal/config"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/domain"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/media"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/moderation"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/security"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/store"
)

type testEnv struct {
	srv      *Server
	ts       *httptest.Server
	store    *store.Store
	media    *media.Processor
	now      time.Time
	adminPwd string
}

func newTestEnv(t *testing.T) *testEnv {
	t.Helper()
	dir := t.TempDir()
	adminPwd := "StrongAdminPass!2026"
	hash, err := security.HashPassword(adminPwd)
	if err != nil {
		t.Fatal(err)
	}
	cfg := config.Config{
		ListenAddr:           "127.0.0.1:0",
		PublicBaseURL:        "https://lostfound.upcpocket.cn",
		DataDir:              dir,
		TrustedProxies:       []netip.Prefix{netip.MustParsePrefix("127.0.0.1/32")},
		IPHashSecret:         "11111111111111111111111111111111",
		PoWSigningSecret:     "22222222222222222222222222222222",
		AdminUsername:        "admin",
		AdminPasswordHash:    hash,
		AdminCookieSecure:    false,
		AdminSessionIdleTTL:  time.Hour,
		AdminSessionMaxTTL:   4 * time.Hour,
		RetentionDays:        7,
		MaxImagesPerPost:     3,
		MaxImageUploadBytes:  5 * 1024 * 1024,
		MaxRequestBodyBytes:  18 * 1024 * 1024,
		MaxImageEdgePx:       6000,
		MaxImagePixels:       25_000_000,
		FullImageMaxEdgePx:   1440,
		ThumbImageMaxEdgePx:  360,
		MaxConcurrentDecodes: 2,
		DiskQuotaBytes:       20 * 1024 * 1024,
		ModerationProvider:   "noop",
		ImageModDailyCap:     200,
		ImageModMonthlyCap:   3000,
	}
	st, err := store.Open(filepath.Join(dir, "lf.db"))
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { _ = st.Close() })
	proc, err := media.NewProcessor(media.Options{
		ImagesDir:            filepath.Join(dir, "images"),
		MaxUploadBytes:       cfg.MaxImageUploadBytes,
		MaxEdgePx:            cfg.MaxImageEdgePx,
		MaxPixels:            cfg.MaxImagePixels,
		FullMaxEdgePx:        cfg.FullImageMaxEdgePx,
		ThumbMaxEdgePx:       cfg.ThumbImageMaxEdgePx,
		MaxConcurrentDecodes: cfg.MaxConcurrentDecodes,
		DiskQuotaBytes:       cfg.DiskQuotaBytes,
	})
	if err != nil {
		t.Fatal(err)
	}
	env := &testEnv{
		store:    st,
		media:    proc,
		now:      time.Date(2026, 12, 25, 10, 0, 0, 0, time.UTC),
		adminPwd: adminPwd,
	}
	pow := security.NewPoWManager(cfg.PoWSigningSecret, 120*time.Second)
	pow.SetClock(func() time.Time { return env.now })
	// Lower default PoW difficulty in test DB for fast execution.
	_ = st.UpdateSettings(t.Context(), store.RuntimeSettings{
		ServiceMode:         domain.ServiceModeNormal,
		PoWDifficulty:       8,
		ReportFoldThreshold: 3,
		MaxPostsPerHour:     60,
		DiskQuotaBytes:      cfg.DiskQuotaBytes,
		ImageModDailyCap:    200,
		ImageModMonthlyCap:  3000,
	}, env.now.Unix())

	logger := slog.New(slog.NewJSONHandler(io.Discard, nil))
	srv := NewServer(Dependencies{
		Config:     cfg,
		Store:      st,
		Media:      proc,
		TextMod:    moderation.NewTextMatcher(),
		ImageMod:   moderation.NewGuardedImageModerator(moderation.NoopModerator{}, st, nil),
		PoW:        pow,
		IPHasher:   security.NewIPHasher(cfg.IPHashSecret),
		Limiter:    security.NewRateLimiter(1024),
		LoginGuard: security.NewLoginGuard(5, 15*time.Minute),
		Sessions:   security.NewSessionStore(cfg.AdminSessionIdleTTL, cfg.AdminSessionMaxTTL),
		Logger:     logger,
		NowFn:      func() time.Time { return env.now },
	})
	env.srv = srv
	env.ts = httptest.NewServer(srv.Handler())
	t.Cleanup(env.ts.Close)
	return env
}

func (e *testEnv) solveChallenge(t *testing.T, clientIP string) (string, string) {
	t.Helper()
	req, _ := http.NewRequest("GET", e.ts.URL+"/api/v1/challenge", nil)
	if clientIP != "" {
		req.Header.Set("X-Forwarded-For", clientIP)
	}
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		b, _ := io.ReadAll(resp.Body)
		t.Fatalf("challenge failed %d: %s", resp.StatusCode, string(b))
	}
	var chal security.PoWChallenge
	if err := json.NewDecoder(resp.Body).Decode(&chal); err != nil {
		t.Fatal(err)
	}
	sol, err := security.Solve(chal.Token, chal.Difficulty)
	if err != nil {
		t.Fatal(err)
	}
	return chal.Token, sol
}

func sampleJPEGWithEXIF(t *testing.T) []byte {
	t.Helper()
	img := image.NewRGBA(image.Rect(0, 0, 100, 100))
	img.Set(0, 0, color.RGBA{R: 255, A: 255})
	var buf bytes.Buffer
	_ = jpeg.Encode(&buf, img, &jpeg.Options{Quality: 85})
	raw := buf.Bytes()
	payload := []byte("Exif\x00\x00SECRET_EXIF_GPS")
	segLen := len(payload) + 2
	app1 := append([]byte{0xFF, 0xE1, byte(segLen >> 8), byte(segLen & 0xFF)}, payload...)
	out := append([]byte{}, raw[:2]...)
	out = append(out, app1...)
	out = append(out, raw[2:]...)
	return out
}

func (e *testEnv) createPost(t *testing.T, clientIP string, payload domain.CreatePostInput, imgBytes []byte) (int, map[string]any) {
	t.Helper()
	tok, sol := e.solveChallenge(t, clientIP)
	var body bytes.Buffer
	mw := multipart.NewWriter(&body)
	pb, _ := json.Marshal(payload)
	_ = mw.WriteField("payload", string(pb))
	if imgBytes != nil {
		fw, _ := mw.CreateFormFile("images", "photo.jpg")
		_, _ = fw.Write(imgBytes)
	}
	_ = mw.Close()

	req, _ := http.NewRequest("POST", e.ts.URL+"/api/v1/posts", &body)
	req.Header.Set("Content-Type", mw.FormDataContentType())
	req.Header.Set("X-PoW-Challenge", tok)
	req.Header.Set("X-PoW-Solution", sol)
	if clientIP != "" {
		req.Header.Set("X-Forwarded-For", clientIP)
	}
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	defer resp.Body.Close()
	var out map[string]any
	_ = json.NewDecoder(resp.Body).Decode(&out)
	return resp.StatusCode, out
}

func TestEndToEndFlowImagesModerationAndAdmin(t *testing.T) {
	env := newTestEnv(t)

	// 1. Meta check.
	metaResp, err := http.Get(env.ts.URL + "/api/v1/meta")
	if err != nil || metaResp.StatusCode != http.StatusOK {
		t.Fatalf("meta failed: %v %v", metaResp, err)
	}
	_ = metaResp.Body.Close()

	// 2. Create FOUND post with pickupLocation only and JPEG containing EXIF.
	code, created := env.createPost(t, "203.0.113.10", domain.CreatePostInput{
		Type:           domain.PostTypeFound,
		Campus:         domain.CampusTangdaowan,
		Category:       domain.CategoryCampusCard,
		Title:          "捡到校园卡一张",
		Description:    "卡套白色",
		Location:       "图书馆门口",
		PickupLocation: "图书馆二楼服务台",
	}, sampleJPEGWithEXIF(t))
	if code != http.StatusCreated {
		t.Fatalf("create failed %d: %+v", code, created)
	}
	postID := created["id"].(string)
	manageToken := created["manageToken"].(string)

	// 3. List hides contact; detail shows pickupLocation and image URLs.
	listResp, _ := http.Get(env.ts.URL + "/api/v1/posts?type=FOUND")
	var listBody struct {
		Items []map[string]any `json:"items"`
	}
	_ = json.NewDecoder(listResp.Body).Decode(&listBody)
	_ = listResp.Body.Close()
	if len(listBody.Items) != 1 {
		t.Fatalf("expected 1 post in list, got %d", len(listBody.Items))
	}
	if _, leaked := listBody.Items[0]["contact"]; leaked {
		t.Fatal("list must not include contact field")
	}

	detResp, _ := http.Get(env.ts.URL + "/api/v1/posts/" + postID)
	var detail store.PublicPostDetail
	_ = json.NewDecoder(detResp.Body).Decode(&detail)
	_ = detResp.Body.Close()
	if detail.PickupLocation != "图书馆二楼服务台" || len(detail.Images) != 1 {
		t.Fatalf("unexpected detail: %+v", detail)
	}

	// 4. Image serves without EXIF and with nosniff + CSP headers.
	imgResp, _ := http.Get(env.ts.URL + detail.Images[0].FullURL)
	imgBytes, _ := io.ReadAll(imgResp.Body)
	_ = imgResp.Body.Close()
	if imgResp.StatusCode != http.StatusOK || imgResp.Header.Get("X-Content-Type-Options") != "nosniff" {
		t.Fatalf("unexpected image response: %d %v", imgResp.StatusCode, imgResp.Header)
	}
	if imgResp.Header.Get("Cache-Control") != "no-store" || imgResp.Header.Get("Last-Modified") != "" {
		t.Fatalf("public UGC image must be no-store without Last-Modified, got cc=%q lm=%q",
			imgResp.Header.Get("Cache-Control"), imgResp.Header.Get("Last-Modified"))
	}
	if bytes.Contains(imgBytes, []byte("SECRET_EXIF_GPS")) || bytes.Contains(imgBytes, []byte{0xFF, 0xE1}) {
		t.Fatal("served image must not retain EXIF")
	}

	// 5. Wrong manage token returns 403.
	badDel, _ := http.NewRequest("DELETE", env.ts.URL+"/api/v1/posts/"+postID, nil)
	badDel.Header.Set("X-Manage-Token", "wrong")
	badDelResp, _ := http.DefaultClient.Do(badDel)
	_ = badDelResp.Body.Close()
	if badDelResp.StatusCode != http.StatusForbidden {
		t.Fatalf("expected 403 for wrong manageToken, got %d", badDelResp.StatusCode)
	}

	// 6. Three distinct reporters fold the post and hide its image (404).
	for i, ip := range []string{"203.0.113.21", "203.0.113.22", "203.0.113.23"} {
		tok, sol := env.solveChallenge(t, ip)
		req, _ := http.NewRequest("POST", env.ts.URL+"/api/v1/posts/"+postID+"/reports",
			strings.NewReader(`{"reasonCode":"SPAM","note":"test"}`))
		req.Header.Set("X-Forwarded-For", ip)
		req.Header.Set("X-PoW-Challenge", tok)
		req.Header.Set("X-PoW-Solution", sol)
		resp, err := http.DefaultClient.Do(req)
		if err != nil {
			t.Fatal(err)
		}
		var rr map[string]bool
		_ = json.NewDecoder(resp.Body).Decode(&rr)
		_ = resp.Body.Close()
		if resp.StatusCode != http.StatusOK || (i == 2 && !rr["folded"]) {
			t.Fatalf("report %d unexpected: %d %+v", i, resp.StatusCode, rr)
		}
	}
	foldedImgResp, _ := http.Get(env.ts.URL + detail.Images[0].FullURL)
	_ = foldedImgResp.Body.Close()
	if foldedImgResp.StatusCode != http.StatusNotFound {
		t.Fatalf("folded post image must return 404, got %d", foldedImgResp.StatusCode)
	}

	// 7. Admin login, CSRF check, restore, blocked word, and emergency modes.
	loginResp, _ := http.Post(env.ts.URL+"/admin/api/v1/login", "application/json",
		strings.NewReader(`{"username":"admin","password":"`+env.adminPwd+`"}`))
	var loginBody map[string]string
	_ = json.NewDecoder(loginResp.Body).Decode(&loginBody)
	_ = loginResp.Body.Close()
	if loginResp.StatusCode != http.StatusOK || loginBody["csrfToken"] == "" {
		t.Fatalf("admin login failed: %d %+v", loginResp.StatusCode, loginBody)
	}
	cookie := loginResp.Cookies()[0]
	csrf := loginBody["csrfToken"]

	// Missing CSRF rejected.
	noCSRF, _ := http.NewRequest("POST", env.ts.URL+"/admin/api/v1/posts/"+postID+"/action",
		strings.NewReader(`{"action":"RESTORE","reasonCode":"OK"}`))
	noCSRF.AddCookie(cookie)
	noCSRFResp, _ := http.DefaultClient.Do(noCSRF)
	_ = noCSRFResp.Body.Close()
	if noCSRFResp.StatusCode != http.StatusForbidden {
		t.Fatalf("expected 403 without CSRF, got %d", noCSRFResp.StatusCode)
	}

	// Restore succeeds with CSRF.
	restoreReq, _ := http.NewRequest("POST", env.ts.URL+"/admin/api/v1/posts/"+postID+"/action",
		strings.NewReader(`{"action":"RESTORE","reasonCode":"VERIFIED"}`))
	restoreReq.AddCookie(cookie)
	restoreReq.Header.Set("X-CSRF-Token", csrf)
	restoreResp, _ := http.DefaultClient.Do(restoreReq)
	_ = restoreResp.Body.Close()
	if restoreResp.StatusCode != http.StatusOK {
		t.Fatalf("restore failed: %d", restoreResp.StatusCode)
	}

	// Admin page itself serves HTML with strict CSP.
	adminPage, _ := http.Get(env.ts.URL + "/admin")
	_ = adminPage.Body.Close()
	if adminPage.StatusCode != http.StatusOK || !strings.Contains(adminPage.Header.Get("Content-Security-Policy"), "script-src 'self'") {
		t.Fatalf("unexpected admin page headers: %d %v", adminPage.StatusCode, adminPage.Header)
	}

	// Switch to TEXT_ONLY mode -> image upload rejected, text-only allowed.
	setMode := func(mode string) {
		body := `{"serviceMode":"` + mode + `","powDifficulty":8,"reportFoldThreshold":3,"maxPostsPerHour":60,"diskQuotaBytes":20971520,"imageModDailyCap":200,"imageModMonthlyCap":3000}`
		req, _ := http.NewRequest("PUT", env.ts.URL+"/admin/api/v1/settings", strings.NewReader(body))
		req.AddCookie(cookie)
		req.Header.Set("X-CSRF-Token", csrf)
		resp, _ := http.DefaultClient.Do(req)
		_ = resp.Body.Close()
		if resp.StatusCode != http.StatusOK {
			t.Fatalf("setMode %s failed: %d", mode, resp.StatusCode)
		}
	}
	setMode("TEXT_ONLY")
	c2, out2 := env.createPost(t, "203.0.113.30", domain.CreatePostInput{
		Type:     domain.PostTypeLost,
		Campus:   domain.CampusGuzhenkou,
		Category: domain.CategoryKeys,
		Title:    "丢了钥匙",
		Location: "食堂",
		Contact:  "vx1234",
	}, sampleJPEGWithEXIF(t))
	if c2 != http.StatusServiceUnavailable || out2["error"].(map[string]any)["code"] != domain.ErrImagesDisabled {
		t.Fatalf("expected IMAGES_DISABLED in TEXT_ONLY, got %d %+v", c2, out2)
	}

	setMode("READ_ONLY")
	chalRO, err := http.Get(env.ts.URL + "/api/v1/challenge")
	if err != nil {
		t.Fatal(err)
	}
	var chalROBody map[string]any
	_ = json.NewDecoder(chalRO.Body).Decode(&chalROBody)
	_ = chalRO.Body.Close()
	if chalRO.StatusCode != http.StatusServiceUnavailable || chalROBody["error"].(map[string]any)["code"] != domain.ErrServiceReadOnly {
		t.Fatalf("expected challenge SERVICE_READ_ONLY, got %d %+v", chalRO.StatusCode, chalROBody)
	}
	roPostResp, err := http.Post(env.ts.URL+"/api/v1/posts", "multipart/form-data; boundary=x", strings.NewReader("--x--\r\n"))
	if err != nil {
		t.Fatal(err)
	}
	var roPostBody map[string]any
	_ = json.NewDecoder(roPostResp.Body).Decode(&roPostBody)
	_ = roPostResp.Body.Close()
	if roPostResp.StatusCode != http.StatusServiceUnavailable || roPostBody["error"].(map[string]any)["code"] != domain.ErrServiceReadOnly {
		t.Fatalf("expected post SERVICE_READ_ONLY, got %d %+v", roPostResp.StatusCode, roPostBody)
	}

	// Switch to PRE_REVIEW_ALL -> post enters PENDING_REVIEW, hidden until admin approves.
	setMode("PRE_REVIEW_ALL")
	cPre, outPre := env.createPost(t, "203.0.113.32", domain.CreatePostInput{
		Type:     domain.PostTypeLost,
		Campus:   domain.CampusGuzhenkou,
		Category: domain.CategoryKeys,
		Title:    "先审测试钥匙",
		Location: "教学楼",
		Contact:  "vx1234",
	}, nil)
	if cPre != http.StatusCreated || outPre["status"] != string(domain.StatusPendingReview) {
		t.Fatalf("expected PENDING_REVIEW in PRE_REVIEW_ALL, got %d %+v", cPre, outPre)
	}
	preID := outPre["id"].(string)
	preDet, _ := http.Get(env.ts.URL + "/api/v1/posts/" + preID)
	_ = preDet.Body.Close()
	if preDet.StatusCode != http.StatusNotFound {
		t.Fatalf("pending post must not be public, got %d", preDet.StatusCode)
	}
	approveReq, _ := http.NewRequest("POST", env.ts.URL+"/admin/api/v1/posts/"+preID+"/action",
		strings.NewReader(`{"action":"APPROVE","reasonCode":"OK"}`))
	approveReq.AddCookie(cookie)
	approveReq.Header.Set("X-CSRF-Token", csrf)
	approveResp, _ := http.DefaultClient.Do(approveReq)
	_ = approveResp.Body.Close()
	if approveResp.StatusCode != http.StatusOK {
		t.Fatalf("approve failed: %d", approveResp.StatusCode)
	}
	preDetAfter, _ := http.Get(env.ts.URL + "/api/v1/posts/" + preID)
	_ = preDetAfter.Body.Close()
	if preDetAfter.StatusCode != http.StatusOK {
		t.Fatalf("approved post should be public, got %d", preDetAfter.StatusCode)
	}

	// Add blocked word via admin API -> hot-reloads and blocks post immediately.
	wordReq, _ := http.NewRequest("POST", env.ts.URL+"/admin/api/v1/blocked-words",
		strings.NewReader(`{"word":"代考","severity":"BLOCK","note":"spam"}`))
	wordReq.AddCookie(cookie)
	wordReq.Header.Set("X-CSRF-Token", csrf)
	wordResp, _ := http.DefaultClient.Do(wordReq)
	_ = wordResp.Body.Close()
	if wordResp.StatusCode != http.StatusCreated {
		t.Fatalf("add blocked word failed: %d", wordResp.StatusCode)
	}
	setMode("NORMAL")
	cBlk, outBlk := env.createPost(t, "203.0.113.33", domain.CreatePostInput{
		Type:     domain.PostTypeLost,
		Campus:   domain.CampusTangdaowan,
		Category: domain.CategoryOther,
		Title:    "专业代考联系我",
		Location: "操场",
		Contact:  "vx9999",
	}, sampleJPEGWithEXIF(t))
	if cBlk != http.StatusBadRequest || outBlk["error"].(map[string]any)["code"] != domain.ErrContentBlocked {
		t.Fatalf("expected CONTENT_BLOCKED, got %d %+v", cBlk, outBlk)
	}

	// Admin audit logs must not expose contact strings or post body.
	auditReq, _ := http.NewRequest("GET", env.ts.URL+"/admin/api/v1/audit-logs?limit=50", nil)
	auditReq.AddCookie(cookie)
	auditResp, _ := http.DefaultClient.Do(auditReq)
	auditBytes, _ := io.ReadAll(auditResp.Body)
	_ = auditResp.Body.Close()
	if strings.Contains(string(auditBytes), "vx1234") || strings.Contains(string(auditBytes), "vx9999") {
		t.Fatal("audit logs must not leak contact values")
	}

	// Owner deletes post -> removes image file from disk.
	setMode("NORMAL")
	delReq, _ := http.NewRequest("DELETE", env.ts.URL+"/api/v1/posts/"+postID, nil)
	delReq.Header.Set("X-Manage-Token", manageToken)
	delResp, _ := http.DefaultClient.Do(delReq)
	_ = delResp.Body.Close()
	if delResp.StatusCode != http.StatusOK {
		t.Fatalf("owner delete failed: %d", delResp.StatusCode)
	}
	if env.media.UsedBytes() != 0 {
		t.Fatalf("expected disk usage 0 after delete, got %d", env.media.UsedBytes())
	}

	// Admin brute force lockout after 5 bad attempts from same IP.
	for i := 0; i < 5; i++ {
		req, _ := http.NewRequest("POST", env.ts.URL+"/admin/api/v1/login",
			strings.NewReader(`{"username":"admin","password":"wrong"}`))
		req.Header.Set("X-Forwarded-For", "203.0.113.99")
		resp, _ := http.DefaultClient.Do(req)
		_ = resp.Body.Close()
		if resp.StatusCode != http.StatusUnauthorized {
			t.Fatalf("attempt %d expected 401, got %d", i, resp.StatusCode)
		}
	}
	lockedReq, _ := http.NewRequest("POST", env.ts.URL+"/admin/api/v1/login",
		strings.NewReader(`{"username":"admin","password":"`+env.adminPwd+`"}`))
	lockedReq.Header.Set("X-Forwarded-For", "203.0.113.99")
	lockedResp, _ := http.DefaultClient.Do(lockedReq)
	_ = lockedResp.Body.Close()
	if lockedResp.StatusCode != http.StatusTooManyRequests {
		t.Fatalf("expected 429 lockout, got %d", lockedResp.StatusCode)
	}

	// Ensure no leftover .tmp files exist.
	_ = filepath.WalkDir(filepath.Join(env.store.DBPath(), ".."), func(p string, d os.DirEntry, err error) error {
		if err == nil && !d.IsDir() && strings.HasSuffix(p, ".tmp") {
			t.Errorf("leftover temp file found: %s", p)
		}
		return nil
	})
}

func TestNaturalOccurredAtAndValidationDoesNotBurnWriteQuota(t *testing.T) {
	env := newTestEnv(t)
	clientIP := "203.0.113.77"

	// Three failed validation attempts must not exhaust the 3/hour write rate limit.
	for i := 0; i < 3; i++ {
		code, out := env.createPost(t, clientIP, domain.CreatePostInput{
			Type:     domain.PostTypeLost,
			Campus:   domain.CampusTangdaowan,
			Category: domain.CategoryKeys,
			Title:    "丢",
			Location: "操场",
			Contact:  "vx1234",
		}, nil)
		if code != http.StatusBadRequest || out["error"].(map[string]any)["code"] != domain.ErrValidationFailed {
			t.Fatalf("attempt %d expected 400 VALIDATION_FAILED, got %d %+v", i, code, out)
		}
	}

	// A valid post with natural Chinese occurredAt text must still succeed with 201.
	code, created := env.createPost(t, clientIP, domain.CreatePostInput{
		Type:       domain.PostTypeLost,
		Campus:     domain.CampusTangdaowan,
		Category:   domain.CategoryKeys,
		Title:      "丢失一串钥匙",
		Location:   "南教 101",
		Contact:    "vx1234",
		OccurredAt: "今天上午 10 点",
	}, nil)
	if code != http.StatusCreated {
		t.Fatalf("expected 201 after validation errors, got %d %+v", code, created)
	}
}
