package authclient

import (
	"context"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync"
	"sync/atomic"
	"testing"
	"time"

	"github.com/dlam12138/UPCPocket/services/common/hubauth"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/domain"
)

func TestHTTPVerifierCacheInvalidateAndFailClosed(t *testing.T) {
	secret := strings.Repeat("k", 40)
	now := time.Unix(1_700_000_000, 0)
	var calls atomic.Int32
	var status atomic.Int32
	status.Store(http.StatusOK)

	hv := hubauth.NewVerifier(secret, 64<<10)
	hv.SetClock(func() time.Time { return now })

	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if _, err := hv.VerifyRequest(r); err != nil {
			w.WriteHeader(http.StatusUnauthorized)
			return
		}
		calls.Add(1)
		if code := int(status.Load()); code != http.StatusOK {
			w.WriteHeader(code)
			return
		}
		var req struct {
			Token string `json:"token"`
		}
		_ = json.NewDecoder(r.Body).Decode(&req)
		if req.Token == "good" {
			_ = json.NewEncoder(w).Encode(map[string]any{
				"active": true,
				"user":   CommunityUser{ID: "u1", Nickname: "学生", Status: domain.UserStatusActive, AccountKind: domain.AccountKindStudent},
			})
			return
		}
		_ = json.NewEncoder(w).Encode(map[string]any{"active": false})
	}))
	defer srv.Close()

	v := NewHTTPVerifier(srv.URL+"/internal/auth/v1/introspect", secret, 15*time.Second, 2*time.Second)
	v.SetClock(func() time.Time { return now })

	u, active, err := v.Introspect(context.Background(), "good")
	if err != nil || !active || u.ID != "u1" || calls.Load() != 1 {
		t.Fatalf("first introspect unexpected: u=%+v active=%v err=%v calls=%d", u, active, err, calls.Load())
	}
	// Second call within TTL hits cache.
	if _, active, err = v.Introspect(context.Background(), "good"); err != nil || !active || calls.Load() != 1 {
		t.Fatalf("expected cache hit, calls=%d err=%v", calls.Load(), err)
	}
	// InvalidateUser forces re-check.
	v.InvalidateUser("u1")
	if _, active, err = v.Introspect(context.Background(), "good"); err != nil || !active || calls.Load() != 2 {
		t.Fatalf("expected cache miss after invalidate, calls=%d err=%v", calls.Load(), err)
	}
	// Inactive token is not cached.
	if _, active, err = v.Introspect(context.Background(), "bad"); err != nil || active {
		t.Fatalf("expected inactive, active=%v err=%v", active, err)
	}
	// Upstream failure fails closed.
	v.InvalidateUser("u1")
	status.Store(http.StatusInternalServerError)
	if _, _, err = v.Introspect(context.Background(), "good"); !errors.Is(err, ErrAuthUnavailable) {
		t.Fatalf("expected ErrAuthUnavailable, got %v", err)
	}
}

