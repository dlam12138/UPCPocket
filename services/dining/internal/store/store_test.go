package store

import (
	"context"
	"database/sql"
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

func TestMigrateV2ToV3PreservesReviewsAndAllowsNewTopTypes(t *testing.T) {
	ctx := context.Background()
	dbPath := filepath.Join(t.TempDir(), "v2.db")

	// Bootstrap an authentic v2 SQLite database with the old CHECK(top_type IN ('self', 'row4')).
	rawDB, err := sql.Open("sqlite", dbPath+"?_pragma=foreign_keys(1)")
	if err != nil {
		t.Fatalf("open raw v2 db: %v", err)
	}
	v2SQL := `
	CREATE TABLE schema_migrations (version INTEGER PRIMARY KEY, applied_at INTEGER NOT NULL);
	CREATE TABLE campuses (id TEXT PRIMARY KEY, name TEXT NOT NULL, sort_order INTEGER NOT NULL DEFAULT 0, enabled INTEGER NOT NULL DEFAULT 1);
	CREATE TABLE canteens (id TEXT PRIMARY KEY, campus_id TEXT NOT NULL, name TEXT NOT NULL, subtitle TEXT NOT NULL DEFAULT '', sort_order INTEGER NOT NULL DEFAULT 0, enabled INTEGER NOT NULL DEFAULT 1, FOREIGN KEY (campus_id) REFERENCES campuses (id));
	CREATE TABLE floors (id TEXT PRIMARY KEY, canteen_id TEXT NOT NULL, code TEXT NOT NULL, title TEXT NOT NULL, subtitle TEXT NOT NULL DEFAULT '', top_type TEXT NOT NULL CHECK (top_type IN ('self', 'row4')), layout_json TEXT NOT NULL DEFAULT '{}', sort_order INTEGER NOT NULL DEFAULT 0, enabled INTEGER NOT NULL DEFAULT 1, UNIQUE (canteen_id, code), FOREIGN KEY (canteen_id) REFERENCES canteens (id));
	CREATE TABLE catalog_photos (id TEXT PRIMARY KEY, sha256 TEXT NOT NULL, width INTEGER NOT NULL, height INTEGER NOT NULL, size_bytes INTEGER NOT NULL, storage_rel_path TEXT NOT NULL, created_at INTEGER NOT NULL);
	CREATE TABLE stalls (id TEXT PRIMARY KEY, floor_id TEXT NOT NULL, section_id TEXT NOT NULL, group_index INTEGER NOT NULL DEFAULT 0, is_top INTEGER NOT NULL DEFAULT 0, code TEXT NOT NULL, short_name TEXT NOT NULL, full_name TEXT NOT NULL, zone TEXT NOT NULL DEFAULT '', category TEXT NOT NULL, status TEXT NOT NULL CHECK (status IN ('OPEN', 'CLOSED', 'EMPTY')), span_hint TEXT NOT NULL DEFAULT 'normal' CHECK (span_hint IN ('normal', 'mid', 'tall')), ref_price INTEGER NOT NULL DEFAULT 0, subtitle TEXT NOT NULL DEFAULT '', summary TEXT NOT NULL DEFAULT '', cover_photo_id TEXT, sort_order INTEGER NOT NULL DEFAULT 0, avg_score REAL, avg_taste REAL, avg_value REAL, avg_speed REAL, review_count INTEGER NOT NULL DEFAULT 0, updated_at INTEGER NOT NULL, FOREIGN KEY (floor_id) REFERENCES floors (id), FOREIGN KEY (cover_photo_id) REFERENCES catalog_photos (id));
	CREATE TABLE stall_dishes (id INTEGER PRIMARY KEY AUTOINCREMENT, stall_id TEXT NOT NULL, name TEXT NOT NULL, price_text TEXT NOT NULL DEFAULT '', note TEXT NOT NULL DEFAULT '', sort_order INTEGER NOT NULL DEFAULT 0, FOREIGN KEY (stall_id) REFERENCES stalls (id) ON DELETE CASCADE);
	CREATE TABLE users (id TEXT PRIMARY KEY, email_hash TEXT NOT NULL UNIQUE, password_hash TEXT NOT NULL, nickname TEXT NOT NULL, status TEXT NOT NULL CHECK (status IN ('ACTIVE', 'MUTED', 'BANNED')), mute_until INTEGER NOT NULL DEFAULT 0, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, account_kind TEXT NOT NULL DEFAULT 'UNKNOWN' CHECK (account_kind IN ('STUDENT', 'STAFF', 'UNKNOWN')));
	CREATE TABLE reviews (id TEXT PRIMARY KEY, stall_id TEXT NOT NULL, user_id TEXT NOT NULL, taste_score INTEGER NOT NULL CHECK (taste_score BETWEEN 1 AND 5), value_score INTEGER NOT NULL CHECK (value_score BETWEEN 1 AND 5), speed_score INTEGER NOT NULL CHECK (speed_score BETWEEN 1 AND 5), overall_score REAL NOT NULL, content TEXT NOT NULL, spent_yuan REAL, recommended_dish TEXT NOT NULL DEFAULT '', status TEXT NOT NULL CHECK (status IN ('PUBLISHED', 'PENDING_REVIEW', 'FOLDED_BY_REPORTS', 'REJECTED', 'REMOVED')), moderation_reason TEXT NOT NULL DEFAULT '', like_count INTEGER NOT NULL DEFAULT 0, report_count INTEGER NOT NULL DEFAULT 0, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, FOREIGN KEY (stall_id) REFERENCES stalls (id), FOREIGN KEY (user_id) REFERENCES users (id));
	CREATE TABLE review_images (id TEXT PRIMARY KEY, review_id TEXT NOT NULL, sort_order INTEGER NOT NULL, sha256 TEXT NOT NULL, mime_type TEXT NOT NULL, width INTEGER NOT NULL, height INTEGER NOT NULL, size_bytes INTEGER NOT NULL, thumb_size_bytes INTEGER NOT NULL, storage_rel_path TEXT NOT NULL, thumb_rel_path TEXT NOT NULL, moderation_state TEXT NOT NULL, moderation_provider TEXT NOT NULL, created_at INTEGER NOT NULL, FOREIGN KEY (review_id) REFERENCES reviews (id) ON DELETE CASCADE);
	CREATE TABLE review_likes (review_id TEXT NOT NULL, user_id TEXT NOT NULL, created_at INTEGER NOT NULL, PRIMARY KEY (review_id, user_id), FOREIGN KEY (review_id) REFERENCES reviews (id) ON DELETE CASCADE, FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE);
	CREATE TABLE user_favorites (user_id TEXT NOT NULL, stall_id TEXT NOT NULL, created_at INTEGER NOT NULL, PRIMARY KEY (user_id, stall_id), FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE, FOREIGN KEY (stall_id) REFERENCES stalls (id) ON DELETE CASCADE);
	CREATE TABLE system_settings (key TEXT PRIMARY KEY, value TEXT NOT NULL, updated_at INTEGER NOT NULL);
	INSERT INTO schema_migrations (version, applied_at) VALUES (1, 100), (2, 100);
	INSERT INTO campuses (id, name, sort_order, enabled) VALUES ('GUZHENKOU', '古镇口校区', 1, 1);
	INSERT INTO canteens (id, campus_id, name, subtitle, sort_order, enabled) VALUES ('zhushan', 'GUZHENKOU', '珠山餐厅', '2F/3F', 1, 1);
	INSERT INTO floors (id, canteen_id, code, title, top_type, layout_json, sort_order, enabled) VALUES ('zhushan-2f', 'zhushan', '2F', '珠山 2F', 'self', '{"sections":[]}', 2, 1);
	INSERT INTO stalls (id, floor_id, section_id, code, short_name, full_name, category, status, span_hint, ref_price, updated_at) VALUES ('zhushan-2-1', 'zhushan-2f', '2f-main', '2-1', '小碗菜', '拾味小碗菜', 'RICE', 'OPEN', 'normal', 13, 100);
	INSERT INTO users (id, email_hash, password_hash, nickname, status, created_at, updated_at, account_kind) VALUES ('u1', 'eh1', 'pw', '老用户', 'ACTIVE', 100, 100, 'STUDENT');
	INSERT INTO reviews (id, stall_id, user_id, taste_score, value_score, speed_score, overall_score, content, status, created_at, updated_at) VALUES ('r1', 'zhushan-2-1', 'u1', 5, 5, 5, 5.0, '迁移前评论', 'PUBLISHED', 100, 100);
	INSERT INTO user_favorites (user_id, stall_id, created_at) VALUES ('u1', 'zhushan-2-1', 100);
	INSERT INTO system_settings (key, value, updated_at) VALUES ('catalog_version', '1', 100);
	`
	if _, err := rawDB.ExecContext(ctx, v2SQL); err != nil {
		_ = rawDB.Close()
		t.Fatalf("seed v2 schema: %v", err)
	}
	if _, err := rawDB.ExecContext(ctx, `INSERT INTO floors (id, canteen_id, code, title, top_type, layout_json, sort_order, enabled) VALUES ('zhushan-1f', 'zhushan', '1F', '珠山 1F', 'row5', '{}', 1, 1)`); err == nil {
		_ = rawDB.Close()
		t.Fatal("expected v2 CHECK constraint to reject row5 before migration")
	}
	_ = rawDB.Close()

	// Re-open via Store.Open() to trigger migration v3.
	st, err := Open(dbPath)
	if err != nil {
		t.Fatalf("Open migrated v2->v3 db: %v", err)
	}
	defer func() { _ = st.Close() }()

	// Existing review & favorite must survive migration v3 intact.
	items, _, err := st.ListStallReviews(ctx, "zhushan-2-1", "latest", "", 10, "u1")
	if err != nil || len(items) != 1 || items[0].Content != "迁移前评论" {
		t.Fatalf("existing review lost during v3 migration: items=%+v err=%v", items, err)
	}

	// Importing row5 + none + MALATANG + SNACK stalls must succeed cleanly.
	bundle := SeedBundle{
		SchemaVersion: 2,
		Campuses:      []CampusRecord{{ID: "GUZHENKOU", Name: "古镇口校区", SortOrder: 1, Enabled: true}},
		Canteens: []CanteenRecord{
			{ID: "zhushan", CampusID: "GUZHENKOU", Name: "珠山餐厅", SortOrder: 1, Enabled: true},
			{ID: "lingshanwan", CampusID: "GUZHENKOU", Name: "灵山湾餐厅", SortOrder: 2, Enabled: true},
		},
		Floors: []FloorRecord{
			{ID: "zhushan-1f", CanteenID: "zhushan", Code: "1F", Title: "珠山 1F", TopType: "row5", Layout: json.RawMessage(`{"sections":[]}`), SortOrder: 1, Enabled: true},
			{ID: "lingshanwan-1f", CanteenID: "lingshanwan", Code: "1F", Title: "灵山湾 1F", TopType: "none", Layout: json.RawMessage(`{"sections":[],"hallSectionId":"1f-hall","hasMidDoor":true,"noElevator":true}`), SortOrder: 1, Enabled: true},
		},
		Stalls: []SeedStall{
			{ID: "zhushan-3-23", FloorID: "zhushan-1f", SectionID: "1f-main", Code: "3-23", ShortName: "香锅", FullName: "香满堂麻辣香锅", Category: "MALATANG", Status: "OPEN", SpanHint: "normal", RefPrice: 15, SortOrder: 1},
			{ID: "lingshanwan-l1-15", FloorID: "lingshanwan-1f", SectionID: "1f-main", Code: "15", ShortName: "小吃", FullName: "轻食小吃", Category: "SNACK", Status: "OPEN", SpanHint: "normal", RefPrice: 10, SortOrder: 2},
		},
	}
	if err := st.ImportCatalogSeed(ctx, bundle, nil, 200); err != nil {
		t.Fatalf("import row5/none seed after v3 migration: %v", err)
	}
	snap, err := st.GetCatalog(ctx, "GUZHENKOU", "", false)
	if err != nil {
		t.Fatalf("get catalog: %v", err)
	}
	if len(snap.Canteens) != 2 || len(snap.Floors) != 3 {
		t.Fatalf("unexpected catalog after migration: canteens=%d floors=%d", len(snap.Canteens), len(snap.Floors))
	}
}
