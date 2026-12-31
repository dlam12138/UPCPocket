package store

import (
	"context"
	"fmt"
	"strconv"
	"time"

	"github.com/dlam12138/UPCPocket/services/dining/internal/config"
	"github.com/dlam12138/UPCPocket/services/dining/internal/domain"
)

const migrationV1SQL = `
CREATE TABLE IF NOT EXISTS campuses (
    id         TEXT PRIMARY KEY,
    name       TEXT NOT NULL,
    sort_order INTEGER NOT NULL DEFAULT 0,
    enabled    INTEGER NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS canteens (
    id         TEXT PRIMARY KEY,
    campus_id  TEXT NOT NULL,
    name       TEXT NOT NULL,
    subtitle   TEXT NOT NULL DEFAULT '',
    sort_order INTEGER NOT NULL DEFAULT 0,
    enabled    INTEGER NOT NULL DEFAULT 1,
    FOREIGN KEY (campus_id) REFERENCES campuses (id)
);

CREATE INDEX IF NOT EXISTS idx_canteens_campus
    ON canteens (campus_id, sort_order);

CREATE TABLE IF NOT EXISTS floors (
    id          TEXT PRIMARY KEY,
    canteen_id  TEXT NOT NULL,
    code        TEXT NOT NULL,
    title       TEXT NOT NULL,
    subtitle    TEXT NOT NULL DEFAULT '',
    top_type    TEXT NOT NULL CHECK (top_type IN ('self', 'row4', 'row5', 'none')),
    layout_json TEXT NOT NULL DEFAULT '{}',
    sort_order  INTEGER NOT NULL DEFAULT 0,
    enabled     INTEGER NOT NULL DEFAULT 1,
    UNIQUE (canteen_id, code),
    FOREIGN KEY (canteen_id) REFERENCES canteens (id)
);

CREATE TABLE IF NOT EXISTS catalog_photos (
    id               TEXT PRIMARY KEY,
    sha256           TEXT NOT NULL,
    width            INTEGER NOT NULL,
    height           INTEGER NOT NULL,
    size_bytes       INTEGER NOT NULL,
    storage_rel_path TEXT NOT NULL,
    created_at       INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_catalog_photos_sha
    ON catalog_photos (sha256);

CREATE TABLE IF NOT EXISTS stalls (
    id             TEXT PRIMARY KEY,
    floor_id       TEXT NOT NULL,
    section_id     TEXT NOT NULL,
    group_index    INTEGER NOT NULL DEFAULT 0,
    is_top         INTEGER NOT NULL DEFAULT 0,
    code           TEXT NOT NULL,
    short_name     TEXT NOT NULL,
    full_name      TEXT NOT NULL,
    zone           TEXT NOT NULL DEFAULT '',
    category       TEXT NOT NULL,
    status         TEXT NOT NULL CHECK (status IN ('OPEN', 'CLOSED', 'EMPTY')),
    span_hint      TEXT NOT NULL DEFAULT 'normal' CHECK (span_hint IN ('normal', 'mid', 'tall')),
    ref_price      INTEGER NOT NULL DEFAULT 0,
    subtitle       TEXT NOT NULL DEFAULT '',
    summary        TEXT NOT NULL DEFAULT '',
    cover_photo_id TEXT,
    sort_order     INTEGER NOT NULL DEFAULT 0,
    avg_score      REAL,
    avg_taste      REAL,
    avg_value      REAL,
    avg_speed      REAL,
    review_count   INTEGER NOT NULL DEFAULT 0,
    updated_at     INTEGER NOT NULL,
    FOREIGN KEY (floor_id) REFERENCES floors (id),
    FOREIGN KEY (cover_photo_id) REFERENCES catalog_photos (id)
);

CREATE INDEX IF NOT EXISTS idx_stalls_floor
    ON stalls (floor_id, is_top, sort_order);

CREATE TABLE IF NOT EXISTS stall_dishes (
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    stall_id   TEXT NOT NULL,
    name       TEXT NOT NULL,
    price_text TEXT NOT NULL DEFAULT '',
    note       TEXT NOT NULL DEFAULT '',
    sort_order INTEGER NOT NULL DEFAULT 0,
    FOREIGN KEY (stall_id) REFERENCES stalls (id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_dishes_stall
    ON stall_dishes (stall_id, sort_order);

CREATE TABLE IF NOT EXISTS users (
    id            TEXT PRIMARY KEY,
    email_hash    TEXT NOT NULL UNIQUE,
    password_hash TEXT NOT NULL,
    nickname      TEXT NOT NULL,
    status        TEXT NOT NULL CHECK (status IN ('ACTIVE', 'MUTED', 'BANNED')),
    mute_until    INTEGER NOT NULL DEFAULT 0,
    created_at    INTEGER NOT NULL,
    updated_at    INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS email_otp_codes (
    email_hash TEXT NOT NULL,
    purpose    TEXT NOT NULL CHECK (purpose IN ('REGISTER', 'RESET_PASSWORD')),
    code_hash  TEXT NOT NULL,
    attempts   INTEGER NOT NULL DEFAULT 0,
    expires_at INTEGER NOT NULL,
    created_at INTEGER NOT NULL,
    PRIMARY KEY (email_hash, purpose)
);

CREATE TABLE IF NOT EXISTS user_sessions (
    token_hash   TEXT PRIMARY KEY,
    user_id      TEXT NOT NULL,
    device_label TEXT NOT NULL DEFAULT '',
    expires_at   INTEGER NOT NULL,
    created_at   INTEGER NOT NULL,
    last_used_at INTEGER NOT NULL,
    FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_sessions_user
    ON user_sessions (user_id, last_used_at);
CREATE INDEX IF NOT EXISTS idx_sessions_exp
    ON user_sessions (expires_at);

CREATE TABLE IF NOT EXISTS reviews (
    id                TEXT PRIMARY KEY,
    stall_id          TEXT NOT NULL,
    user_id           TEXT NOT NULL,
    taste_score       INTEGER NOT NULL CHECK (taste_score BETWEEN 1 AND 5),
    value_score       INTEGER NOT NULL CHECK (value_score BETWEEN 1 AND 5),
    speed_score       INTEGER NOT NULL CHECK (speed_score BETWEEN 1 AND 5),
    overall_score     REAL NOT NULL,
    content           TEXT NOT NULL,
    spent_yuan        REAL,
    recommended_dish  TEXT NOT NULL DEFAULT '',
    status            TEXT NOT NULL CHECK (status IN ('PUBLISHED', 'PENDING_REVIEW', 'FOLDED_BY_REPORTS', 'REJECTED', 'REMOVED')),
    moderation_reason TEXT NOT NULL DEFAULT '',
    like_count        INTEGER NOT NULL DEFAULT 0,
    report_count      INTEGER NOT NULL DEFAULT 0,
    created_at        INTEGER NOT NULL,
    updated_at        INTEGER NOT NULL,
    FOREIGN KEY (stall_id) REFERENCES stalls (id),
    FOREIGN KEY (user_id) REFERENCES users (id)
);

-- One active editable review per (stall, user); deleting allows re-posting cleanly.
CREATE UNIQUE INDEX IF NOT EXISTS idx_reviews_active_unique
    ON reviews (stall_id, user_id)
    WHERE status IN ('PUBLISHED', 'PENDING_REVIEW', 'FOLDED_BY_REPORTS');

CREATE INDEX IF NOT EXISTS idx_reviews_stall_pub
    ON reviews (stall_id, status, created_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS idx_reviews_stall_hot
    ON reviews (stall_id, status, like_count DESC, created_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS idx_reviews_user_time
    ON reviews (user_id, created_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS idx_reviews_status_time
    ON reviews (status, created_at DESC, id DESC);

CREATE TABLE IF NOT EXISTS review_images (
    id                  TEXT PRIMARY KEY,
    review_id           TEXT NOT NULL,
    sort_order          INTEGER NOT NULL,
    sha256              TEXT NOT NULL,
    mime_type           TEXT NOT NULL,
    width               INTEGER NOT NULL,
    height              INTEGER NOT NULL,
    size_bytes          INTEGER NOT NULL,
    thumb_size_bytes    INTEGER NOT NULL,
    storage_rel_path    TEXT NOT NULL,
    thumb_rel_path      TEXT NOT NULL,
    moderation_state    TEXT NOT NULL,
    moderation_provider TEXT NOT NULL,
    created_at          INTEGER NOT NULL,
    FOREIGN KEY (review_id) REFERENCES reviews (id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_rev_img_review
    ON review_images (review_id, sort_order);
CREATE INDEX IF NOT EXISTS idx_rev_img_sha
    ON review_images (sha256);

CREATE TABLE IF NOT EXISTS review_likes (
    review_id  TEXT NOT NULL,
    user_id    TEXT NOT NULL,
    created_at INTEGER NOT NULL,
    PRIMARY KEY (review_id, user_id),
    FOREIGN KEY (review_id) REFERENCES reviews (id) ON DELETE CASCADE,
    FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS user_favorites (
    user_id    TEXT NOT NULL,
    stall_id   TEXT NOT NULL,
    created_at INTEGER NOT NULL,
    PRIMARY KEY (user_id, stall_id),
    FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    FOREIGN KEY (stall_id) REFERENCES stalls (id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS review_reports (
    id               INTEGER PRIMARY KEY AUTOINCREMENT,
    review_id        TEXT NOT NULL,
    reporter_user_id TEXT NOT NULL,
    reporter_ip_hash TEXT NOT NULL,
    reason_code      TEXT NOT NULL CHECK (reason_code IN ('SPAM', 'INAPPROPRIATE', 'FALSE_INFO', 'PRIVACY', 'OTHER')),
    detail_note      TEXT NOT NULL DEFAULT '',
    created_at       INTEGER NOT NULL,
    UNIQUE (review_id, reporter_user_id),
    UNIQUE (review_id, reporter_ip_hash),
    FOREIGN KEY (review_id) REFERENCES reviews (id) ON DELETE CASCADE,
    FOREIGN KEY (reporter_user_id) REFERENCES users (id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS image_moderation_cache (
    sha256     TEXT PRIMARY KEY,
    decision   TEXT NOT NULL CHECK (decision IN ('PASS', 'REVIEW', 'BLOCK')),
    label      TEXT NOT NULL DEFAULT '',
    provider   TEXT NOT NULL,
    expires_at INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_img_mod_exp
    ON image_moderation_cache (expires_at);

CREATE TABLE IF NOT EXISTS blocked_words (
    id              INTEGER PRIMARY KEY AUTOINCREMENT,
    word_normalized TEXT NOT NULL UNIQUE,
    severity        TEXT NOT NULL CHECK (severity IN ('BLOCK', 'REVIEW')),
    note            TEXT NOT NULL DEFAULT '',
    created_at      INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS source_bans (
    target_hash TEXT PRIMARY KEY,
    scope       TEXT NOT NULL CHECK (scope IN ('IP', 'SUBNET')),
    reason      TEXT NOT NULL DEFAULT '',
    expires_at  INTEGER NOT NULL,
    created_at  INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_bans_exp
    ON source_bans (expires_at);

CREATE TABLE IF NOT EXISTS daily_quotas (
    quota_key  TEXT PRIMARY KEY,
    used_count INTEGER NOT NULL DEFAULT 0,
    updated_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS system_settings (
    key        TEXT PRIMARY KEY,
    value      TEXT NOT NULL,
    updated_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS admin_audit_logs (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    action      TEXT NOT NULL,
    target_type TEXT NOT NULL,
    target_id   TEXT NOT NULL,
    result      TEXT NOT NULL,
    created_at  INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_audit_time
    ON admin_audit_logs (created_at DESC);
`

