package store

import (
	"context"
	"database/sql"
	"errors"
	"strconv"
	"strings"

	"github.com/dlam12138/UPCPocket/services/course-eval/internal/config"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/domain"
)

type SystemSettings struct {
	ServiceMode                domain.ServiceMode `json:"serviceMode"`
	CommentsEnabled            bool               `json:"commentsEnabled"`
	PublicCommentsVisible      bool               `json:"publicCommentsVisible"`
	AutoApproveScoreOnly       bool               `json:"autoApproveScoreOnly"`
	PowRequired                bool               `json:"powRequired"`
	PowDifficulty              int                `json:"powDifficulty"`
	NewAccountReviewHours      int                `json:"newAccountReviewHours"`
	CommentMaxLength           int                `json:"commentMaxLength"`
	MinIndependentReviews      int                `json:"minIndependentReviews"`
	ReportFoldThreshold        int                `json:"reportFoldThreshold"`
	ReviewRateSeconds          int                `json:"reviewRateSeconds"`
	ReviewDailyLimit           int                `json:"reviewDailyLimit"`
	OfferingBurstWindowMinutes int                `json:"offeringBurstWindowMinutes"`
	OfferingBurstUniqueUsers   int                `json:"offeringBurstUniqueUsers"`
	CatalogVersion             int64              `json:"catalogVersion"`
}

type BlockedWord struct {
	ID             int64               `json:"id"`
	WordNormalized string              `json:"wordNormalized"`
	Severity       domain.WordSeverity `json:"severity"`
	Note           string              `json:"note"`
	CreatedAt      int64               `json:"createdAt"`
}

type SourceBan struct {
	TargetHash string          `json:"targetHash"`
	Scope      domain.BanScope `json:"scope"`
	Reason     string          `json:"reason"`
	ExpiresAt  int64           `json:"expiresAt"`
	CreatedAt  int64           `json:"createdAt"`
}

type AuditLogEntry struct {
	ID         int64  `json:"id"`
	Actor      string `json:"actor"`
	Action     string `json:"action"`
	TargetType string `json:"targetType"`
	TargetID   string `json:"targetId"`
	Result     string `json:"result"`
	CreatedAt  int64  `json:"createdAt"`
}

type OverviewStats struct {
	CollegeCount         int            `json:"collegeCount"`
	TeacherCount         int            `json:"teacherCount"`
	CourseCount          int            `json:"courseCount"`
	OfferingCount        int            `json:"offeringCount"`
	ApprovedReviews      int            `json:"approvedReviews"`
	PendingReviews       int            `json:"pendingReviews"`
	FoldedReviews        int            `json:"foldedReviews"`
	PendingGovernance    int            `json:"pendingGovernance"`
	LastHourReviews      int            `json:"lastHourReviews"`
	Settings             SystemSettings `json:"settings"`
}

func defaultSettings() SystemSettings {
	return SystemSettings{
		ServiceMode:                domain.ServiceModeNormal,
		CommentsEnabled:            false,
		PublicCommentsVisible:      false,
		AutoApproveScoreOnly:       true,
		PowRequired:                true,
		PowDifficulty:              16,
		NewAccountReviewHours:      24,
		CommentMaxLength:           config.DefaultCommentMaxLength,
		MinIndependentReviews:      config.DefaultMinIndependentReviews,
		ReportFoldThreshold:        config.DefaultReportFoldThreshold,
		ReviewRateSeconds:          config.DefaultReviewRateSeconds,
		ReviewDailyLimit:           config.DefaultReviewDailyLimit,
		OfferingBurstWindowMinutes: config.DefaultOfferingBurstWindowMin,
		OfferingBurstUniqueUsers:   config.DefaultOfferingBurstUsers,
		CatalogVersion:             1,
	}
}

