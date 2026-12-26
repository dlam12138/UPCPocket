package hubauth

import (
	"bytes"
	"errors"
	"io"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"

	"github.com/dlam12138/UPCPocket/services/common/hubcontract"
)

const testSecret = "0123456789abcdef0123456789abcdef0123456789abcdef"

func TestSignAndVerifyRoundTrip(t *testing.T) {
	now := time.Unix(1798280000, 0)
	v := NewVerifier(testSecret, 1024)
	v.SetClock(func() time.Time { return now })

	// GET with query string
	getReq := httptest.NewRequest(http.MethodGet, "http://127.0.0.1:8080/admin/api/v1/posts?status=PENDING_REVIEW&limit=30", nil)
	getReq.RemoteAddr = "127.0.0.1:54321"
	claims := Claims{Actor: "alice", Role: hubcontract.RoleMember, Scope: hubcontract.ScopeModerator}
	if err := SignRequest(getReq, nil, testSecret, claims, now); err != nil {
		t.Fatalf("SignRequest GET: %v", err)
	}
	got, err := v.VerifyRequest(getReq)
	if err != nil {
		t.Fatalf("VerifyRequest GET: %v", err)
	}
	if got != claims {
		t.Fatalf("got claims %+v, want %+v", got, claims)
	}

	// POST with JSON body and IPv6 loopback
	payload := []byte(`{"action":"APPROVE"}`)
	postReq := httptest.NewRequest(http.MethodPost, "http://[::1]:8081/admin/api/v1/reviews/abc/action", bytes.NewReader(payload))
	postReq.RemoteAddr = "[::1]:54322"
	superClaims := Claims{Actor: "root-admin", Role: hubcontract.RoleSuperAdmin, Scope: hubcontract.ScopeModuleAdmin}
	if err := SignRequest(postReq, payload, testSecret, superClaims, now); err != nil {
		t.Fatalf("SignRequest POST: %v", err)
	}
	if _, err := v.VerifyRequest(postReq); err != nil {
		t.Fatalf("VerifyRequest POST: %v", err)
	}
	restored, err := io.ReadAll(postReq.Body)
	if err != nil || !bytes.Equal(restored, payload) {
		t.Fatalf("body not restored: %q err=%v", restored, err)
	}
}

func TestVerifyRejectsSecurityViolations(t *testing.T) {
	now := time.Unix(1798280000, 0)
	v := NewVerifier(testSecret, 64)
	v.SetClock(func() time.Time { return now })
	claims := Claims{Actor: "alice", Role: hubcontract.RoleMember, Scope: hubcontract.ScopeViewer}

	t.Run("non-loopback", func(t *testing.T) {
		req := httptest.NewRequest(http.MethodGet, "http://127.0.0.1:8080/admin/api/v1/overview", nil)
		req.RemoteAddr = "10.0.0.5:12345"
		_ = SignRequest(req, nil, testSecret, claims, now)
		if _, err := v.VerifyRequest(req); !errors.Is(err, ErrNonLoopback) {
			t.Fatalf("want ErrNonLoopback, got %v", err)
		}
	})

	t.Run("body tampered", func(t *testing.T) {
		req := httptest.NewRequest(http.MethodPost, "http://127.0.0.1:8080/admin/api/v1/x", strings.NewReader(`{"a":1}`))
		req.RemoteAddr = "127.0.0.1:12345"
		_ = SignRequest(req, []byte(`{"a":2}`), testSecret, claims, now)
		if _, err := v.VerifyRequest(req); !errors.Is(err, ErrBadSignature) {
			t.Fatalf("want ErrBadSignature, got %v", err)
		}
	})

	t.Run("expired timestamp", func(t *testing.T) {
		req := httptest.NewRequest(http.MethodGet, "http://127.0.0.1:8080/admin/api/v1/overview", nil)
		req.RemoteAddr = "127.0.0.1:12345"
		_ = SignRequest(req, nil, testSecret, claims, now.Add(-61*time.Second))
		if _, err := v.VerifyRequest(req); !errors.Is(err, ErrExpired) {
			t.Fatalf("want ErrExpired, got %v", err)
		}
	})

	t.Run("nonce replay", func(t *testing.T) {
		req1 := httptest.NewRequest(http.MethodGet, "http://127.0.0.1:8080/admin/api/v1/overview", nil)
		req1.RemoteAddr = "127.0.0.1:12345"
		_ = SignRequest(req1, nil, testSecret, claims, now)
		if _, err := v.VerifyRequest(req1); err != nil {
			t.Fatalf("first verify failed: %v", err)
		}
		req2 := req1.Clone(req1.Context())
		req2.RemoteAddr = "127.0.0.1:12345"
		if _, err := v.VerifyRequest(req2); !errors.Is(err, ErrReplay) {
			t.Fatalf("want ErrReplay, got %v", err)
		}
	})

	t.Run("body too large", func(t *testing.T) {
		big := bytes.Repeat([]byte("a"), 65)
		req := httptest.NewRequest(http.MethodPost, "http://127.0.0.1:8080/admin/api/v1/x", bytes.NewReader(big))
		req.RemoteAddr = "127.0.0.1:12345"
		_ = SignRequest(req, big, testSecret, claims, now)
		if _, err := v.VerifyRequest(req); !errors.Is(err, ErrBodyTooLarge) {
			t.Fatalf("want ErrBodyTooLarge, got %v", err)
		}
	})

	t.Run("invalid actor and scope", func(t *testing.T) {
		req := httptest.NewRequest(http.MethodGet, "http://127.0.0.1:8080/admin/api/v1/overview", nil)
		req.RemoteAddr = "127.0.0.1:12345"
		req.Header.Set(HeaderActor, "bad actor!")
		req.Header.Set(HeaderRole, hubcontract.RoleMember)
		req.Header.Set(HeaderScope, hubcontract.ScopeNone)
		req.Header.Set(HeaderTimestamp, "1798280000")
		req.Header.Set(HeaderNonce, "0123456789abcdef0123456789abcdef")
		req.Header.Set(HeaderSignature, strings.Repeat("a", 64))
		if _, err := v.VerifyRequest(req); !errors.Is(err, ErrInvalidHeaders) {
			t.Fatalf("want ErrInvalidHeaders, got %v", err)
		}
	})
}

func TestScopeAllowsMatrix(t *testing.T) {
	if hubcontract.ScopeAllows(hubcontract.ScopeNone, hubcontract.ScopeViewer) {
		t.Fatal("NONE must not allow VIEWER")
	}
	if hubcontract.ScopeAllows(hubcontract.ScopeViewer, hubcontract.ScopeNone) {
		t.Fatal("NONE required must fail closed")
	}
	if !hubcontract.ScopeAllows(hubcontract.ScopeModerator, hubcontract.ScopeViewer) {
		t.Fatal("MODERATOR must allow VIEWER")
	}
	if hubcontract.ScopeAllows(hubcontract.ScopeModerator, hubcontract.ScopeModuleAdmin) {
		t.Fatal("MODERATOR must not allow MODULE_ADMIN")
	}
	if !hubcontract.ScopeAllows(hubcontract.ScopeModuleAdmin, hubcontract.ScopeModuleAdmin) {
		t.Fatal("MODULE_ADMIN must allow MODULE_ADMIN")
	}
}