func (s *Store) migrate(ctx context.Context) error {
	if _, err := s.writeDB.ExecContext(ctx, `
		CREATE TABLE IF NOT EXISTS schema_migrations (
			version    INTEGER PRIMARY KEY,
			applied_at INTEGER NOT NULL
		);
	`); err != nil {
		return err
	}

	var count int
	if err := s.writeDB.QueryRowContext(ctx, `SELECT COUNT(*) FROM schema_migrations WHERE version = 1`).Scan(&count); err != nil {
		return err
	}
	if count == 0 {
		tx, err := s.writeDB.BeginTx(ctx, nil)
		if err != nil {
			return err
		}
		if _, err := tx.ExecContext(ctx, migrationV1SQL); err != nil {
			_ = tx.Rollback()
			return err
		}
		now := time.Now().Unix()
		defaults := map[string]string{
			"service_mode":          string(domain.ServiceModeNormal),
			"pow_difficulty":        strconv.Itoa(config.DefaultPoWDifficulty),
			"smtp_daily_cap":        strconv.Itoa(config.DefaultSMTPDailyCap),
			"report_fold_threshold": strconv.Itoa(config.DefaultReportFoldThreshold),
			"image_mod_daily_cap":   strconv.Itoa(config.DefaultImageModDailyCap),
			"image_mod_monthly_cap": strconv.Itoa(config.DefaultImageModMonthlyCap),
			"catalog_version":       "1",
		}
		for k, v := range defaults {
			if _, err := tx.ExecContext(ctx,
				`INSERT OR IGNORE INTO system_settings (key, value, updated_at) VALUES (?, ?, ?)`,
				k, v, now); err != nil {
				_ = tx.Rollback()
				return fmt.Errorf("seed setting %s: %w", k, err)
			}
		}
		if _, err := tx.ExecContext(ctx, `INSERT INTO schema_migrations (version, applied_at) VALUES (1, ?)`, now); err != nil {
			_ = tx.Rollback()
			return err
		}
		if err := tx.Commit(); err != nil {
			return err
		}
	}

	var v2Count int
	if err := s.writeDB.QueryRowContext(ctx, `SELECT COUNT(*) FROM schema_migrations WHERE version = 2`).Scan(&v2Count); err != nil {
		return err
	}
	if v2Count == 0 {
		tx, err := s.writeDB.BeginTx(ctx, nil)
		if err != nil {
			return err
		}
		if _, err := tx.ExecContext(ctx,
			`ALTER TABLE users ADD COLUMN account_kind TEXT NOT NULL DEFAULT 'UNKNOWN' CHECK (account_kind IN ('STUDENT', 'STAFF', 'UNKNOWN'))`,
		); err != nil {
			_ = tx.Rollback()
			return fmt.Errorf("migrate v2 add account_kind: %w", err)
		}
		if _, err := tx.ExecContext(ctx, `INSERT INTO schema_migrations (version, applied_at) VALUES (2, ?)`, time.Now().Unix()); err != nil {
			_ = tx.Rollback()
			return err
		}
		if err := tx.Commit(); err != nil {
			return err
		}
	}

	var v3Count int
	if err := s.writeDB.QueryRowContext(ctx, `SELECT COUNT(*) FROM schema_migrations WHERE version = 3`).Scan(&v3Count); err != nil {
		return err
	}
	if v3Count == 0 {
		// PRAGMA foreign_keys must be toggled outside any transaction in SQLite.
		if _, err := s.writeDB.ExecContext(ctx, `PRAGMA foreign_keys = OFF`); err != nil {
			return fmt.Errorf("migrate v3 disable foreign_keys: %w", err)
		}
		defer func() { _, _ = s.writeDB.ExecContext(context.Background(), `PRAGMA foreign_keys = ON`) }()

		tx, err := s.writeDB.BeginTx(ctx, nil)
		if err != nil {
			return err
		}
		stmts := []string{
			`CREATE TABLE floors_v3 (
				id          TEXT PRIMARY KEY,
				canteen_id  TEXT NOT NULL,
				code        TEXT NOT NULL,
				title       TEXT NOT NULL,
				subtitle    TEXT NOT NULL DEFAULT '',
				top_type    TEXT NOT NULL CHECK (top_type IN ('self', 'row4', 'row5', 'none')),
				layout_json TEXT NOT NULL DEFAULT '{}',
				sort_order  INTEGER NOT NULL DEFAULT 0,
				enabled     INTEGER NOT NULL DEFAULT 1,
				UNIQUE (canteen_id, code),
				FOREIGN KEY (canteen_id) REFERENCES canteens (id)
			)`,
			`INSERT INTO floors_v3 (id, canteen_id, code, title, subtitle, top_type, layout_json, sort_order, enabled)
			 SELECT id, canteen_id, code, title, subtitle, top_type, layout_json, sort_order, enabled FROM floors`,
			`DROP TABLE floors`,
			`ALTER TABLE floors_v3 RENAME TO floors`,
		}
		for _, stmt := range stmts {
			if _, err := tx.ExecContext(ctx, stmt); err != nil {
				_ = tx.Rollback()
				return fmt.Errorf("migrate v3 floors table: %w", err)
			}
		}
		if _, err := tx.ExecContext(ctx, `INSERT INTO schema_migrations (version, applied_at) VALUES (3, ?)`, time.Now().Unix()); err != nil {
			_ = tx.Rollback()
			return fmt.Errorf("migrate v3 marker: %w", err)
		}
		if err := tx.Commit(); err != nil {
			return err
		}

		if _, err := s.writeDB.ExecContext(ctx, `PRAGMA foreign_keys = ON`); err != nil {
			return fmt.Errorf("migrate v3 restore foreign_keys: %w", err)
		}
		rows, err := s.writeDB.QueryContext(ctx, `PRAGMA foreign_key_check`)
		if err != nil {
			return fmt.Errorf("migrate v3 foreign_key_check: %w", err)
		}
		hasViolation := rows.Next()
		var tbl, parent string
		var rowid int64
		var fkid int
		if hasViolation {
			_ = rows.Scan(&tbl, &rowid, &parent, &fkid)
		}
		_ = rows.Close()
		if hasViolation {
			return fmt.Errorf("migrate v3 foreign_key_check failed: table=%s rowid=%d parent=%s fkid=%d", tbl, rowid, parent, fkid)
		}
	}
	return nil
}