func (s *Store) GetSettings(ctx context.Context) (SystemSettings, error) {
	out := defaultSettings()
	rows, err := s.readDB.QueryContext(ctx, `SELECT key, value FROM system_settings`)
	if err != nil {
		return out, err
	}
	defer rows.Close()
	for rows.Next() {
		var k, v string
		if err := rows.Scan(&k, &v); err != nil {
			return out, err
		}
		switch k {
		case "service_mode":
			if m := domain.ServiceMode(v); m.Valid() {
				out.ServiceMode = m
			}
		case "comments_enabled":
			out.CommentsEnabled = v == "true" || v == "1"
		case "public_comments_visible":
			out.PublicCommentsVisible = v == "true" || v == "1"
		case "auto_approve_score_only":
			out.AutoApproveScoreOnly = v == "true" || v == "1"
		case "pow_required":
			out.PowRequired = v == "true" || v == "1"
		case "pow_difficulty":
			if n, err := strconv.Atoi(v); err == nil && n >= 10 && n <= 24 {
				out.PowDifficulty = n
			}
		case "new_account_review_hours":
			if n, err := strconv.Atoi(v); err == nil && n >= 0 && n <= 720 {
				out.NewAccountReviewHours = n
			}
		case "comment_max_length":
			if n, err := strconv.Atoi(v); err == nil && n >= 50 && n <= 2000 {
				out.CommentMaxLength = n
			}
		case "min_independent_reviews":
			if n, err := strconv.Atoi(v); err == nil && n >= 1 && n <= 100 {
				out.MinIndependentReviews = n
			}
		case "report_fold_threshold":
			if n, err := strconv.Atoi(v); err == nil && n >= 1 && n <= 50 {
				out.ReportFoldThreshold = n
			}
		case "review_rate_seconds":
			if n, err := strconv.Atoi(v); err == nil && n >= 0 && n <= 3600 {
				out.ReviewRateSeconds = n
			}
		case "review_daily_limit":
			if n, err := strconv.Atoi(v); err == nil && n >= 1 && n <= 200 {
				out.ReviewDailyLimit = n
			}
		case "offering_burst_window_minutes":
			if n, err := strconv.Atoi(v); err == nil && n >= 1 && n <= 1440 {
				out.OfferingBurstWindowMinutes = n
			}
		case "offering_burst_unique_users":
			if n, err := strconv.Atoi(v); err == nil && n >= 2 && n <= 100 {
				out.OfferingBurstUniqueUsers = n
			}
		case "catalog_version":
			if n, err := strconv.ParseInt(v, 10, 64); err == nil && n >= 1 {
				out.CatalogVersion = n
			}
		}
	}
	return out, rows.Err()
}

