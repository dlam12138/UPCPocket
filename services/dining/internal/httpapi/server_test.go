package httpapi

import (
	"bytes"
	"context"
	"encoding/json"
	"image"
	"image/color"
	"image/png"
	"io"
	"mime/multipart"
	"net/http"
	"net/http/httptest"
	"path/filepath"
	"strings"
	"testing"
	"time"

	"github.com/dlam12138/UPCPocket/services/dining"
	"github.com/dlam12138/UPCPocket/services/dining/internal/config"
	"github.com/dlam12138/UPCPocket/services/dining/internal/domain"
	"github.com/dlam12138/UPCPocket/services/dining/internal/mailer"
	"github.com/dlam12138/UPCPocket/services/dining/internal/media"
	"github.com/dlam12138/UPCPocket/services/dining/internal/moderation"
	"github.com/dlam12138/UPCPocket/services/dining/internal/security"
	"github.com/dlam12138/UPCPocket/services/dining/internal/store"
)

type testEnv struct {
	srv      *Server
	handler  http.Handler
	st       *store.Store
	mailer   *mailer.NoopMailer
	lastCode string
	now      time.Time
}

func newTestEnv(t *testing.T) *testEnv {
	t.Helper()
	tmp := t.TempDir()
	adminHash, err := security.HashPassword("AdminPass#2026")
	if err != nil {
		t.Fatalf("hash admin pw: %v", err)
	}
	cfg := config.Config{
		AppEnv:               "test",
		ListenAddr:           "127.0.0.1:0",
		DataDir:              tmp,
		IPHashSecret:         strings.Repeat("1", 32),
		EmailHashSecret:      strings.Repeat("2", 32),
		OTPHashSecret:        strings.Repeat("3", 32),
		PoWSigningSecret:     strings.Repeat("4", 32),
		AdminUsername:        "admin",
		AdminPasswordHash:    adminHash,
		AdminCookieSecure:    false,
		AdminSessionIdleTTL:  time.Hour,
		AdminSessionMaxTTL:   2 * time.Hour,
		AllowedEmailDomains:  []string{"s.upc.edu.cn", "upc.edu.cn"},
		OTPTTL:               10 * time.Minute,
		OTPMaxAttempts:       5,
		UserSessionTTL:       24 * time.Hour,
		UserMaxSessions:      5,
		MailerProvider:       "noop",
		SMTPDailyCap:         300,
		MaxImagesPerReview:   3,
		MaxImageUploadBytes:  5 * 1024 * 1024,
		MaxRequestBodyBytes:  18 * 1024 * 1024,
		MaxImageEdgePx:       6000,
		MaxImagePixels:       25_000_000,
		FullImageMaxEdgePx:   1440,
		ThumbImageMaxEdgePx:  360,
		MaxConcurrentDecodes: 2,
		CatalogDiskQuota:     64 * 1024 * 1024,
		ReviewDiskQuota:      64 * 1024 * 1024,
		ModerationProvider:   "noop",
		ImageModDailyCap:     100,
		ImageModMonthlyCap:   1000,
	}

	st, err := store.Open(filepath.Join(tmp, "dining.db"))
	if err != nil {
		t.Fatalf("open store: %v", err)
	}
	t.Cleanup(func() { _ = st.Close() })

	// Lower PoW difficulty in test DB for fast execution.
	st.UpdateSettings(context.Background(), store.SystemSettings{
		ServiceMode:         domain.ServiceModeNormal,
		PoWDifficulty:       8,
		SMTPDailyCap:        300,
		ReportFoldThreshold: 3,
		ImageModDailyCap:    100,
		ImageModMonthlyCap:  1000,
	}, 1_700_000_000)

	catMedia, err := media.NewProcessor(media.Options{
		RootDir: filepath.Join(tmp, "catalog-photos"), DiskQuotaBytes: cfg.CatalogDiskQuota,
	})
	if err != nil {
		t.Fatalf("cat media: %v", err)
	}
	revMedia, err := media.NewProcessor(media.Options{
		RootDir: filepath.Join(tmp, "review-images"), DiskQuotaBytes: cfg.ReviewDiskQuota,
	})
	if err != nil {
		t.Fatalf("rev media: %v", err)
	}

	env := &testEnv{st: st, mailer: &mailer.NoopMailer{}, now: time.Unix(1_700_000_000, 0)}
	env.mailer.OnSend = func(_ string, _ domain.OTPPurpose, code string) {
		env.lastCode = code
	}

	gm := mailer.NewGuardedMailer(env.mailer, st, nil)
	srv := NewServer(ServerDeps{
		Config:        cfg,
		Store:         st,
		CatalogMedia:  catMedia,
		ReviewMedia:   revMedia,
		TextMatcher:   moderation.NewTextMatcher(),
		ImageMod:      moderation.NewGuardedImageModerator(moderation.NoopModerator{}, st, nil),
		Mailer:        gm,
		AdminFS:       dining.AdminFS,
		IPHasher:      security.NewIPHasher(cfg.IPHashSecret),
		EmailHasher:   security.NewEmailHasher(cfg.EmailHashSecret),
		OTPHasher:     security.NewOTPHasher(cfg.OTPHashSecret),
		PoW:           security.NewPoWManager(cfg.PoWSigningSecret, 2*time.Minute),
		RateLimiter:   security.NewRateLimiter(1024),
		AdminGuard:    security.NewLoginGuard(5, 15*time.Minute),
		AdminSessions: security.NewSessionStore(cfg.AdminSessionIdleTTL, cfg.AdminSessionMaxTTL),
	})
	srv.SetClock(func() time.Time { return env.now })
	env.srv = srv
	env.handler = srv.Handler()

	// Seed one stall + cover photo.
	coverRaw := makePNG(120, 90)
	coverProc, err := catMedia.ProcessUpload(context.Background(), coverRaw, false)
	if err != nil {
		t.Fatalf("process cover: %v", err)
	}
	coverRel, err := catMedia.SaveSingle(coverProc)
	if err != nil {
		t.Fatalf("save cover: %v", err)
	}
	err = st.ImportCatalogSeed(context.Background(), store.SeedBundle{
		SchemaVersion: 1,
		Campuses:      []store.CampusRecord{{ID: "TANGDAOWAN", Name: "唐岛湾校区", SortOrder: 1, Enabled: true}},
		Canteens:      []store.CanteenRecord{{ID: "zhushan", CampusID: "TANGDAOWAN", Name: "珠山餐厅", SortOrder: 1, Enabled: true}},
		Floors:        []store.FloorRecord{{ID: "zhushan-2f", CanteenID: "zhushan", Code: "2F", Title: "2F", TopType: "self", Layout: json.RawMessage(`{"sections":[]}`), SortOrder: 1, Enabled: true}},
		Stalls: []store.SeedStall{{
			ID: "zhushan-2-1", FloorID: "zhushan-2f", SectionID: "2f-main", Code: "2-1",
			ShortName: "小碗菜", FullName: "拾味小碗菜", Zone: "北侧", Category: "RICE", Status: "OPEN",
			SpanHint: "normal", RefPrice: 13, Summary: "现炒", SortOrder: 1,
			Dishes: []store.DishRecord{{Name: "口水鸡", PriceText: "¥6", SortOrder: 1}},
		}},
	}, map[string]store.CatalogPhotoRecord{
		"zhushan-2-1": {
			ID: coverProc.ID, SHA256: coverProc.SHA256, Width: coverProc.Width, Height: coverProc.Height,
			SizeBytes: int64(len(coverProc.FullBytes)), StorageRelPath: coverRel, CreatedAt: env.now.Unix(),
		},
	}, env.now.Unix())
	if err != nil {
		t.Fatalf("seed catalog: %v", err)
	}
	return env
}

