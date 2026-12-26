package security

import (
	"testing"
	"time"
)

func TestPasswordHashAndPolicy(t *testing.T) {
	if err := ValidatePasswordPolicy("short1"); err == nil {
		t.Fatal("expected short password rejection")
	}
	if err := ValidatePasswordPolicy("onlylowercaseletters"); err == nil {
		t.Fatal("expected single-class password rejection")
	}
	pw, err := GenerateInitialPassword()
	if err != nil {
		t.Fatalf("GenerateInitialPassword: %v", err)
	}
	if err := ValidatePasswordPolicy(pw); err != nil {
		t.Fatalf("generated password failed policy: %v", err)
	}
	hash, err := HashPassword(pw)
	if err != nil {
		t.Fatalf("HashPassword: %v", err)
	}
	if !VerifyPassword(pw, hash) {
		t.Fatal("VerifyPassword failed on valid password")
	}
	if VerifyPassword(pw+"x", hash) {
		t.Fatal("VerifyPassword accepted wrong password")
	}
}

func TestLoginGuardLockout(t *testing.T) {
	now := time.Unix(1798280000, 0)
	g := NewLoginGuard(3, 5*time.Minute)
	g.SetClock(func() time.Time { return now })

	g.RecordFailure("k1")
	g.RecordFailure("k1")
	if ok, _ := g.Check("k1"); !ok {
		t.Fatal("should not lock before threshold")
	}
	g.RecordFailure("k1")
	if ok, retry := g.Check("k1"); ok || retry <= 0 {
		t.Fatalf("expected lockout, ok=%v retry=%v", ok, retry)
	}
	now = now.Add(6 * time.Minute)
	if ok, _ := g.Check("k1"); !ok {
		t.Fatal("expected unlock after cooldown")
	}
}
