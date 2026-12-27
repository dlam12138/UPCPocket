package authclient

import (
	"context"
	"encoding/json"
	"errors"
	"net/http"
	"net/http/httptest"
	"strings"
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