func makePNG(w, h int) []byte {
	img := image.NewRGBA(image.Rect(0, 0, w, h))
	for y := 0; y < h; y++ {
		for x := 0; x < w; x++ {
			img.Set(x, y, color.RGBA{R: 200, G: 120, B: 80, A: 255})
		}
	}
	var buf bytes.Buffer
	_ = png.Encode(&buf, img)
	return buf.Bytes()
}

func (e *testEnv) doJSON(method, path, body, token string, headers map[string]string) *httptest.ResponseRecorder {
	req := httptest.NewRequest(method, path, strings.NewReader(body))
	req.RemoteAddr = "198.51.100.10:50000"
	if body != "" {
		req.Header.Set("Content-Type", "application/json")
	}
	if token != "" {
		req.Header.Set("Authorization", "Bearer "+token)
	}
	for k, v := range headers {
		req.Header.Set(k, v)
	}
	rec := httptest.NewRecorder()
	e.handler.ServeHTTP(rec, req)
	return rec
}

func (e *testEnv) registerUser(t *testing.T, email, nickname, remoteIP string) string {
	t.Helper()
	chRec := e.doJSON(http.MethodGet, "/api/v1/challenge", "", "", nil)
	if chRec.Code != http.StatusOK {
		t.Fatalf("challenge failed: %d %s", chRec.Code, chRec.Body.String())
	}
	var ch security.PoWChallenge
	_ = json.Unmarshal(chRec.Body.Bytes(), &ch)
	sol, err := security.Solve(ch.Token, ch.Difficulty)
	if err != nil {
		t.Fatalf("solve pow: %v", err)
	}
	e.lastCode = ""
	req := httptest.NewRequest(http.MethodPost, "/api/v1/auth/send-code",
		strings.NewReader(`{"email":"`+email+`","purpose":"REGISTER"}`))
	req.RemoteAddr = remoteIP + ":40000"
	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("X-PoW-Token", ch.Token)
	req.Header.Set("X-PoW-Solution", sol)
	rec := httptest.NewRecorder()
	e.handler.ServeHTTP(rec, req)
	if rec.Code != http.StatusOK || e.lastCode == "" {
		t.Fatalf("send-code failed: %d %s", rec.Code, rec.Body.String())
	}

	regBody := `{"email":"` + email + `","code":"` + e.lastCode + `","nickname":"` + nickname + `","password":"SafePass#2026","deviceLabel":"test"}`
	req2 := httptest.NewRequest(http.MethodPost, "/api/v1/auth/register", strings.NewReader(regBody))
	req2.RemoteAddr = remoteIP + ":40000"
	req2.Header.Set("Content-Type", "application/json")
	rec2 := httptest.NewRecorder()
	e.handler.ServeHTTP(rec2, req2)
	if rec2.Code != http.StatusCreated {
		t.Fatalf("register failed: %d %s", rec2.Code, rec2.Body.String())
	}
	var resp struct {
		Token string `json:"token"`
	}
	_ = json.Unmarshal(rec2.Body.Bytes(), &resp)
	return resp.Token
}

