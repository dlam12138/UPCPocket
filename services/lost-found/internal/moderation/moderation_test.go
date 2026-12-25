package moderation

import (
	"context"
	"net/http"
	"net/http/httptest"
	"net/url"
	"path/filepath"
	"sync/atomic"
	"testing"
	"time"

	"github.com/dlam12138/UPCPocket/services/lost-found/internal/domain"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/store"
)

func TestTextMatcherNormalizationAndHotReload(t *testing.T) {
	m := NewTextMatcher()
	m.Replace([]store.BlockedWord{
		{WordNormalized: "办证", Severity: domain.WordSeverityBlock},
		{WordNormalized: "兼职", Severity: domain.WordSeverityReview},
	})

	if got := m.Check("高薪兼 职日结"); got != TextReview {
		t.Fatalf("expected TextReview for spaced keyword, got %s", got)
	}
	if got := m.Check("代办\u200b·证，联系vx"); got != TextBlock {
		t.Fatalf("expected TextBlock for zero-width/punct obfuscation, got %s", got)
	}
	if got := m.Check("丢了一张校园卡"); got != TextPass {
		t.Fatalf("expected TextPass, got %s", got)
	}

	m.Replace([]store.BlockedWord{
		{WordNormalized: "ＡＢＣ", Severity: domain.WordSeverityBlock},
	})
	if got := m.Check("a-b-c"); got != TextBlock {
		t.Fatalf("expected full-width/lowercase normalization match, got %s", got)
	}
}

func TestGuardedImageModeratorCacheQuotaAndTencentMock(t *testing.T) {
	st, err := store.Open(filepath.Join(t.TempDir(), "test.db"))
	if err != nil {
		t.Fatal(err)
	}
	defer st.Close()

	// noop path never consumes quota or calls upstream.
	noop := NewGuardedImageModerator(NoopModerator{}, st, nil)
	if res := noop.Evaluate(context.Background(), []byte("x"), "sha-noop", 1, 1); res.Decision != ImagePass || res.Provider != "noop" {
		t.Fatalf("unexpected noop result: %+v", res)
	}

	var calls atomic.Int32
	mockServer := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		calls.Add(1)
		if r.Header.Get("X-TC-Action") != "ImageModeration" {
			t.Errorf("unexpected action header: %s", r.Header.Get("X-TC-Action"))
		}
		if r.Header.Get("Authorization") == "" {
			t.Errorf("missing TC3 Authorization header")
		}
		switch r.Header.Get("X-Test-Mode") {
		default:
			_, _ = w.Write([]byte(`{"Response":{"Suggestion":"Pass","Label":"Normal"}}`))
		}
	}))
	defer mockServer.Close()

	parsed, _ := url.Parse(mockServer.URL)
	tencent := &TencentIMSModerator{
		SecretID:  "AKIDtest",
		SecretKey: "SECRETtest",
		Endpoint:  parsed.Host,
		Scheme:    parsed.Scheme,
		Client:    mockServer.Client(),
	}

	alerts := 0
	guarded := NewGuardedImageModerator(tencent, st, func(_, _, _ string) { alerts++ })
	now := time.Date(2026, 12, 25, 12, 0, 0, 0, time.UTC)
	guarded.SetClock(func() time.Time { return now })

	// First call invokes upstream and consumes 1 daily quota.
	r1 := guarded.Evaluate(context.Background(), []byte("img1"), "sha1", 1, 10)
	if r1.Decision != ImagePass || calls.Load() != 1 {
		t.Fatalf("expected Pass with 1 call, got %+v calls=%d", r1, calls.Load())
	}

	// Second call with identical SHA hits cache (no second upstream call, no extra quota).
	r2 := guarded.Evaluate(context.Background(), []byte("img1"), "sha1", 1, 10)
	if r2.Decision != ImagePass || calls.Load() != 1 {
		t.Fatalf("expected cache hit with 1 total call, got %+v calls=%d", r2, calls.Load())
	}

	// Third call with a new image exceeds dailyCap=1 and degrades cleanly to REVIEW + alert.
	r3 := guarded.Evaluate(context.Background(), []byte("img2"), "sha2", 1, 10)
	if r3.Decision != ImageReview || r3.Label != "QUOTA_EXCEEDED" || alerts != 1 || calls.Load() != 1 {
		t.Fatalf("expected quota downgrade to REVIEW, got %+v alerts=%d calls=%d", r3, alerts, calls.Load())
	}

	// Aliyun placeholder fails closed to REVIEW via guarded wrapper.
	aliyun := NewGuardedImageModerator(AliyunGreenModerator{Configured: true}, st, nil)
	r4 := aliyun.Evaluate(context.Background(), []byte("img3"), "sha3", 10, 100)
	if r4.Decision != ImageReview {
		t.Fatalf("expected aliyun placeholder to degrade to REVIEW, got %+v", r4)
	}
}
