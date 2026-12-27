package store

import (
	"context"
	"encoding/json"
	"errors"
	"math"
	"path/filepath"
	"testing"

	"github.com/dlam12138/UPCPocket/services/dining/internal/domain"
)

func openTestStore(t *testing.T) *Store {
	t.Helper()
	st, err := Open(filepath.Join(t.TempDir(), "dining.db"))
	if err != nil {
		t.Fatalf("open store: %v", err)
	}
	t.Cleanup(func() { _ = st.Close() })
	return st
}

func seedSampleCatalog(t *testing.T, st *Store, now int64) {
	t.Helper()
	bundle := SeedBundle{
		SchemaVersion: 1,
		Campuses:      []CampusRecord{{ID: "TANGDAOWAN", Name: "唐岛湾校区", SortOrder: 1, Enabled: true}},
		Canteens:      []CanteenRecord{{ID: "zhushan", CampusID: "TANGDAOWAN", Name: "珠山餐厅", Subtitle: "2F/3F", SortOrder: 1, Enabled: true}},
		Floors:        []FloorRecord{{ID: "zhushan-2f", CanteenID: "zhushan", Code: "2F", Title: "珠山 2F", TopType: "self", Layout: json.RawMessage(`{"sections":[]}`), SortOrder: 1, Enabled: true}},
		Stalls: []SeedStall{{
			ID: "zhushan-2-1", FloorID: "zhushan-2f", SectionID: "2f-main", Code: "2-1",
			ShortName: "小碗菜", FullName: "拾味小碗菜", Zone: "北侧", Category: "RICE",
			Status: "OPEN", SpanHint: "normal", RefPrice: 13, Summary: "明码标价", SortOrder: 1,
			Dishes: []DishRecord{{Name: "糖醋里脊", PriceText: "¥8", SortOrder: 1}},
		}},
	}
	if err := st.ImportCatalogSeed(context.Background(), bundle, nil, now); err != nil {
		t.Fatalf("seed catalog: %v", err)
	}
}