func TestEndToEndCatalogAuthReviewsModerationAndAdmin(t *testing.T) {
	env := newTestEnv(t)

	// 1. Catalog ETag & 304 + cover photo headers + zero mock ratings.
	catRec := env.doJSON(http.MethodGet, "/api/v1/catalog", "", "", nil)
	if catRec.Code != http.StatusOK {
		t.Fatalf("catalog status %d", catRec.Code)
	}
	etag := catRec.Header().Get("ETag")
	if etag == "" {
		t.Fatal("missing catalog ETag")
	}
	cat304 := env.doJSON(http.MethodGet, "/api/v1/catalog", "", "", map[string]string{"If-None-Match": etag})
	if cat304.Code != http.StatusNotModified {
		t.Fatalf("expected 304, got %d", cat304.Code)
	}
	var snap store.CatalogSnapshot
	_ = json.Unmarshal(catRec.Body.Bytes(), &snap)
	if len(snap.Stalls) != 1 || snap.Stalls[0].ReviewCount != 0 || snap.Stalls[0].AvgScore != nil {
		t.Fatalf("unexpected initial stall: %+v", snap.Stalls)
	}
	photoRec := env.doJSON(http.MethodGet, snap.Stalls[0].CoverPhotoURL, "", "", nil)
	if photoRec.Code != http.StatusOK ||
		photoRec.Header().Get("Content-Security-Policy") != "default-src 'none'" ||
		photoRec.Header().Get("Cache-Control") != "public, max-age=86400" {
		t.Fatalf("unexpected cover photo response: %d csp=%q cc=%q",
			photoRec.Code, photoRec.Header().Get("Content-Security-Policy"), photoRec.Header().Get("Cache-Control"))
	}

	// 2. Register with school email OTP, reject non-UPC email, verify /me leaks no email.
	tok1 := env.registerUser(t, "alice@s.upc.edu.cn", "珠山小甲", "198.51.100.11")
	tok2 := env.registerUser(t, "bob@upc.edu.cn", "珠山小乙", "198.51.100.12")
	tok3 := env.registerUser(t, "carol@s.upc.edu.cn", "珠山小丙", "198.51.100.13")

	meRec := env.doJSON(http.MethodGet, "/api/v1/auth/me", "", tok1, nil)
	if meRec.Code != http.StatusOK || strings.Contains(meRec.Body.String(), "alice") || strings.Contains(meRec.Body.String(), "email") {
		t.Fatalf("me endpoint leaked email or failed: %d %s", meRec.Code, meRec.Body.String())
	}

	// Reject non-school domain.
	chRec := env.doJSON(http.MethodGet, "/api/v1/challenge", "", "", nil)
	var ch security.PoWChallenge
	_ = json.Unmarshal(chRec.Body.Bytes(), &ch)
	sol, _ := security.Solve(ch.Token, ch.Difficulty)
	badDom := env.doJSON(http.MethodPost, "/api/v1/auth/send-code",
		`{"email":"x@gmail.com","purpose":"REGISTER"}`, "",
		map[string]string{"X-PoW-Token": ch.Token, "X-PoW-Solution": sol})
	if badDom.Code != http.StatusBadRequest || !strings.Contains(badDom.Body.String(), domain.ErrCodeEmailDomainNotAllowed) {
		t.Fatalf("expected domain rejected, got %d %s", badDom.Code, badDom.Body.String())
	}

	// 3. Create review with image atomically (multipart/form-data).
	var mbuf bytes.Buffer
	mw := multipart.NewWriter(&mbuf)
	_ = mw.WriteField("payload", `{"tasteScore":5,"valueScore":4,"speedScore":3,"content":"糖醋里脊非常香，份量也很足。","spentYuan":13.5,"recommendedDish":"糖醋里脊"}`)
	fw, _ := mw.CreateFormFile("images", "dish.png")
	_, _ = fw.Write(makePNG(320, 240))
	_ = mw.Close()

	req := httptest.NewRequest(http.MethodPost, "/api/v1/stalls/zhushan-2-1/reviews", &mbuf)
	req.RemoteAddr = "198.51.100.11:40001"
	req.Header.Set("Authorization", "Bearer "+tok1)
	req.Header.Set("Content-Type", mw.FormDataContentType())
	revRec := httptest.NewRecorder()
	env.handler.ServeHTTP(revRec, req)
	if revRec.Code != http.StatusCreated {
		t.Fatalf("create review failed: %d %s", revRec.Code, revRec.Body.String())
	}
	var created struct {
		Review       store.ReviewRecord `json:"review"`
		StallSummary store.StallSummary `json:"stallSummary"`
	}
	_ = json.Unmarshal(revRec.Body.Bytes(), &created)
	if len(created.Review.Images) != 1 || created.StallSummary.ReviewCount != 1 {
		t.Fatalf("unexpected created review: %+v %+v", created.Review, created.StallSummary)
	}
	imgURL := created.Review.Images[0].ThumbURL
	imgRec := env.doJSON(http.MethodGet, imgURL, "", "", nil)
	if imgRec.Code != http.StatusOK || imgRec.Header().Get("Cache-Control") != "no-store" {
		t.Fatalf("expected published review thumb 200 with Cache-Control: no-store, got %d cc=%q",
			imgRec.Code, imgRec.Header().Get("Cache-Control"))
	}

	// 4. Like and favorite.
	likeRec := env.doJSON(http.MethodPost, "/api/v1/reviews/"+created.Review.ID+"/like", "", tok2, nil)
	if likeRec.Code != http.StatusOK || !strings.Contains(likeRec.Body.String(), `"likeCount":1`) {
		t.Fatalf("like failed: %d %s", likeRec.Code, likeRec.Body.String())
	}
	favRec := env.doJSON(http.MethodPut, "/api/v1/me/favorites/zhushan-2-1", "", tok2, nil)
	if favRec.Code != http.StatusOK {
		t.Fatalf("favorite failed: %d", favRec.Code)
	}

	// 5. Three distinct users/IPs report -> auto-folds -> review image returns 404 -> stall avg resets.
	for i, tk := range []string{tok1, tok2, tok3} {
		r := httptest.NewRequest(http.MethodPost, "/api/v1/reviews/"+created.Review.ID+"/reports", strings.NewReader(`{"reasonCode":"SPAM"}`))
		r.RemoteAddr = "198.51.100." + string(rune('1'+i)) + "9:40000"
		r.Header.Set("Authorization", "Bearer "+tk)
		r.Header.Set("Content-Type", "application/json")
		rr := httptest.NewRecorder()
		env.handler.ServeHTTP(rr, r)
		if rr.Code != http.StatusOK {
			t.Fatalf("report %d failed: %d %s", i+1, rr.Code, rr.Body.String())
		}
	}
	hiddenImg := env.doJSON(http.MethodGet, imgURL, "", "", nil)
	if hiddenImg.Code != http.StatusNotFound {
		t.Fatalf("folded review image must return 404, got %d", hiddenImg.Code)
	}

	// 6. Admin login, asset serving, overview, restore review, switch READ_ONLY, ban user (zero email leak).
	adminPage := env.doJSON(http.MethodGet, "/admin", "", "", nil)
	if adminPage.Code != http.StatusOK || adminPage.Header().Get("X-Frame-Options") != "DENY" {
		t.Fatalf("admin page check failed: %d", adminPage.Code)
	}
	loginRec := env.doJSON(http.MethodPost, "/admin/api/v1/login", `{"username":"admin","password":"AdminPass#2026"}`, "", nil)
	if loginRec.Code != http.StatusOK {
		t.Fatalf("admin login failed: %d %s", loginRec.Code, loginRec.Body.String())
	}
	cookies := loginRec.Result().Cookies()
	var loginResp struct {
		CSRFToken string `json:"csrfToken"`
	}
	_ = json.Unmarshal(loginRec.Body.Bytes(), &loginResp)

	adminReq := func(method, path, body string) *httptest.ResponseRecorder {
		r := httptest.NewRequest(method, path, strings.NewReader(body))
		r.RemoteAddr = "198.51.100.10:50000"
		for _, c := range cookies {
			r.AddCookie(c)
		}
		if method != http.MethodGet {
			r.Header.Set("X-CSRF-Token", loginResp.CSRFToken)
			r.Header.Set("Content-Type", "application/json")
		}
		rr := httptest.NewRecorder()
		env.handler.ServeHTTP(rr, r)
		return rr
	}

	usersRec := adminReq(http.MethodGet, "/admin/api/v1/users", "")
	if usersRec.Code != http.StatusOK || strings.Contains(usersRec.Body.String(), "email") || strings.Contains(usersRec.Body.String(), "upc.edu.cn") {
		t.Fatalf("admin users leaked email: %d %s", usersRec.Code, usersRec.Body.String())
	}
	restoreRec := adminReq(http.MethodPost, "/admin/api/v1/reviews/"+created.Review.ID+"/action", `{"action":"RESTORE"}`)
	if restoreRec.Code != http.StatusOK {
		t.Fatalf("admin restore failed: %d %s", restoreRec.Code, restoreRec.Body.String())
	}
	if rec := env.doJSON(http.MethodGet, imgURL, "", "", nil); rec.Code != http.StatusOK {
		t.Fatalf("restored review image should be 200, got %d", rec.Code)
	}

	// Switch to READ_ONLY emergency mode and verify mutations are blocked.
	roRec := adminReq(http.MethodPut, "/admin/api/v1/settings",
		`{"serviceMode":"READ_ONLY","powDifficulty":8,"smtpDailyCap":300,"reportFoldThreshold":3,"imageModDailyCap":100,"imageModMonthlyCap":1000}`)
	if roRec.Code != http.StatusOK {
		t.Fatalf("switch READ_ONLY failed: %d %s", roRec.Code, roRec.Body.String())
	}
	blocked := env.doJSON(http.MethodPost, "/api/v1/auth/send-code", `{"email":"z@s.upc.edu.cn","purpose":"REGISTER"}`, "", nil)
	if blocked.Code != http.StatusServiceUnavailable {
		t.Fatalf("READ_ONLY should block send-code with 503, got %d", blocked.Code)
	}
	_ = io.Discard
}