func TestHTTPVerifierInvalidateTokenHashAndInFlightRace(t *testing.T) {
	secret := strings.Repeat("r", 40)
	now := time.Unix(1_700_000_000, 0)
	var calls atomic.Int32
	var gateMu sync.Mutex
	var gateToken string
	var enteredCh chan struct{}
	var blockCh chan struct{}
	setGate := func(tok string) (chan struct{}, chan struct{}) {
		gateMu.Lock()
		defer gateMu.Unlock()
		gateToken = tok
		enteredCh = make(chan struct{})
		blockCh = make(chan struct{})
		return enteredCh, blockCh
	}

	hv := hubauth.NewVerifier(secret, 64<<10)
	hv.SetClock(func() time.Time { return now })

	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if _, err := hv.VerifyRequest(r); err != nil {
			w.WriteHeader(http.StatusUnauthorized)
			return
		}
		calls.Add(1)
		var req struct {
			Token string `json:"token"`
		}
		_ = json.NewDecoder(r.Body).Decode(&req)
		gateMu.Lock()
		var ent, blk chan struct{}
		if gateToken != "" && req.Token == gateToken {
			ent, blk = enteredCh, blockCh
			gateToken = ""
		}
		gateMu.Unlock()
		if ent != nil {
			close(ent)
			<-blk
		}
		uid := "u1"
		if req.Token == "tok-b" {
			uid = "u2"
		}
		_ = json.NewEncoder(w).Encode(map[string]any{
			"active": true,
			"user":   CommunityUser{ID: uid, Nickname: "学生", Status: domain.UserStatusActive, AccountKind: domain.AccountKindStudent},
		})
	}))
	defer srv.Close()

	v := NewHTTPVerifier(srv.URL+"/internal/auth/v1/introspect", secret, 15*time.Second, 2*time.Second)
	v.SetClock(func() time.Time { return now })

	// 1. InvalidateTokenHash evicts only targeted token hash.
	if _, active, err := v.Introspect(context.Background(), "tok-a"); err != nil || !active {
		t.Fatalf("tok-a failed: active=%v err=%v", active, err)
	}
	if _, active, err := v.Introspect(context.Background(), "tok-b"); err != nil || !active {
		t.Fatalf("tok-b failed: active=%v err=%v", active, err)
	}
	callsBefore := calls.Load()
	sumA := sha256.Sum256([]byte("tok-a"))
	v.InvalidateTokenHash(hex.EncodeToString(sumA[:]))
	if _, active, err := v.Introspect(context.Background(), "tok-b"); err != nil || !active || calls.Load() != callsBefore {
		t.Fatalf("tok-b must remain cached, callsBefore=%d calls=%d err=%v", callsBefore, calls.Load(), err)
	}
	if _, active, err := v.Introspect(context.Background(), "tok-a"); err != nil || !active || calls.Load() != callsBefore+1 {
		t.Fatalf("tok-a must re-check after InvalidateTokenHash, callsBefore=%d calls=%d err=%v", callsBefore, calls.Load(), err)
	}

	// 2. In-flight Introspect invalidated by token hash must return active=false and not pollute cache.
	type result struct {
		active bool
		err    error
	}
	ent1, blk1 := setGate("race-tok")
	resCh := make(chan result, 1)
	go func() {
		_, active, err := v.Introspect(context.Background(), "race-tok")
		resCh <- result{active: active, err: err}
	}()
	<-ent1
	sumRace := sha256.Sum256([]byte("race-tok"))
	v.InvalidateTokenHash(hex.EncodeToString(sumRace[:]))
	close(blk1)
	res := <-resCh
	if res.err != nil || res.active {
		t.Fatalf("in-flight token revoked during introspect must return active=false, got %+v", res)
	}

	// Subsequent call must hit upstream instead of serving stale cached entry.
	callsAfterRace := calls.Load()
	if _, _, err := v.Introspect(context.Background(), "race-tok"); err != nil || calls.Load() != callsAfterRace+1 {
		t.Fatalf("expected cache miss after in-flight token revocation, before=%d after=%d err=%v", callsAfterRace, calls.Load(), err)
	}

	// 3. In-flight Introspect invalidated by userID (and unrelated user invalidation must not reject).
	ent2, blk2 := setGate("race-user-tok")
	resUserCh := make(chan result, 1)
	go func() {
		_, active, err := v.Introspect(context.Background(), "race-user-tok")
		resUserCh <- result{active: active, err: err}
	}()
	<-ent2
	v.InvalidateUser("other-user")
	v.InvalidateUser("u1")
	close(blk2)
	resUser := <-resUserCh
	if resUser.err != nil || resUser.active {
		t.Fatalf("in-flight user revoked during introspect must return active=false, got %+v", resUser)
	}

	ent3, blk3 := setGate("race-user-tok")
	resUnrelatedCh := make(chan result, 1)
	go func() {
		_, active, err := v.Introspect(context.Background(), "race-user-tok")
		resUnrelatedCh <- result{active: active, err: err}
	}()
	<-ent3
	v.InvalidateUser("unrelated-user")
	close(blk3)
	resUnrelated := <-resUnrelatedCh
	if resUnrelated.err != nil || !resUnrelated.active {
		t.Fatalf("unrelated user invalidation must not reject active user, got %+v", resUnrelated)
	}
}