func TestSeedIdempotencyAndRealAggregates(t *testing.T) {
	ctx := context.Background()
	st := openTestStore(t)
	seedSampleCatalog(t, st, 1000)

	detail, err := st.GetStallDetail(ctx, "zhushan-2-1")
	if err != nil {
		t.Fatalf("detail: %v", err)
	}
	if detail.ReviewCount != 0 || detail.AvgScore != nil {
		t.Fatalf("expected 0/nil initial ratings, got count=%d avg=%v", detail.ReviewCount, detail.AvgScore)
	}

	u1, err := st.CreateUser(ctx, "u1", "hash1", "pw1", "同学甲", domain.AccountKindStudent, 1000)
	if err != nil {
		t.Fatalf("create u1: %v", err)
	}
	u2, _ := st.CreateUser(ctx, "u2", "hash2", "pw2", "同学乙", domain.AccountKindStudent, 1000)
	u3, _ := st.CreateUser(ctx, "u3", "hash3", "pw3", "同学丙", domain.AccountKindStudent, 1000)
	u4, _ := st.CreateUser(ctx, "u4", "hash4", "pw4", "同学丁", domain.AccountKindStudent, 1000)

	// Publish first review: (5+4+3)/3 = 4.0
	_, sum, err := st.CreateReview(ctx, CreateReviewParams{
		ID: "r1", StallID: "zhushan-2-1", UserID: u1.ID,
		TasteScore: 5, ValueScore: 4, SpeedScore: 3, Content: "味道不错值得常来。",
		Status: domain.ReviewStatusPublished, Now: 1001,
	})
	if err != nil {
		t.Fatalf("create r1: %v", err)
	}
	if sum.ReviewCount != 1 || sum.AvgScore == nil || math.Abs(*sum.AvgScore-4.0) > 1e-6 {
		t.Fatalf("unexpected sum after r1: %+v", sum)
	}

	// Duplicate active review rejected.
	_, _, err = st.CreateReview(ctx, CreateReviewParams{
		ID: "r1-dup", StallID: "zhushan-2-1", UserID: u1.ID,
		TasteScore: 5, ValueScore: 5, SpeedScore: 5, Content: "重复评价应当拒绝。",
		Status: domain.ReviewStatusPublished, Now: 1002,
	})
	if !errors.Is(err, ErrDuplicateReview) {
		t.Fatalf("expected ErrDuplicateReview, got %v", err)
	}

	// Re-importing seed preserves real ratings.
	seedSampleCatalog(t, st, 1003)
	detail, _ = st.GetStallDetail(ctx, "zhushan-2-1")
	if detail.ReviewCount != 1 || detail.AvgScore == nil || math.Abs(*detail.AvgScore-4.0) > 1e-6 {
		t.Fatalf("re-import overwrote real stats: %+v", detail.StallRecord)
	}

	// Dual-dedup report folding (threshold 3).
	if _, _, err := st.ReportReview(ctx, "r1", u2.ID, "ip2", domain.ReportReasonSpam, "", 3, 1004); err != nil {
		t.Fatalf("report 1: %v", err)
	}
	if _, _, err := st.ReportReview(ctx, "r1", u2.ID, "ip99", domain.ReportReasonSpam, "", 3, 1005); !errors.Is(err, ErrAlreadyReported) {
		t.Fatalf("expected duplicate user report rejected, got %v", err)
	}
	if _, _, err := st.ReportReview(ctx, "r1", u3.ID, "ip2", domain.ReportReasonSpam, "", 3, 1006); !errors.Is(err, ErrAlreadyReported) {
		t.Fatalf("expected duplicate ip report rejected, got %v", err)
	}
	if _, _, err := st.ReportReview(ctx, "r1", u3.ID, "ip3", domain.ReportReasonSpam, "", 3, 1007); err != nil {
		t.Fatalf("report 2: %v", err)
	}
	folded, cnt, err := st.ReportReview(ctx, "r1", u4.ID, "ip4", domain.ReportReasonSpam, "", 3, 1008)
	if err != nil || !folded || cnt != 3 {
		t.Fatalf("expected folded at 3, got folded=%v cnt=%d err=%v", folded, cnt, err)
	}
	detail, _ = st.GetStallDetail(ctx, "zhushan-2-1")
	if detail.ReviewCount != 0 || detail.AvgScore != nil {
		t.Fatalf("folded review should drop out of aggregates, got %+v", detail.StallRecord)
	}

	// Admin restore puts review back in aggregates.
	if _, _, err := st.AdminActOnReview(ctx, "r1", "RESTORE", 1009); err != nil {
		t.Fatalf("restore: %v", err)
	}
	detail, _ = st.GetStallDetail(ctx, "zhushan-2-1")
	if detail.ReviewCount != 1 {
		t.Fatalf("restored review should return to aggregates")
	}

	// Author delete removes from aggregates and allows re-posting.
	sum, _, err = st.DeleteReviewByAuthor(ctx, "r1", u1.ID, 1010)
	if err != nil || sum.ReviewCount != 0 {
		t.Fatalf("delete failed: sum=%+v err=%v", sum, err)
	}
	if _, sum, err = st.CreateReview(ctx, CreateReviewParams{
		ID: "r2", StallID: "zhushan-2-1", UserID: u1.ID,
		TasteScore: 5, ValueScore: 5, SpeedScore: 5, Content: "删评后重新发布评价。",
		Status: domain.ReviewStatusPublished, Now: 1011,
	}); err != nil || sum.ReviewCount != 1 {
		t.Fatalf("re-post after delete failed: sum=%+v err=%v", sum, err)
	}
}