func (s *Store) UpdateSettings(ctx context.Context, next SystemSettings, actor string, now int64) (SystemSettings, bool, error) {
	if !next.ServiceMode.Valid() {
		return SystemSettings{}, false, domain.ErrValidationFailed
	}
	if next.CommentMaxLength < 50 || next.CommentMaxLength > 2000 ||
		next.PowDifficulty < 10 || next.PowDifficulty > 24 ||
		next.NewAccountReviewHours < 0 || next.NewAccountReviewHours > 720 ||
		next.MinIndependentReviews < 1 || next.MinIndependentReviews > 100 ||
		next.ReportFoldThreshold < 1 || next.ReportFoldThreshold > 50 ||
		next.ReviewRateSeconds < 0 || next.ReviewRateSeconds > 3600 ||
		next.ReviewDailyLimit < 1 || next.ReviewDailyLimit > 200 ||
		next.OfferingBurstWindowMinutes < 1 || next.OfferingBurstWindowMinutes > 1440 ||
		next.OfferingBurstUniqueUsers < 2 || next.OfferingBurstUniqueUsers > 100 {
		return SystemSettings{}, false, domain.ErrValidationFailed
	}

	prev, err := s.GetSettings(ctx)
	if err != nil {
		return SystemSettings{}, false, err
	}
	needRebuild := prev.MinIndependentReviews != next.MinIndependentReviews ||
		prev.PublicCommentsVisible != next.PublicCommentsVisible ||
		prev.AutoApproveScoreOnly != next.AutoApproveScoreOnly ||
		prev.PowRequired != next.PowRequired ||
		prev.PowDifficulty != next.PowDifficulty

	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return SystemSettings{}, false, err
	}
	defer func() { _ = tx.Rollback() }()

	pairs := map[string]string{
		"service_mode":                  string(next.ServiceMode),
		"comments_enabled":              strconv.FormatBool(next.CommentsEnabled),
		"public_comments_visible":       strconv.FormatBool(next.PublicCommentsVisible),
		"auto_approve_score_only":       strconv.FormatBool(next.AutoApproveScoreOnly),
		"pow_required":                  strconv.FormatBool(next.PowRequired),
		"pow_difficulty":                strconv.Itoa(next.PowDifficulty),
		"new_account_review_hours":      strconv.Itoa(next.NewAccountReviewHours),
		"comment_max_length":            strconv.Itoa(next.CommentMaxLength),
		"min_independent_reviews":       strconv.Itoa(next.MinIndependentReviews),
		"report_fold_threshold":         strconv.Itoa(next.ReportFoldThreshold),
		"review_rate_seconds":           strconv.Itoa(next.ReviewRateSeconds),
		"review_daily_limit":            strconv.Itoa(next.ReviewDailyLimit),
		"offering_burst_window_minutes": strconv.Itoa(next.OfferingBurstWindowMinutes),
		"offering_burst_unique_users":   strconv.Itoa(next.OfferingBurstUniqueUsers),
	}
	for k, v := range pairs {
		if _, err := tx.ExecContext(ctx,
			`INSERT INTO system_settings (key, value, updated_at) VALUES (?, ?, ?)
			 ON CONFLICT(key) DO UPDATE SET value = excluded.value, updated_at = excluded.updated_at`,
			k, v, now,
		); err != nil {
			return SystemSettings{}, false, err
		}
	}
	if prev.MinIndependentReviews != next.MinIndependentReviews {
		if err := rebuildAllPublicRatingsTx(ctx, tx, next.MinIndependentReviews, now); err != nil {
			return SystemSettings{}, false, err
		}
	}
	if needRebuild {
		if _, err := bumpCatalogVersionTx(ctx, tx, now); err != nil {
			return SystemSettings{}, false, err
		}
	}
	if err := insertAuditTx(ctx, tx, actor, "UPDATE_SETTINGS", "settings", "global", "OK", now); err != nil {
		return SystemSettings{}, false, err
	}
	if err := tx.Commit(); err != nil {
		return SystemSettings{}, false, err
	}
	saved, err := s.GetSettings(ctx)
	return saved, needRebuild, err
}

func bumpCatalogVersionTx(ctx context.Context, tx *sql.Tx, now int64) (int64, error) {
	var raw string
	err := tx.QueryRowContext(ctx, `SELECT value FROM system_settings WHERE key = 'catalog_version'`).Scan(&raw)
	var cur int64 = 1
	if err == nil {
		if n, perr := strconv.ParseInt(raw, 10, 64); perr == nil && n >= 1 {
			cur = n
		}
	} else if !errors.Is(err, sql.ErrNoRows) {
		return 0, err
	}
	next := cur + 1
	if _, err := tx.ExecContext(ctx,
		`INSERT INTO system_settings (key, value, updated_at) VALUES ('catalog_version', ?, ?)
		 ON CONFLICT(key) DO UPDATE SET value = excluded.value, updated_at = excluded.updated_at`,
		strconv.FormatInt(next, 10), now,
	); err != nil {
		return 0, err
	}
	return next, nil
}

func insertAuditTx(ctx context.Context, tx *sql.Tx, actor, action, targetType, targetID, result string, now int64) error {
	if strings.TrimSpace(actor) == "" {
		actor = "system"
	}
	_, err := tx.ExecContext(ctx,
		`INSERT INTO admin_audit_logs (actor, action, target_type, target_id, result, created_at)
		 VALUES (?, ?, ?, ?, ?, ?)`,
		actor, action, targetType, targetID, result, now,
	)
	return err
}

