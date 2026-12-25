package security

import (
	"net/http/httptest"
	"net/netip"
	"testing"
	"time"
)

func TestManageTokenLifecycle(t *testing.T) {
	tok := GenerateManageToken()
	hash := HashManageToken(tok)
	if !VerifyManageToken(tok, hash) {
		t.Fatal("expected valid token verification")
	}
	if VerifyManageToken(tok+"x", hash) {
		t.Fatal("expected tampered token to fail")
	}
	if VerifyManageToken("", hash) {
		t.Fatal("expected empty token to fail")
	}
}

func TestExtractClientIPAndSpoofing(t *testing.T) {
	trusted := []netip.Prefix{netip.MustParsePrefix("127.0.0.1/32")}

	// Untrusted peer cannot spoof X-Forwarded-For.
	r1 := httptest.NewRequest("GET", "/", nil)
	r1.RemoteAddr = "198.51.100.10:54321"
	r1.Header.Set("X-Forwarded-For", "203.0.113.99")
	if got := ExtractClientIP(r1, trusted).String(); got != "198.51.100.10" {
		t.Fatalf("expected peer IP 198.51.100.10, got %s", got)
	}

	// Trusted proxy walks right-to-left skipping trusted hops.
	r2 := httptest.NewRequest("GET", "/", nil)
	r2.RemoteAddr = "127.0.0.1:12345"
	r2.Header.Set("X-Forwarded-For", "203.0.113.5, 198.51.100.42, 127.0.0.1")
	if got := ExtractClientIP(r2, trusted).String(); got != "198.51.100.42" {
		t.Fatalf("expected 198.51.100.42, got %s", got)
	}

	hasher := NewIPHasher("0123456789abcdef0123456789abcdef")
	a := netip.MustParseAddr("198.51.100.1")
	b := netip.MustParseAddr("198.51.100.250")
	if hasher.HashIP(a) == hasher.HashIP(b) {
		t.Fatal("distinct IPs must have distinct hashes")
	}
	if hasher.HashSubnet(a) != hasher.HashSubnet(b) {
		t.Fatal("same /24 must share subnet hash")
	}
}

func TestPoWChallengeVerifyAndReplay(t *testing.T) {
	now := time.Unix(1_700_000_000, 0)
	mgr := NewPoWManager("0123456789abcdef0123456789abcdef", 120*time.Second)
	mgr.SetClock(func() time.Time { return now })

	chal := mgr.Issue(10)
	sol, err := Solve(chal.Token, chal.Difficulty)
	if err != nil {
		t.Fatalf("solve failed: %v", err)
	}

	// Lower minimum requirement rejected when challenge difficulty < required.
	if err := mgr.VerifyAndConsume(chal.Token, sol, 12); err != ErrPoWInvalid {
		t.Fatalf("expected ErrPoWInvalid for low difficulty, got %v", err)
	}

	// Tampered signature rejected.
	if err := mgr.VerifyAndConsume(chal.Token+"a", sol, 10); err != ErrPoWInvalid {
		t.Fatalf("expected ErrPoWInvalid for tampered token, got %v", err)
	}

	// Valid consumption succeeds once.
	if err := mgr.VerifyAndConsume(chal.Token, sol, 10); err != nil {
		t.Fatalf("expected valid pow, got %v", err)
	}

	// Replay rejected.
	if err := mgr.VerifyAndConsume(chal.Token, sol, 10); err != ErrPoWInvalid {
		t.Fatalf("expected ErrPoWInvalid on replay, got %v", err)
	}

	// Expired challenge rejected.
	chal2 := mgr.Issue(10)
	sol2, _ := Solve(chal2.Token, chal2.Difficulty)
	now = now.Add(121 * time.Second)
	if err := mgr.VerifyAndConsume(chal2.Token, sol2, 10); err != ErrPoWExpired {
		t.Fatalf("expected ErrPoWExpired, got %v", err)
	}
}

func TestRateLimiterAndLoginGuard(t *testing.T) {
	now := time.Unix(1_700_000_000, 0)
	lim := NewRateLimiter(128)
	lim.SetClock(func() time.Time { return now })
	rule := Rule{Name: "test", Limit: 2, Window: time.Minute}

	if ok, _ := lim.Allow(rule, "ip1"); !ok {
		t.Fatal("first request should pass")
	}
	if ok, _ := lim.Allow(rule, "ip1"); !ok {
		t.Fatal("second request should pass")
	}
	if ok, retry := lim.Allow(rule, "ip1"); ok || retry <= 0 {
		t.Fatalf("third request should be limited, ok=%v retry=%v", ok, retry)
	}
	now = now.Add(35 * time.Second)
	if ok, _ := lim.Allow(rule, "ip1"); !ok {
		t.Fatal("token should refill after 35s")
	}

	guard := NewLoginGuard(5, 15*time.Minute)
	guard.SetClock(func() time.Time { return now })
	for i := 0; i < 4; i++ {
		guard.RecordFailure("src")
		if ok, _ := guard.Check("src"); !ok {
			t.Fatalf("should not lock before 5th failure (i=%d)", i)
		}
	}
	guard.RecordFailure("src")
	if ok, retry := guard.Check("src"); ok || retry <= 0 {
		t.Fatalf("expected lockout after 5 failures, ok=%v retry=%v", ok, retry)
	}
	now = now.Add(16 * time.Minute)
	if ok, _ := guard.Check("src"); !ok {
		t.Fatal("expected unlock after cooldown")
	}
}

func TestAdminPasswordAndSessions(t *testing.T) {
	hash, err := HashPassword("SuperStrong!2026")
	if err != nil {
		t.Fatalf("hash password failed: %v", err)
	}
	if !VerifyPassword("SuperStrong!2026", hash) {
		t.Fatal("expected matching password to verify")
	}
	if VerifyPassword("wrong-password", hash) {
		t.Fatal("expected wrong password to fail")
	}

	now := time.Unix(1_700_000_000, 0)
	sessions := NewSessionStore(2*time.Hour, 12*time.Hour)
	sessions.SetClock(func() time.Time { return now })
	sess := sessions.Create("admin")

	got, ok := sessions.Get(sess.ID)
	if !ok || !sessions.VerifyCSRF(got, sess.CSRFToken) {
		t.Fatal("expected active session with valid CSRF")
	}
	if sessions.VerifyCSRF(got, "bad-csrf") {
		t.Fatal("expected bad CSRF to fail")
	}

	now = now.Add(3 * time.Hour)
	if _, ok := sessions.Get(sess.ID); ok {
		t.Fatal("expected session to expire after idle TTL")
	}
}
