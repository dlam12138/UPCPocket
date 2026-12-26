package store

import (
	"context"
	"database/sql"
	"errors"
	"fmt"
	"strconv"
	"time"

	"github.com/dlam12138/UPCPocket/services/dining/internal/config"
	"github.com/dlam12138/UPCPocket/services/dining/internal/domain"
)

type BlockedWord struct {
	ID             int64               `json:"id"`
	WordNormalized string              `json:"word"`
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

type AuditLog struct {
	ID         int64  `json:"id"`
	Action     string `json:"action"`
	TargetType string `json:"targetType"`
	TargetID   string `json:"targetId"`
	Result     string `json:"result"`
	CreatedAt  int64  `json:"createdAt"`
}

type SystemSettings struct {
	ServiceMode         domain.ServiceMode `json:"serviceMode"`
	PoWDifficulty       int                `json:"powDifficulty"`
	SMTPDailyCap        int                `json:"smtpDailyCap"`
	ReportFoldThreshold int                `json:"reportFoldThreshold"`
	ImageModDailyCap    int                `json:"imageModDailyCap"`
	ImageModMonthlyCap  int                `json:"imageModMonthlyCap"`
}

type OverviewStats struct {
	StallCount         int            `json:"stallCount"`
	UserCount          int            `json:"userCount"`
	PublishedReviews   int            `json:"publishedReviews"`
	PendingReviews     int            `json:"pendingReviews"`
	FoldedReviews      int            `json:"foldedReviews"`
	LastHourReviews    int            `json:"lastHourReviews"`
	SMTPUsedToday      int            `json:"smtpUsedToday"`
	ImageModUsedToday  int            `json:"imageModUsedToday"`
	ImageModUsedMonth  int            `json:"imageModUsedMonth"`
	CatalogDiskBytes   int64          `json:"catalogDiskBytes"`
	CatalogDiskQuota   int64          `json:"catalogDiskQuota"`
	ReviewDiskBytes    int64          `json:"reviewDiskBytes"`
	ReviewDiskQuota    int64          `json:"reviewDiskQuota"`
	Settings           SystemSettings `json:"settings"`
}

func (s *Store) GetSettings(ctx context.Context) (SystemSettings, error) {
	rows, err := s.readDB.QueryContext(ctx, `SELECT key, value FROM system_settings`)
	if err != nil {
		return SystemSettings{}, err
	}
	defer rows.Close()
	m := make(map[string]string)
	for rows.Next() {
		var k, v string
		if err := rows.Scan(&k, &v); err != nil {
			return SystemSettings{}, err
		}
		m[k] = v
	}
	out := SystemSettings{
		ServiceMode:         domain.ServiceModeNormal,
		PoWDifficulty:       config.DefaultPoWDifficulty,
		SMTPDailyCap:        config.DefaultSMTPDailyCap,
		ReportFoldThreshold: config.DefaultReportFoldThreshold,
		ImageModDailyCap:    config.DefaultImageModDailyCap,
		ImageModMonthlyCap:  config.DefaultImageModMonthlyCap,
	}
	if v := domain.ServiceMode(m["service_mode"]); v.Valid() {
		out.ServiceMode = v
	}
	if n, err := strconv.Atoi(m["pow_difficulty"]); err == nil && n >= 8 && n <= 26 {
		out.PoWDifficulty = n
	}
	if n, err := strconv.Atoi(m["smtp_daily_cap"]); err == nil && n >= 0 {
		out.SMTPDailyCap = n
	}
	if n, err := strconv.Atoi(m["report_fold_threshold"]); err == nil && n >= 1 {
		out.ReportFoldThreshold = n
	}
	if n, err := strconv.Atoi(m["image_mod_daily_cap"]); err == nil && n >= 0 {
		out.ImageModDailyCap = n
	}
	if n, err := strconv.Atoi(m["image_mod_monthly_cap"]); err == nil && n >= 0 {
		out.ImageModMonthlyCap = n
	}
	return out, rows.Err()
}

func (s *Store) UpdateSettings(ctx context.Context, st SystemSettings, now int64) error {
	if !st.ServiceMode.Valid() {
		return fmt.Errorf("invalid service mode")
	}
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer func() { _ = tx.Rollback() }()
	pairs := map[string]string{
		"service_mode":          string(st.ServiceMode),
		"pow_difficulty":        strconv.Itoa(st.PoWDifficulty),
		"smtp_daily_cap":        strconv.Itoa(st.SMTPDailyCap),
		"report_fold_threshold": strconv.Itoa(st.ReportFoldThreshold),
		"image_mod_daily_cap":   strconv.Itoa(st.ImageModDailyCap),
		"image_mod_monthly_cap": strconv.Itoa(st.ImageModMonthlyCap),
	}
	for k, v := range pairs {
		if _, err := tx.ExecContext(ctx,
			`INSERT INTO system_settings (key, value, updated_at) VALUES (?, ?, ?)
			 ON CONFLICT(key) DO UPDATE SET value = excluded.value, updated_at = excluded.updated_at`,
			k, v, now,
		); err != nil {
			return err
		}
	}
	return tx.Commit()
}

func (s *Store) GetOverviewStats(ctx context.Context, now int64, catalogBytes, catalogQuota, reviewBytes, reviewQuota int64) (OverviewStats, error) {
	settings, err := s.GetSettings(ctx)
	if err != nil {
		return OverviewStats{}, err
	}
	out := OverviewStats{
		CatalogDiskBytes: catalogBytes,
		CatalogDiskQuota: catalogQuota,
		ReviewDiskBytes:  reviewBytes,
		ReviewDiskQuota:  reviewQuota,
		Settings:         settings,
	}
	_ = s.readDB.QueryRowContext(ctx, `SELECT COUNT(*) FROM stalls`).Scan(&out.StallCount)
	_ = s.readDB.QueryRowContext(ctx, `SELECT COUNT(*) FROM users`).Scan(&out.UserCount)
	_ = s.readDB.QueryRowContext(ctx, `SELECT COUNT(*) FROM reviews WHERE status = 'PUBLISHED'`).Scan(&out.PublishedReviews)
	_ = s.readDB.QueryRowContext(ctx, `SELECT COUNT(*) FROM reviews WHERE status = 'PENDING_REVIEW'`).Scan(&out.PendingReviews)
	_ = s.readDB.QueryRowContext(ctx, `SELECT COUNT(*) FROM reviews WHERE status = 'FOLDED_BY_REPORTS'`).Scan(&out.FoldedReviews)
	_ = s.readDB.QueryRowContext(ctx, `SELECT COUNT(*) FROM reviews WHERE created_at >= ? AND status != 'REMOVED'`, now-3600).Scan(&out.LastHourReviews)

	ts := time.Unix(now, 0).UTC()
	out.SMTPUsedToday, _ = s.GetQuotaUsage(ctx, "smtp:"+ts.Format("2006-01-02"))
	out.ImageModUsedToday, _ = s.GetQuotaUsage(ctx, "imgmod:"+ts.Format("2006-01-02"))
	out.ImageModUsedMonth, _ = s.GetQuotaUsage(ctx, "imgmod_m:"+ts.Format("2006-01"))
	return out, nil
}

func (s *Store) AdminListReviews(ctx context.Context, statusFilter string, limit int) ([]ReviewRecord, error) {
	if limit <= 0 || limit > 100 {
		limit = 50
	}
	var rows *sql.Rows
	var err error
	if statusFilter != "" && domain.ReviewStatus(statusFilter).Valid() {
		rows, err = s.readDB.QueryContext(ctx,
			`SELECT r.id, r.stall_id, st.short_name, r.user_id, u.nickname,
			        r.taste_score, r.value_score, r.speed_score, r.overall_score,
			        r.content, r.spent_yuan, r.recommended_dish, r.status, r.moderation_reason,
			        r.like_count, r.report_count, r.created_at, r.updated_at
			 FROM reviews r
			 JOIN users u ON u.id = r.user_id
			 JOIN stalls st ON st.id = r.stall_id
			 WHERE r.status = ?
			 ORDER BY r.updated_at DESC, r.id DESC
			 LIMIT ?`,
			statusFilter, limit,
		)
	} else {
		rows, err = s.readDB.QueryContext(ctx,
			`SELECT r.id, r.stall_id, st.short_name, r.user_id, u.nickname,
			        r.taste_score, r.value_score, r.speed_score, r.overall_score,
			        r.content, r.spent_yuan, r.recommended_dish, r.status, r.moderation_reason,
			        r.like_count, r.report_count, r.created_at, r.updated_at
			 FROM reviews r
			 JOIN users u ON u.id = r.user_id
			 JOIN stalls st ON st.id = r.stall_id
			 WHERE r.status IN ('PENDING_REVIEW', 'FOLDED_BY_REPORTS', 'PUBLISHED')
			 ORDER BY r.updated_at DESC, r.id DESC
			 LIMIT ?`,
			limit,
		)
	}
	if err != nil {
		return nil, err
	}
	items, err := scanReviewRows(rows, "")
	_ = rows.Close()
	if err != nil {
		return nil, err
	}
	if err := s.hydrateReviews(ctx, items, "", true); err != nil {
		return nil, err
	}
	return items, nil
}

// AdminActOnReview executes APPROVE, REJECT, REMOVE, or RESTORE and recalculates stall aggregates in one tx.
func (s *Store) AdminActOnReview(ctx context.Context, reviewID, action string, now int64) (domain.ReviewStatus, []string, error) {
	var target domain.ReviewStatus
	deleteImages := false
	reason := "ADMIN_" + action
	switch action {
	case "APPROVE", "RESTORE":
		target = domain.ReviewStatusPublished
	case "REJECT":
		target = domain.ReviewStatusRejected
		deleteImages = true
	case "REMOVE":
		target = domain.ReviewStatusRemoved
		deleteImages = true
	default:
		return "", nil, fmt.Errorf("unsupported action: %s", action)
	}

	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return "", nil, err
	}
	defer func() { _ = tx.Rollback() }()

	var stallID string
	err = tx.QueryRowContext(ctx, `SELECT stall_id FROM reviews WHERE id = ?`, reviewID).Scan(&stallID)
	if errors.Is(err, sql.ErrNoRows) {
		return "", nil, ErrReviewNotFound
	}
	if err != nil {
		return "", nil, err
	}

	var paths []string
	if deleteImages {
		paths, err = collectAndDeleteReviewImagesTx(ctx, tx, reviewID)
		if err != nil {
			return "", nil, err
		}
	}
	if _, err := tx.ExecContext(ctx,
		`UPDATE reviews SET status = ?, moderation_reason = ?, updated_at = ? WHERE id = ?`,
		string(target), reason, now, reviewID,
	); err != nil {
		return "", nil, err
	}
	if _, err := recalcStallAggregatesTx(ctx, tx, stallID, now); err != nil {
		return "", nil, err
	}
	if err := tx.Commit(); err != nil {
		return "", nil, err
	}
	return target, paths, nil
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

func (s *Store) AddBlockedWord(ctx context.Context, wordNorm string, sev domain.WordSeverity, note string, now int64) (BlockedWord, error) {
	res, err := s.writeDB.ExecContext(ctx,
		`INSERT INTO blocked_words (word_normalized, severity, note, created_at)
		 VALUES (?, ?, ?, ?)
		 ON CONFLICT(word_normalized) DO UPDATE SET severity = excluded.severity, note = excluded.note`,
		wordNorm, string(sev), note, now,
	)
	if err != nil {
		return BlockedWord{}, err
	}
	id, _ := res.LastInsertId()
	return BlockedWord{ID: id, WordNormalized: wordNorm, Severity: sev, Note: note, CreatedAt: now}, nil
}

func (s *Store) DeleteBlockedWord(ctx context.Context, id int64) error {
	_, err := s.writeDB.ExecContext(ctx, `DELETE FROM blocked_words WHERE id = ?`, id)
	return err
}

func (s *Store) ListSourceBans(ctx context.Context, now int64) ([]SourceBan, error) {
	rows, err := s.readDB.QueryContext(ctx,
		`SELECT target_hash, scope, reason, expires_at, created_at
		 FROM source_bans WHERE expires_at > ? ORDER BY created_at DESC`,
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

func (s *Store) UpsertSourceBan(ctx context.Context, b SourceBan) error {
	_, err := s.writeDB.ExecContext(ctx,
		`INSERT INTO source_bans (target_hash, scope, reason, expires_at, created_at)
		 VALUES (?, ?, ?, ?, ?)
		 ON CONFLICT(target_hash) DO UPDATE SET scope = excluded.scope, reason = excluded.reason, expires_at = excluded.expires_at`,
		b.TargetHash, string(b.Scope), b.Reason, b.ExpiresAt, b.CreatedAt,
	)
	return err
}

func (s *Store) DeleteSourceBan(ctx context.Context, targetHash string) error {
	_, err := s.writeDB.ExecContext(ctx, `DELETE FROM source_bans WHERE target_hash = ?`, targetHash)
	return err
}

func (s *Store) IsSourceBanned(ctx context.Context, ipHash, subnetHash string, now int64) (bool, error) {
	var ok int
	err := s.readDB.QueryRowContext(ctx,
		`SELECT 1 FROM source_bans WHERE expires_at > ? AND target_hash IN (?, ?) LIMIT 1`,
		now, ipHash, subnetHash,
	).Scan(&ok)
	if errors.Is(err, sql.ErrNoRows) {
		return false, nil
	}
	return err == nil, err
}

func (s *Store) AppendAuditLog(ctx context.Context, action, targetType, targetID, result string, now int64) {
	_, _ = s.writeDB.ExecContext(ctx,
		`INSERT INTO admin_audit_logs (action, target_type, target_id, result, created_at) VALUES (?, ?, ?, ?, ?)`,
		action, targetType, targetID, result, now,
	)
}

func (s *Store) ListAuditLogs(ctx context.Context, limit int) ([]AuditLog, error) {
	if limit <= 0 || limit > 200 {
		limit = 50
	}
	rows, err := s.readDB.QueryContext(ctx,
		`SELECT id, action, target_type, target_id, result, created_at
		 FROM admin_audit_logs ORDER BY id DESC LIMIT ?`,
		limit,
	)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]AuditLog, 0)
	for rows.Next() {
		var a AuditLog
		if err := rows.Scan(&a.ID, &a.Action, &a.TargetType, &a.TargetID, &a.Result, &a.CreatedAt); err != nil {
			return nil, err
		}
		out = append(out, a)
	}
	return out, rows.Err()
}
