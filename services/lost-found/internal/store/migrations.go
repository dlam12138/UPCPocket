package store

import (
	"context"
	"fmt"
	"strconv"
	"time"

	"github.com/dlam12138/UPCPocket/services/lost-found/internal/config"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/domain"
)

const migrationV1SQL = `
CREATE TABLE IF NOT EXISTS posts (
    id                 TEXT PRIMARY KEY,
    type               TEXT NOT NULL CHECK (type IN ('LOST', 'FOUND')),
    campus             TEXT NOT NULL CHECK (campus IN ('TANGDAOWAN', 'GUZHENKOU')),
    category           TEXT NOT NULL CHECK (category IN ('CAMPUS_CARD', 'ELECTRONICS', 'KEYS', 'BOOKS', 'BOTTLE_UMBRELLA', 'CLOTHING_BAG', 'OTHER')),
    title              TEXT NOT NULL,
    description        TEXT NOT NULL DEFAULT '',
    location           TEXT NOT NULL,
    contact            TEXT NOT NULL DEFAULT '',
    pickup_location    TEXT NOT NULL DEFAULT '',
    occurred_at        TEXT NOT NULL DEFAULT '',
    status             TEXT NOT NULL CHECK (status IN ('PUBLISHED', 'PENDING_REVIEW', 'FOLDED_BY_REPORTS', 'REJECTED', 'RESOLVED', 'REMOVED')),
    moderation_reason  TEXT NOT NULL DEFAULT '',
    report_count       INTEGER NOT NULL DEFAULT 0,
    manage_token_hash  TEXT NOT NULL,
    ip_hash            TEXT NOT NULL,
    subnet_hash        TEXT NOT NULL,
    created_at         INTEGER NOT NULL,
    updated_at         INTEGER NOT NULL,
    expires_at         INTEGER NOT NULL,
    resolved_at        INTEGER
);

CREATE INDEX IF NOT EXISTS idx_posts_feed
    ON posts (status, expires_at, type, campus, category, created_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS idx_posts_expires
    ON posts (expires_at);
CREATE INDEX IF NOT EXISTS idx_posts_subnet_time
    ON posts (subnet_hash, created_at);
CREATE INDEX IF NOT EXISTS idx_posts_status_created
    ON posts (status, created_at DESC);

CREATE TABLE IF NOT EXISTS post_images (
    id                  TEXT PRIMARY KEY,
    post_id             TEXT NOT NULL,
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
    FOREIGN KEY (post_id) REFERENCES posts (id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_images_post
    ON post_images (post_id, sort_order);
CREATE INDEX IF NOT EXISTS idx_images_sha
    ON post_images (sha256);

CREATE TABLE IF NOT EXISTS post_reports (
    id               INTEGER PRIMARY KEY AUTOINCREMENT,
    post_id          TEXT NOT NULL,
    reporter_ip_hash TEXT NOT NULL,
    reason_code      TEXT NOT NULL CHECK (reason_code IN ('SPAM', 'INAPPROPRIATE', 'SCAM', 'PRIVACY', 'OTHER')),
    detail_note      TEXT NOT NULL DEFAULT '',
    created_at       INTEGER NOT NULL,
    UNIQUE (post_id, reporter_ip_hash),
    FOREIGN KEY (post_id) REFERENCES posts (id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS image_moderation_cache (
    sha256     TEXT PRIMARY KEY,
    decision   TEXT NOT NULL CHECK (decision IN ('PASS', 'REVIEW', 'BLOCK')),
    label      TEXT NOT NULL DEFAULT '',
    provider   TEXT NOT NULL,
    expires_at INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_img_mod_expires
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

CREATE INDEX IF NOT EXISTS idx_bans_expires
    ON source_bans (expires_at);

CREATE TABLE IF NOT EXISTS moderation_quota (
    period_key TEXT PRIMARY KEY,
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
			"pow_difficulty":        strconv.Itoa(config.DefaultDefaultPoWDifficulty),
			"report_fold_threshold": strconv.Itoa(config.DefaultReportFoldThreshold),
			"max_posts_per_hour":    strconv.Itoa(config.DefaultMaxPostsPerHourGlobal),
			"disk_quota_bytes":      strconv.FormatInt(config.DefaultDiskQuotaBytes, 10),
			"image_mod_daily_cap":   strconv.Itoa(config.DefaultImageModDailyCap),
			"image_mod_monthly_cap": strconv.Itoa(config.DefaultImageModMonthlyCap),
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
	return nil
}
