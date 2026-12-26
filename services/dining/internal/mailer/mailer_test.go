package mailer

import (
	"context"
	"errors"
	"path/filepath"
	"strings"
	"testing"
	"time"

	"github.com/dlam12138/UPCPocket/services/dining/internal/domain"
	"github.com/dlam12138/UPCPocket/services/dining/internal/store"
)

func TestGuardedMailerDailyCapAndAlert(t *testing.T) {
	ctx := context.Background()
	st, err := store.Open(filepath.Join(t.TempDir(), "dining.db"))
	if err != nil {
		t.Fatalf("open store: %v", err)
	}
	defer func() { _ = st.Close() }()

	var alerts []string
	inner := &NoopMailer{}
	gm := NewGuardedMailer(inner, st, func(key, _, _ string) {
		alerts = append(alerts, key)
	})
	gm.SetClock(func() time.Time { return time.Date(2026, 12, 26, 10, 0, 0, 0, time.UTC) })

	for i := 0; i < 5; i++ {
		if err := gm.SendOTP(ctx, "stu@s.upc.edu.cn", domain.OTPPurposeRegister, "123456", 10, 5); err != nil {
			t.Fatalf("send %d failed: %v", i+1, err)
		}
	}
	if err := gm.SendOTP(ctx, "stu@s.upc.edu.cn", domain.OTPPurposeRegister, "123456", 10, 5); !errors.Is(err, ErrSMTPQuotaExceeded) {
		t.Fatalf("expected ErrSMTPQuotaExceeded, got %v", err)
	}
	if inner.SentCnt != 5 {
		t.Fatalf("sent count = %d, want 5", inner.SentCnt)
	}
	if len(alerts) < 2 {
		t.Fatalf("expected 80%% and 100%% alerts, got %v", alerts)
	}
}

func TestBuildOTPMessageHeaderInjectionGuard(t *testing.T) {
	sm := &SMTPMailer{Host: "smtp.example.com", Port: 465, TLSMode: "implicit", From: "noreply@upcpocket.cn"}
	if err := sm.SendOTP(context.Background(), "bad\r\nBcc:evil@example.com", domain.OTPPurposeRegister, "123456", 10); !errors.Is(err, ErrSMTPUnavailable) {
		t.Fatalf("expected CRLF recipient rejected, got %v", err)
	}
	msg := buildOTPMessage("noreply@upcpocket.cn", "stu@s.upc.edu.cn", domain.OTPPurposeResetPassword, "654321", 10)
	if !strings.Contains(msg, "654321") || !strings.Contains(msg, "CAS") {
		t.Fatalf("unexpected OTP email body: %s", msg)
	}
}
