package security

import (
	"bytes"
	"strings"
	"testing"
)

func TestTOTPEncryptVerifyReplayAndRecovery(t *testing.T) {
	key, err := DeriveTOTPKey("master-secret-0123456789abcdef0123456789")
	if err != nil {
		t.Fatalf("derive key: %v", err)
	}
	raw, b32, err := GenerateTOTPSecret()
	if err != nil {
		t.Fatalf("gen secret: %v", err)
	}
	enc, err := EncryptTOTPSecret(key, raw)
	if err != nil {
		t.Fatalf("encrypt: %v", err)
	}
	dec, err := DecryptTOTPSecret(key, enc)
	if err != nil || !bytes.Equal(raw, dec) {
		t.Fatalf("decrypt mismatch: err=%v", err)
	}
	uri := BuildOtpAuthURI("UPC Pocket Admin", "alice", b32)
	if !strings.HasPrefix(uri, "otpauth://totp/") || !strings.Contains(uri, "secret="+b32) {
		t.Fatalf("unexpected otpauth uri: %s", uri)
	}

	now := int64(1_700_000_010)
	step := now / TOTPPeriodSec
	code := ComputeTOTP(raw, step)
	matched, ok := VerifyTOTP(raw, code, now, 0)
	if !ok || matched != step {
		t.Fatalf("expected valid totp at step %d, got matched=%d ok=%v", step, matched, ok)
	}
	// Replay of same or earlier step must fail.
	if _, ok := VerifyTOTP(raw, code, now, matched); ok {
		t.Fatal("expected replayed totp step rejected")
	}
	// Adjacent window (+1 step skew) accepted.
	nextCode := ComputeTOTP(raw, step+1)
	if m2, ok := VerifyTOTP(raw, nextCode, now, matched); !ok || m2 != step+1 {
		t.Fatalf("expected adjacent step accepted, got m2=%d ok=%v", m2, ok)
	}

	plain, hashes, err := GenerateRecoveryCodes(8)
	if err != nil || len(plain) != 8 || len(hashes) != 8 {
		t.Fatalf("recovery codes gen failed: %v", err)
	}
	// Case-insensitive and hyphen-optional consume.
	rem, ok := ConsumeRecoveryCode(strings.ToLower(strings.ReplaceAll(plain[0], "-", "")), hashes)
	if !ok || len(rem) != 7 {
		t.Fatalf("expected recovery code consumed, ok=%v len=%d", ok, len(rem))
	}
	// Reuse fails.
	if _, ok := ConsumeRecoveryCode(plain[0], rem); ok {
		t.Fatal("expected recovery code reuse rejected")
	}
}
