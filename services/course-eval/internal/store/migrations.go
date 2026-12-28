package store

import (
	"context"
	"fmt"
	"strconv"
	"time"

	"github.com/dlam12138/UPCPocket/services/course-eval/internal/config"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/domain"
)

const migrationV1SQL = `
CREATE TABLE IF NOT EXISTS colleges (
    id           TEXT PRIMARY KEY,
    code         TEXT NOT NULL UNIQUE,
    name         TEXT NOT NULL UNIQUE,
    aliases_json TEXT NOT NULL DEFAULT '[]',
    campus       TEXT,
    created_at   INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS terms (
    id         TEXT PRIMARY KEY,
    code       TEXT NOT NULL UNIQUE,
    year_term  TEXT NOT NULL UNIQUE,
    is_current INTEGER NOT NULL DEFAULT 0 CHECK (is_current IN (0, 1)),
    created_at INTEGER NOT NULL
);

CREATE UNIQUE INDEX IF NOT EXISTS terms_single_current_idx
    ON terms (is_current) WHERE is_current = 1;

CREATE TABLE IF NOT EXISTS courses (
    id         TEXT PRIMARY KEY,
    code       TEXT UNIQUE,
    name       TEXT NOT NULL,
    college_id TEXT,
    created_at INTEGER NOT NULL,
    FOREIGN KEY (college_id) REFERENCES colleges (id) ON DELETE SET NULL
);

CREATE UNIQUE INDEX IF NOT EXISTS courses_uncoded_name_college_idx
    ON courses (name, college_id) WHERE code IS NULL;
CREATE INDEX IF NOT EXISTS courses_name_college_idx
    ON courses (name, college_id);

CREATE TABLE IF NOT EXISTS teachers (
    id                         TEXT PRIMARY KEY,
    source_id                  TEXT UNIQUE,
    name                       TEXT NOT NULL,
    title                      TEXT,
    college_id                 TEXT NOT NULL,
    campus                     TEXT,
    identity_kind              TEXT NOT NULL CHECK (identity_kind IN ('official_profile', 'timetable_unit_name')),
    tags_json                  TEXT NOT NULL DEFAULT '[]',
    review_count               INTEGER NOT NULL DEFAULT 0 CHECK (review_count >= 0),
    independent_reviewer_count INTEGER NOT NULL DEFAULT 0 CHECK (independent_reviewer_count >= 0),
    rating_public              INTEGER NOT NULL DEFAULT 0 CHECK (rating_public IN (0, 1)),
    overall_score              REAL,
    avg_attendance             REAL,
    avg_grading                REAL,
    avg_effort                 REAL,
    avg_workload               REAL,
    avg_approachability        REAL,
    avg_teaching               REAL,
    rating_version             INTEGER NOT NULL DEFAULT 2 CHECK (rating_version = 2),
    updated_at                 INTEGER NOT NULL,
    FOREIGN KEY (college_id) REFERENCES colleges (id) ON DELETE RESTRICT
);

CREATE INDEX IF NOT EXISTS idx_teachers_college
    ON teachers (college_id);

CREATE TABLE IF NOT EXISTS course_offerings (
    id         TEXT PRIMARY KEY,
    teacher_id TEXT NOT NULL,
    course_id  TEXT NOT NULL,
    term_id    TEXT NOT NULL,
    source_id  TEXT,
    created_at INTEGER NOT NULL,
    UNIQUE (teacher_id, course_id, term_id),
    FOREIGN KEY (teacher_id) REFERENCES teachers (id) ON DELETE CASCADE,
    FOREIGN KEY (course_id) REFERENCES courses (id) ON DELETE CASCADE,
    FOREIGN KEY (term_id) REFERENCES terms (id) ON DELETE RESTRICT
);

CREATE INDEX IF NOT EXISTS idx_offerings_term
    ON course_offerings (term_id);
CREATE INDEX IF NOT EXISTS idx_offerings_course
    ON course_offerings (course_id);

CREATE TABLE IF NOT EXISTS import_batches (
    id           TEXT PRIMARY KEY,
    dataset      TEXT NOT NULL,
    source       TEXT NOT NULL,
    checksum     TEXT NOT NULL,
    summary_json TEXT NOT NULL,
    imported_at  INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS reviews (
    id                     TEXT PRIMARY KEY,
    teacher_id             TEXT NOT NULL,
    course_id              TEXT NOT NULL,
    term_id                TEXT NOT NULL,
    user_id                TEXT,
    attendance_strictness  REAL NOT NULL CHECK (attendance_strictness BETWEEN 4.0 AND 5.0),
    grading_leniency       REAL NOT NULL CHECK (grading_leniency BETWEEN 4.0 AND 5.0),
    effort_matters         REAL NOT NULL CHECK (effort_matters BETWEEN 4.0 AND 5.0),
    workload_difficulty    REAL NOT NULL CHECK (workload_difficulty BETWEEN 4.0 AND 5.0),
    approachability        REAL NOT NULL CHECK (approachability BETWEEN 4.0 AND 5.0),
    teaching_quality       REAL NOT NULL CHECK (teaching_quality BETWEEN 4.0 AND 5.0),
    comment                TEXT,
    comment_visible        INTEGER NOT NULL DEFAULT 0 CHECK (comment_visible IN (0, 1)),
    status                 TEXT NOT NULL CHECK (status IN ('PENDING_REVIEW', 'APPROVED', 'REJECTED', 'WITHDRAWN', 'FOLDED_BY_REPORTS', 'REMOVED')),
    reject_reason          TEXT NOT NULL DEFAULT '',
    risk_flags_json        TEXT NOT NULL DEFAULT '[]',
    risk_reason            TEXT NOT NULL DEFAULT '',
    like_count             INTEGER NOT NULL DEFAULT 0 CHECK (like_count >= 0),
    report_count           INTEGER NOT NULL DEFAULT 0 CHECK (report_count >= 0),
    rating_version         INTEGER NOT NULL DEFAULT 2 CHECK (rating_version = 2),
    is_historical_migrated INTEGER NOT NULL DEFAULT 0 CHECK (is_historical_migrated IN (0, 1)),
    created_at             INTEGER NOT NULL,
    updated_at             INTEGER NOT NULL,
    reviewed_at            INTEGER,
    reviewed_by            TEXT,
    FOREIGN KEY (teacher_id) REFERENCES teachers (id) ON DELETE CASCADE,
    FOREIGN KEY (course_id) REFERENCES courses (id) ON DELETE RESTRICT,
    FOREIGN KEY (term_id) REFERENCES terms (id) ON DELETE RESTRICT
);

CREATE UNIQUE INDEX IF NOT EXISTS reviews_active_offering_user_idx
    ON reviews (teacher_id, course_id, term_id, user_id)
    WHERE user_id IS NOT NULL AND status IN ('PENDING_REVIEW', 'APPROVED', 'FOLDED_BY_REPORTS');

CREATE INDEX IF NOT EXISTS idx_reviews_teacher_status
    ON reviews (teacher_id, status, created_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS idx_reviews_user_time
    ON reviews (user_id, created_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS idx_reviews_status_time
    ON reviews (status, created_at DESC, id DESC);

CREATE TABLE IF NOT EXISTS review_likes (
    review_id  TEXT NOT NULL,
    user_id    TEXT NOT NULL,
    created_at INTEGER NOT NULL,
    PRIMARY KEY (review_id, user_id),
    FOREIGN KEY (review_id) REFERENCES reviews (id) ON DELETE CASCADE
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
    FOREIGN KEY (review_id) REFERENCES reviews (id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS offering_rating_stats (
    teacher_id                 TEXT NOT NULL,
    course_id                  TEXT NOT NULL,
    term_id                    TEXT NOT NULL,
    review_count               INTEGER NOT NULL DEFAULT 0,
    independent_reviewer_count INTEGER NOT NULL DEFAULT 0,
    rating_public              INTEGER NOT NULL DEFAULT 0 CHECK (rating_public IN (0, 1)),
    overall_score              REAL,
    avg_attendance             REAL,
    avg_grading                REAL,
    avg_effort                 REAL,
    avg_workload               REAL,
    avg_approachability        REAL,
    avg_teaching               REAL,
    updated_at                 INTEGER NOT NULL,
    PRIMARY KEY (teacher_id, course_id, term_id),
    FOREIGN KEY (teacher_id) REFERENCES teachers (id) ON DELETE CASCADE,
    FOREIGN KEY (course_id) REFERENCES courses (id) ON DELETE CASCADE,
    FOREIGN KEY (term_id) REFERENCES terms (id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS review_rate_limits (
    user_id           TEXT PRIMARY KEY,
    window_started_at INTEGER NOT NULL,
    window_count      INTEGER NOT NULL DEFAULT 0,
    day_bucket        TEXT NOT NULL,
    day_count         INTEGER NOT NULL DEFAULT 0,
    last_submitted_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS governance_requests (
    id                 TEXT PRIMARY KEY,
    request_type       TEXT NOT NULL CHECK (request_type IN ('teacher_profile_correction', 'course_offering_correction', 'review_report', 'review_withdrawal')),
    requester_user_id  TEXT,
    requester_kind     TEXT NOT NULL,
    target_teacher_id  TEXT,
    target_course_id   TEXT,
    target_offering_id TEXT,
    target_review_id   TEXT,
    statement          TEXT NOT NULL,
    evidence_summary   TEXT NOT NULL DEFAULT '',
    status             TEXT NOT NULL CHECK (status IN ('submitted', 'triaged', 'in_review', 'accepted', 'rejected', 'withdrawn', 'completed')),
    resolution         TEXT NOT NULL DEFAULT '',
    created_at         INTEGER NOT NULL,
    updated_at         INTEGER NOT NULL,
    resolved_at        INTEGER
);

CREATE INDEX IF NOT EXISTS idx_gov_status
    ON governance_requests (status, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_gov_user
    ON governance_requests (requester_user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS governance_events (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    request_id  TEXT NOT NULL,
    actor_type  TEXT NOT NULL,
    actor_id    TEXT NOT NULL,
    action      TEXT NOT NULL,
    from_status TEXT NOT NULL DEFAULT '',
    to_status   TEXT NOT NULL DEFAULT '',
    note        TEXT NOT NULL DEFAULT '',
    created_at  INTEGER NOT NULL,
    FOREIGN KEY (request_id) REFERENCES governance_requests (id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_gov_events_req
    ON governance_events (request_id, id);

CREATE TABLE IF NOT EXISTS data_corrections (
    id             INTEGER PRIMARY KEY AUTOINCREMENT,
    request_id     TEXT UNIQUE,
    actor_hub_user TEXT NOT NULL,
    target_type    TEXT NOT NULL CHECK (target_type IN ('teacher', 'course', 'offering')),
    target_id      TEXT NOT NULL,
    action         TEXT NOT NULL CHECK (action IN ('update', 'add', 'remove')),
    before_json    TEXT NOT NULL,
    after_json     TEXT NOT NULL,
    source_basis   TEXT NOT NULL,
    created_at     INTEGER NOT NULL,
    FOREIGN KEY (request_id) REFERENCES governance_requests (id) ON DELETE SET NULL
);

CREATE TABLE IF NOT EXISTS correction_pins (
    target_table         TEXT NOT NULL CHECK (target_table IN ('teachers', 'courses', 'course_offerings')),
    target_id            TEXT NOT NULL,
    field_name           TEXT NOT NULL,
    request_id           TEXT,
    corrected_value_json TEXT NOT NULL,
    applied_at           INTEGER NOT NULL,
    PRIMARY KEY (target_table, target_id, field_name),
    FOREIGN KEY (request_id) REFERENCES governance_requests (id) ON DELETE SET NULL
);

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

CREATE TABLE IF NOT EXISTS system_settings (
    key        TEXT PRIMARY KEY,
    value      TEXT NOT NULL,
    updated_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS admin_audit_logs (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    actor       TEXT NOT NULL,
    action      TEXT NOT NULL,
    target_type TEXT NOT NULL,
    target_id   TEXT NOT NULL,
    result      TEXT NOT NULL,
    created_at  INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_audit_time
    ON admin_audit_logs (created_at DESC, id DESC);

CREATE TRIGGER IF NOT EXISTS trg_audit_no_update
    BEFORE UPDATE ON admin_audit_logs
BEGIN
    SELECT RAISE(ABORT, 'admin_audit_logs is append-only');
END;

CREATE TRIGGER IF NOT EXISTS trg_audit_no_delete
    BEFORE DELETE ON admin_audit_logs
BEGIN
    SELECT RAISE(ABORT, 'admin_audit_logs is append-only');
END;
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
			"service_mode":                  string(domain.ServiceModeNormal),
			"comments_enabled":              "false",
			"public_comments_visible":       "false",
			"comment_max_length":            strconv.Itoa(config.DefaultCommentMaxLength),
			"min_independent_reviews":       strconv.Itoa(config.DefaultMinIndependentReviews),
			"report_fold_threshold":         strconv.Itoa(config.DefaultReportFoldThreshold),
			"review_rate_seconds":           strconv.Itoa(config.DefaultReviewRateSeconds),
			"review_daily_limit":            strconv.Itoa(config.DefaultReviewDailyLimit),
			"offering_burst_window_minutes": strconv.Itoa(config.DefaultOfferingBurstWindowMin),
			"offering_burst_unique_users":   strconv.Itoa(config.DefaultOfferingBurstUsers),
			"catalog_version":               "1",
		}
		for k, v := range defaults {
			if _, err := tx.ExecContext(ctx,
				`INSERT OR IGNORE INTO system_settings (key, value, updated_at) VALUES (?, ?, ?)`,
				k, v, now,
			); err != nil {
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
			`ALTER TABLE reviews ADD COLUMN assessment_mode TEXT CHECK (assessment_mode IS NULL OR assessment_mode IN ('PROCESS_ONLY', 'FINAL_CLOSED', 'FINAL_OPEN', 'FINAL_SEMI_OPEN'))`,
		); err != nil {
			_ = tx.Rollback()
			return fmt.Errorf("migration v2 alter reviews: %w", err)
		}
		now := time.Now().Unix()
		if _, err := tx.ExecContext(ctx,
			`INSERT OR IGNORE INTO system_settings (key, value, updated_at) VALUES ('auto_approve_score_only', 'true', ?)`,
			now,
		); err != nil {
			_ = tx.Rollback()
			return fmt.Errorf("migration v2 seed auto_approve_score_only: %w", err)
		}
		if _, err := tx.ExecContext(ctx, `INSERT INTO schema_migrations (version, applied_at) VALUES (2, ?)`, now); err != nil {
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
		hasSubnetHash, err := s.tableHasColumn(ctx, "reviews", "subnet_hash")
		if err != nil {
			return fmt.Errorf("migration v3 check subnet_hash: %w", err)
		}
		tx, err := s.writeDB.BeginTx(ctx, nil)
		if err != nil {
			return err
		}
		if !hasSubnetHash {
			if _, err := tx.ExecContext(ctx, `ALTER TABLE reviews ADD COLUMN subnet_hash TEXT NOT NULL DEFAULT ''`); err != nil {
				_ = tx.Rollback()
				return fmt.Errorf("migration v3 alter reviews: %w", err)
			}
		}
		if _, err := tx.ExecContext(ctx, `CREATE INDEX IF NOT EXISTS idx_reviews_teacher_subnet_created ON reviews(teacher_id, subnet_hash, created_at)`); err != nil {
			_ = tx.Rollback()
			return fmt.Errorf("migration v3 index: %w", err)
		}
		now := time.Now().Unix()
		v3Defaults := map[string]string{
			"pow_required":             "true",
			"pow_difficulty":           "16",
			"new_account_review_hours": "24",
		}
		for k, v := range v3Defaults {
			if _, err := tx.ExecContext(ctx,
				`INSERT OR IGNORE INTO system_settings (key, value, updated_at) VALUES (?, ?, ?)`,
				k, v, now,
			); err != nil {
				_ = tx.Rollback()
				return fmt.Errorf("migration v3 seed %s: %w", k, err)
			}
		}
		if _, err := tx.ExecContext(ctx, `INSERT INTO schema_migrations (version, applied_at) VALUES (3, ?)`, now); err != nil {
			_ = tx.Rollback()
			return err
		}
		if err := tx.Commit(); err != nil {
			return err
		}
	}
	return s.installPurgeGuards(ctx)
}

// PurgeUser commits USER_PURGED in the same transaction as the cleanup.
// The append-only record fences writes even from previously authenticated requests.
func (s *Store) installPurgeGuards(ctx context.Context) error {
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer func() { _ = tx.Rollback() }()
	if _, err := tx.ExecContext(ctx, `CREATE INDEX IF NOT EXISTS idx_purged_users
		ON admin_audit_logs (target_id) WHERE action = 'USER_PURGED' AND target_type = 'user' AND result = 'OK'`); err != nil {
		return err
	}
	for table, column := range map[string]string{
		"reviews":             "user_id",
		"review_likes":        "user_id",
		"review_rate_limits":  "user_id",
		"review_reports":      "reporter_user_id",
		"governance_requests": "requester_user_id",
	} {
		stmt := fmt.Sprintf(`CREATE TRIGGER IF NOT EXISTS trg_%s_purged_user
			BEFORE INSERT ON %s WHEN EXISTS (
				SELECT 1 FROM admin_audit_logs WHERE target_id = NEW.%s
				AND action = 'USER_PURGED' AND target_type = 'user' AND result = 'OK'
			)
			BEGIN SELECT RAISE(ABORT, 'community account removed'); END;`, table, table, column)
		if _, err := tx.ExecContext(ctx, stmt); err != nil {
			return err
		}
	}
	if _, err := tx.ExecContext(ctx, `INSERT OR IGNORE INTO schema_migrations (version, applied_at) VALUES (4, ?)`, time.Now().Unix()); err != nil {
		return err
	}
	return tx.Commit()
}

func (s *Store) tableHasColumn(ctx context.Context, table, column string) (bool, error) {
	rows, err := s.writeDB.QueryContext(ctx, fmt.Sprintf("PRAGMA table_info(%s)", table))
	if err != nil {
		return false, err
	}
	defer rows.Close()
	for rows.Next() {
		var cid int
		var name, ctype string
		var notNull, pk int
		var dflt any
		if err := rows.Scan(&cid, &name, &ctype, &notNull, &dflt, &pk); err != nil {
			return false, err
		}
		if name == column {
			return true, nil
		}
	}
	return false, rows.Err()
}