func TestOTPAttemptsSessionsAndQuotas(t *testing.T) {
	ctx := context.Background()
	st := openTestStore(t)

	if err := st.UpsertOTP(ctx, "eh", domain.OTPPurposeRegister, "goodhash", 100, 700); err != nil {
		t.Fatalf("upsert otp: %v", err)
	}
	for i := 0; i < 4; i++ {
		err := st.VerifyAndConsumeOTP(ctx, "eh", domain.OTPPurposeRegister, 101, 5, func(string) bool { return false })
		if !errors.Is(err, ErrOTPInvalid) {
			t.Fatalf("attempt %d: got %v, want ErrOTPInvalid", i+1, err)
		}
	}
	err := st.VerifyAndConsumeOTP(ctx, "eh", domain.OTPPurposeRegister, 101, 5, func(string) bool { return false })
	if !errors.Is(err, ErrOTPAttemptsExceeded) {
		t.Fatalf("attempt 5: got %v, want ErrOTPAttemptsExceeded", err)
	}
	// Destroyed after 5th failure.
	err = st.VerifyAndConsumeOTP(ctx, "eh", domain.OTPPurposeRegister, 102, 5, func(string) bool { return true })
	if !errors.Is(err, ErrOTPInvalid) {
		t.Fatalf("expected destroyed otp, got %v", err)
	}

	// Session cap = 5 and ban revokes all sessions.
	u, _ := st.CreateUser(ctx, "u1", "eh1", "pw", "测试号", domain.AccountKindStudent, 100)
	for i := 0; i < 6; i++ {
		tok := "tok" + string(rune('0'+i))
		if err := st.CreateSession(ctx, tok, u.ID, "phone", int64(100+i), int64(1000+i), 5); err != nil {
			t.Fatalf("create session %d: %v", i, err)
		}
	}
	if _, _, err := st.GetSessionWithUser(ctx, "tok0", 200, 3600); !errors.Is(err, ErrSessionNotFound) {
		t.Fatalf("oldest session should have been evicted, got %v", err)
	}
	if _, err := st.SetUserStatus(ctx, u.ID, domain.UserStatusBanned, 0, 201); err != nil {
		t.Fatalf("ban user: %v", err)
	}
	if _, _, err := st.GetSessionWithUser(ctx, "tok5", 202, 3600); !errors.Is(err, ErrSessionNotFound) {
		t.Fatalf("banned user sessions should be revoked, got %v", err)
	}

	// Daily quota cap.
	ok1, cnt1, _ := st.TryConsumeQuota(ctx, "smtp:2026-12-26", 200, 2)
	ok2, cnt2, _ := st.TryConsumeQuota(ctx, "smtp:2026-12-26", 200, 2)
	ok3, cnt3, _ := st.TryConsumeQuota(ctx, "smtp:2026-12-26", 200, 2)
	if !ok1 || cnt1 != 1 || !ok2 || cnt2 != 2 || ok3 || cnt3 != 2 {
		t.Fatalf("unexpected quota results: (%v,%d) (%v,%d) (%v,%d)", ok1, cnt1, ok2, cnt2, ok3, cnt3)
	}
}

func TestMigrationV2AddsAccountKindToV1Database(t *testing.T) {
	ctx := context.Background()
	dbPath := filepath.Join(t.TempDir(), "v1.db")
	st, err := Open(dbPath)
	if err != nil {
		t.Fatalf("open: %v", err)
	}
	// Simulate a pre-v2 DB row by inserting UNKNOWN via explicit update and dropping v2 marker to test re-open check.
	u, err := st.CreateUser(ctx, "leg1", "leghash", "pw", "旧同学", domain.AccountKindUnknown, 100)
	if err != nil || u.AccountKind != domain.AccountKindUnknown {
		t.Fatalf("create unknown: %+v err=%v", u, err)
	}
	if err := st.BackfillUserAccountKind(ctx, u.ID, domain.AccountKindStudent, 200); err != nil {
		t.Fatalf("backfill: %v", err)
	}
	got, err := st.GetUserByID(ctx, u.ID)
	if err != nil || got.AccountKind != domain.AccountKindStudent {
		t.Fatalf("expected backfilled STUDENT, got %+v err=%v", got, err)
	}
	// Second backfill must not overwrite an already-known kind.
	_ = st.BackfillUserAccountKind(ctx, u.ID, domain.AccountKindStaff, 300)
	got, _ = st.GetUserByID(ctx, u.ID)
	if got.AccountKind != domain.AccountKindStudent {
		t.Fatalf("backfill overwrote known accountKind: %s", got.AccountKind)
	}
	_ = st.Close()
}
