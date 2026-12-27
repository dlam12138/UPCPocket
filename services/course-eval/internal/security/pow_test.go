package security

import (
	"errors"
	"testing"
	"time"
)

func TestPoWIssueVerifyReplayAndExpiry(t *testing.T) {
	now := time.Unix(1_700_000_000, 0)
	mgr := NewPoWManager("test-secret-0123456789abcdef0123456789", 120*time.Second)
	mgr.SetClock(func() time.Time { return now })

	ch := mgr.Issue(10)
	if ch.Difficulty != 10 || ch.Token == "" {
		t.Fatalf("unexpected challenge: %+v", ch)
	}
	sol, err := Solve(ch.Token, ch.Difficulty)
	if err != nil {
		t.Fatalf("solve failed: %v", err)
	}
	if err := mgr.VerifyAndConsume(ch.Token, "wrong", 10); !errors.Is(err, ErrPoWInvalid) {
		t.Fatalf("expected invalid solution error, got %v", err)
	}
	if err := mgr.VerifyAndConsume(ch.Token, sol, 10); err != nil {
		t.Fatalf("expected valid PoW, got %v", err)
	}
	// Replay rejected.
	if err := mgr.VerifyAndConsume(ch.Token, sol, 10); !errors.Is(err, ErrPoWInvalid) {
		t.Fatalf("expected replay rejection, got %v", err)
	}
	// Expiry rejected.
	ch2 := mgr.Issue(10)
	sol2, _ := Solve(ch2.Token, ch2.Difficulty)
	now = now.Add(121 * time.Second)
	if err := mgr.VerifyAndConsume(ch2.Token, sol2, 10); !errors.Is(err, ErrPoWExpired) {
		t.Fatalf("expected expiry error, got %v", err)
	}
}