func (s *Store) GetOverviewStats(ctx context.Context, now int64) (OverviewStats, error) {
	var out OverviewStats
	settings, err := s.GetSettings(ctx)
	if err != nil {
		return out, err
	}
	out.Settings = settings
	_ = s.readDB.QueryRowContext(ctx, `SELECT COUNT(*) FROM colleges`).Scan(&out.CollegeCount)
	_ = s.readDB.QueryRowContext(ctx, `SELECT COUNT(*) FROM teachers`).Scan(&out.TeacherCount)
	_ = s.readDB.QueryRowContext(ctx, `SELECT COUNT(*) FROM courses`).Scan(&out.CourseCount)
	_ = s.readDB.QueryRowContext(ctx, `SELECT COUNT(*) FROM course_offerings`).Scan(&out.OfferingCount)
	_ = s.readDB.QueryRowContext(ctx, `SELECT COUNT(*) FROM reviews WHERE status = 'APPROVED'`).Scan(&out.ApprovedReviews)
	_ = s.readDB.QueryRowContext(ctx, `SELECT COUNT(*) FROM reviews WHERE status = 'PENDING_REVIEW'`).Scan(&out.PendingReviews)
	_ = s.readDB.QueryRowContext(ctx, `SELECT COUNT(*) FROM reviews WHERE status = 'FOLDED_BY_REPORTS'`).Scan(&out.FoldedReviews)
	_ = s.readDB.QueryRowContext(ctx, `SELECT COUNT(*) FROM governance_requests WHERE status IN ('submitted', 'triaged', 'in_review')`).Scan(&out.PendingGovernance)
	_ = s.readDB.QueryRowContext(ctx, `SELECT COUNT(*) FROM reviews WHERE created_at >= ?`, now-3600).Scan(&out.LastHourReviews)
	return out, nil
}

func (s *Store) ListBlockedWords(ctx context.Context) ([]BlockedWord, error) {
	rows, err := s.readDB.QueryContext(ctx,
		`SELECT id, word_normalized, severity, note, created_at FROM blocked_words ORDER BY id DESC`,
	)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]BlockedWord, 0)
	for rows.Next() {
		var w BlockedWord
		var sev string
		if err := rows.Scan(&w.ID, &w.WordNormalized, &sev, &w.Note, &w.CreatedAt); err != nil {
			return nil, err
		}
		w.Severity = domain.WordSeverity(sev)
		out = append(out, w)
	}
	return out, rows.Err()
}

func (s *Store) AddBlockedWord(ctx context.Context, wordNorm string, severity domain.WordSeverity, note, actor string, now int64) (BlockedWord, error) {
	if wordNorm == "" || !severity.Valid() {
		return BlockedWord{}, domain.ErrValidationFailed
	}
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return BlockedWord{}, err
	}
	defer func() { _ = tx.Rollback() }()
	res, err := tx.ExecContext(ctx,
		`INSERT INTO blocked_words (word_normalized, severity, note, created_at) VALUES (?, ?, ?, ?)
		 ON CONFLICT(word_normalized) DO UPDATE SET severity = excluded.severity, note = excluded.note`,
		wordNorm, string(severity), note, now,
	)
	if err != nil {
		return BlockedWord{}, err
	}
	id, _ := res.LastInsertId()
	if err := insertAuditTx(ctx, tx, actor, "ADD_WORD", "blocked_word", strconv.FormatInt(id, 10), string(severity), now); err != nil {
		return BlockedWord{}, err
	}
	if err := tx.Commit(); err != nil {
		return BlockedWord{}, err
	}
	return BlockedWord{ID: id, WordNormalized: wordNorm, Severity: severity, Note: note, CreatedAt: now}, nil
}

