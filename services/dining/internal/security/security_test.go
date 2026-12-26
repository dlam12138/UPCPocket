package security

import (
	"net/http"
	"net/netip"
	"testing"
	"time"
)

func TestEmailAndOTPHashers(t *testing.T) {
	eh := NewEmailHasher("email-secret-key-at-least-32-bytes!!")
	h1 := eh.HashEmail("student@s.upc.edu.cn")
	h2 := eh.HashEmail("student@s.upc.edu.cn")
	if h1 != h2 || len(h1) != 64 {
		t.Fatalf("unexpected email hash: %q", h1)
	}
	if h1 == "student@s.upc.edu.cn" {
		t.Fatal("email hash leaked plaintext")
	}

	oh := NewOTPHasher("otp-secret-key-at-least-32-bytes-ok!")
	code := GenerateOTP6()
	if len(code) != 6 {
		t.Fatalf("expected 6-digit otp, got %q", code)
	}
	digest := oh.HashOTP(h1, "REGISTER", code)
	if !oh.VerifyOTP(h1, "REGISTER", code, digest) {
		t.Fatal("expected otp verify true")
	}
	if oh.VerifyOTP(h1, "RESET_PASSWORD", code, digest) {
		t.Fatal("expected cross-purpose otp verify false")
	}
}

func TestPasswordHashAndVerify(t *testing.T) {
	hash, err := HashUserPassword("DiningPass#2026")
	if err != nil {
		t.Fatalf("hash error: %v", err)
	}
	if !VerifyPassword("DiningPass#2026", hash) {
		t.Fatal("expected valid password to verify")
	}
	if VerifyPassword("WrongPass#2026", hash) {
		t.Fatal("expected wrong password to fail")
	}
	DummyVerifyUserPassword("any-password")
}

func TestPoWSingleUseAndExpiry(t *testing.T) {
	now := time.Unix(1_700_000_000, 0)
	mgr := NewPoWManager("pow-secret-key-at-least-32-bytes-ok!", 60*time.Second)
	mgr.SetClock(func() time.Time { return now })

	ch := mgr.Issue(8)
	sol, err := Solve(ch.Token, ch.Difficulty)
	if err != nil {
		t.Fatalf("solve failed: %v", err)
	}
	if err := mgr.VerifyAndConsume(ch.Token, sol, 8); err != nil {
		t.Fatalf("first verify failed: %v", err)
	}
	if err := mgr.VerifyAndConsume(ch.Token, sol, 8); err != ErrPoWInvalid {
		t.Fatalf("expected replay rejected, got %v", err)
	}

	ch2 := mgr.Issue(8)
	sol2, _ := Solve(ch2.Token, ch2.Difficulty)
	now = now.Add(61 * time.Second)
	if err := mgr.VerifyAndConsume(ch2.Token, sol2, 8); err != ErrPoWExpired {
		t.Fatalf("expected expired error, got %v", err)
	}
}

func TestExtractClientIPAndRateLimiter(t *testing.T) {
	trusted := []netip.Prefix{netip.MustParsePrefix("127.0.0.1/32")}
	req, _ := http.NewRequest(http.MethodGet, "/", nil)
	req.RemoteAddr = "127.0.0.1:43210"
	req.Header.Set("X-Forwarded-For", "1.2.3.4, 203.0.113.9")
	if got := ExtractClientIP(req, trusted).String(); got != "203.0.113.9" {
		t.Fatalf("got %q, want 203.0.113.9", got)
	}

	req2, _ := http.NewRequest(http.MethodGet, "/", nil)
	req2.RemoteAddr = "198.51.100.7:1234"
	req2.Header.Set("X-Forwarded-For", "1.2.3.4")
	if got := ExtractClientIP(req2, trusted).String(); got != "198.51.100.7" {
		t.Fatalf("untrusted remote should ignore XFF, got %q", got)
	}

	rl := NewRateLimiter(128)
	rule := Rule{Name: "test", Limit: 2, Window: time.Minute}
	if ok, _ := rl.Allow(rule, "k1"); !ok {
		t.Fatal("first should allow")
	}
	if ok, _ := rl.Allow(rule, "k1"); !ok {
		t.Fatal("second should allow")
	}
	if ok, wait := rl.Allow(rule, "k1"); ok || wait <= 0 {
		t.Fatalf("third should block with wait>0, got ok=%v wait=%v", ok, wait)
	}
}
