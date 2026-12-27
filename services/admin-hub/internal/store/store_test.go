package store

import (
	"context"
	"errors"
	"path/filepath"
	"testing"

	"github.com/dlam12138/UPCPocket/services/admin-hub/internal/security"
	"github.com/dlam12138/UPCPocket/services/common/hubcontract"
)

func TestStoreSuperAdminProtectionAndSessions(t *testing.T) {
	ctx := context.Background()
	st, err := Open(ctx, filepath.Join(t.TempDir(), "hub.db"))
	if err != nil {
		t.Fatal(err)
	}
	defer func() { _ = st.Close() }()

	now := int64(1798280000)
	root, pw, created, err := st.EnsureSuperAdmin(ctx, "admin", "主管理员", now)
	if err != nil || !created || pw == "" {
		t.Fatalf("EnsureSuperAdmin failed: created=%v err=%v", created, err)
	}
	// Idempotent second bootstrap does nothing
	if _, _, created2, err := st.EnsureSuperAdmin(ctx, "admin2", "副", now); err != nil || created2 {
		t.Fatalf("second bootstrap should be no-op: created=%v err=%v", created2, err)
	}

	// Cannot disable or demote last active SUPER_ADMIN
	disabled := StatusDisabled
	if _, err := st.UpdateAdmin(ctx, root.ID, AdminUpdate{Status: &disabled}, "admin", now); !errors.Is(err, ErrLastSuperAdmin) {
		t.Fatalf("want ErrLastSuperAdmin on disable, got %v", err)
	}
	member := hubcontract.RoleMember
	if _, err := st.UpdateAdmin(ctx, root.ID, AdminUpdate{GlobalRole: &member}, "admin", now); !errors.Is(err, ErrLastSuperAdmin) {
		t.Fatalf("want ErrLastSuperAdmin on demote, got %v", err)
	}

	// Create a member moderator and verify session revocation on disable
	modHash, _ := security.HashPassword("StrongPass#2026")
	mod, err := st.CreateAdmin(ctx, "alice", "协管", modHash, hubcontract.RoleMember, "admin", map[string]string{
		"dining": hubcontract.ScopeModerator,
	}, now)
	if err != nil {
		t.Fatalf("CreateAdmin: %v", err)
	}
	token, _, err := st.CreateSession(ctx, mod.ID, "iphash", now, 3600)
	if err != nil {
		t.Fatalf("CreateSession: %v", err)
	}
	sess, err := st.VerifySession(ctx, token, now+10, 600)
	if err != nil || sess.User.Grants["dining"] != hubcontract.ScopeModerator {
		t.Fatalf("VerifySession failed: %v %+v", err, sess)
	}
	// Idle timeout revokes session
	if _, err := st.VerifySession(ctx, token, now+700, 600); !errors.Is(err, ErrNotFound) {
		t.Fatalf("expected idle expiry, got %v", err)
	}

	// Disabling user revokes fresh session immediately
	token2, _, _ := st.CreateSession(ctx, mod.ID, "iphash", now, 3600)
	if _, err := st.UpdateAdmin(ctx, mod.ID, AdminUpdate{Status: &disabled}, "admin", now+5); err != nil {
		t.Fatalf("disable mod failed: %v", err)
	}
	if _, err := st.VerifySession(ctx, token2, now+10, 600); !errors.Is(err, ErrNotFound) {
		t.Fatalf("disabled user session must be revoked, got %v", err)
	}
}

func TestStoreTOTPLifecycleAndAtomicReplayGuard(t *testing.T) {
	ctx := context.Background()
	st, err := Open(ctx, filepath.Join(t.TempDir(), "hub-totp.db"))
	if err != nil {
		t.Fatal(err)
	}
	defer func() { _ = st.Close() }()

	now := int64(1798280000)
	root, _, _, err := st.EnsureSuperAdmin(ctx, "admin", "主管理员", now)
	if err != nil {
		t.Fatal(err)
	}
	if err := st.SetPendingTOTPSecret(ctx, root.ID, "v1:pending", now); err != nil {
		t.Fatal(err)
	}
	if err := st.EnableTOTP(ctx, root.ID, "v1:sealed", `["hash1"]`, 50, now+1); err != nil {
		t.Fatal(err)
	}
	got, err := st.GetAdminByUsername(ctx, "admin")
	if err != nil || !got.TotpEnabled || got.TotpSecretEnc != "v1:sealed" || got.TotpLastStep != 50 {
		t.Fatalf("unexpected enabled totp state: %+v err=%v", got, err)
	}
	// Atomic replay protection: same or older step rejected.
	if ok, err := st.RecordTOTPStep(ctx, root.ID, 50, now+2); err != nil || ok {
		t.Fatalf("expected step 50 replay rejected, ok=%v err=%v", ok, err)
	}
	if ok, err := st.RecordTOTPStep(ctx, root.ID, 51, now+3); err != nil || !ok {
		t.Fatalf("expected step 51 accepted, ok=%v err=%v", ok, err)
	}
	// Reset clears TOTP and revokes sessions.
	tok, _, _ := st.CreateSession(ctx, root.ID, "iphash", now+4, 3600)
	if err := st.ResetAdminTOTPByUsername(ctx, "admin", now+5); err != nil {
		t.Fatal(err)
	}
	if _, err := st.VerifySession(ctx, tok, now+6, 600); !errors.Is(err, ErrNotFound) {
		t.Fatalf("expected session revoked on totp reset, got %v", err)
	}
	after, _ := st.GetAdminByID(ctx, root.ID)
	if after.TotpEnabled || after.TotpSecretEnc != "" || after.TotpLastStep != 0 {
		t.Fatalf("expected cleared totp after reset, got %+v", after)
	}
}