func (s *Store) DeleteBlockedWord(ctx context.Context, id int64, actor string, now int64) error {
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer func() { _ = tx.Rollback() }()
	if _, err := tx.ExecContext(ctx, `DELETE FROM blocked_words WHERE id = ?`, id); err != nil {
		return err
	}
	if err := insertAuditTx(ctx, tx, actor, "DELETE_WORD", "blocked_word", strconv.FormatInt(id, 10), "OK", now); err != nil {
		return err
	}
	return tx.Commit()
}

func (s *Store) IsSourceBanned(ctx context.Context, ipHash, subnetHash string, now int64) (bool, error) {
	var ok int
	err := s.readDB.QueryRowContext(ctx,
		`SELECT 1 FROM source_bans WHERE target_hash IN (?, ?) AND expires_at > ? LIMIT 1`,
		ipHash, subnetHash, now,
	).Scan(&ok)
	if errors.Is(err, sql.ErrNoRows) {
		return false, nil
	}
	return err == nil, err
}

func (s *Store) ListSourceBans(ctx context.Context, now int64) ([]SourceBan, error) {
	rows, err := s.readDB.QueryContext(ctx,
		`SELECT target_hash, scope, reason, expires_at, created_at FROM source_bans WHERE expires_at > ? ORDER BY created_at DESC`,
		now,
	)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]SourceBan, 0)
	for rows.Next() {
		var b SourceBan
		var scope string
		if err := rows.Scan(&b.TargetHash, &scope, &b.Reason, &b.ExpiresAt, &b.CreatedAt); err != nil {
			return nil, err
		}
		b.Scope = domain.BanScope(scope)
		out = append(out, b)
	}
	return out, rows.Err()
}

func (s *Store) AddSourceBan(ctx context.Context, targetHash string, scope domain.BanScope, reason string, expiresAt int64, actor string, now int64) error {
	if targetHash == "" || !scope.Valid() || expiresAt <= now {
		return domain.ErrValidationFailed
	}
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer func() { _ = tx.Rollback() }()
	if _, err := tx.ExecContext(ctx,
		`INSERT INTO source_bans (target_hash, scope, reason, expires_at, created_at) VALUES (?, ?, ?, ?, ?)
		 ON CONFLICT(target_hash) DO UPDATE SET scope = excluded.scope, reason = excluded.reason, expires_at = excluded.expires_at`,
		targetHash, string(scope), reason, expiresAt, now,
	); err != nil {
		return err
	}
	if err := insertAuditTx(ctx, tx, actor, "ADD_BAN", "source_ban", string(scope), "OK", now); err != nil {
		return err
	}
	return tx.Commit()
}

func (s *Store) DeleteSourceBan(ctx context.Context, targetHash, actor string, now int64) error {
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer func() { _ = tx.Rollback() }()
	if _, err := tx.ExecContext(ctx, `DELETE FROM source_bans WHERE target_hash = ?`, targetHash); err != nil {
		return err
	}
	if err := insertAuditTx(ctx, tx, actor, "DELETE_BAN", "source_ban", "hash", "OK", now); err != nil {
		return err
	}
	return tx.Commit()
}

func (s *Store) ListAuditLogs(ctx context.Context, limit int) ([]AuditLogEntry, error) {
	if limit <= 0 || limit > 200 {
		limit = 50
	}
	rows, err := s.readDB.QueryContext(ctx,
		`SELECT id, actor, action, target_type, target_id, result, created_at
		 FROM admin_audit_logs ORDER BY id DESC LIMIT ?`,
		limit,
	)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]AuditLogEntry, 0)
	for rows.Next() {
		var e AuditLogEntry
		if err := rows.Scan(&e.ID, &e.Actor, &e.Action, &e.TargetType, &e.TargetID, &e.Result, &e.CreatedAt); err != nil {
			return nil, err
		}
		out = append(out, e)
	}
	return out, rows.Err()
}
