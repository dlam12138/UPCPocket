package store

import (
	"context"
	"database/sql"
	"errors"
	"fmt"
	"strconv"
	"strings"
	"time"

	"github.com/dlam12138/UPCPocket/services/lost-found/internal/config"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/domain"
)

// RuntimeSettings holds hot-updatable global controls stored in system_settings.
type RuntimeSettings struct {
	ServiceMode         domain.ServiceMode `json:"serviceMode"`
	PoWDifficulty       int                `json:"powDifficulty"`
	ReportFoldThreshold int                `json:"reportFoldThreshold"`
	MaxPostsPerHour     int                `json:"maxPostsPerHour"`
	DiskQuotaBytes      int64              `json:"diskQuotaBytes"`
	ImageModDailyCap    int                `json:"imageModDailyCap"`
	ImageModMonthlyCap  int                `json:"imageModMonthlyCap"`
}

type AdminOverview struct {
	PublishedCount    int                `json:"publishedCount"`
	PendingCount      int                `json:"pendingCount"`
	FoldedCount       int                `json:"foldedCount"`
	PostsLastHour     int                `json:"postsLastHour"`
	DailyModUsed      int                `json:"dailyModUsed"`
	MonthlyModUsed    int                `json:"monthlyModUsed"`
	Settings          RuntimeSettings    `json:"settings"`
	DiskUsedBytes     int64              `json:"diskUsedBytes"`
	ModerationBackend string             `json:"moderationBackend"`
	ServerTime        int64              `json:"serverTime"`
}

type AdminReportSummary struct {
	ReasonCode string `json:"reasonCode"`
	DetailNote string `json:"detailNote,omitempty"`
	CreatedAt  int64  `json:"createdAt"`
}

type AdminImageView struct {
	ID       string `json:"id"`
	ThumbURL string `json:"thumbUrl"`
	FullURL  string `json:"fullUrl"`
	State    string `json:"state"`
	Provider string `json:"provider"`
}

type AdminPostView struct {
	ID               string               `json:"id"`
	Type             domain.PostType      `json:"type"`
	Campus           domain.Campus        `json:"campus"`
	Category         domain.Category      `json:"category"`
	Title            string               `json:"title"`
	Description      string               `json:"description"`
	Location         string               `json:"location"`
	Contact          string               `json:"contact,omitempty"`
	PickupLocation   string               `json:"pickupLocation,omitempty"`
	OccurredAt       string               `json:"occurredAt,omitempty"`
	Status           domain.PostStatus    `json:"status"`
	ModerationReason string               `json:"moderationReason,omitempty"`
	ReportCount      int                  `json:"reportCount"`
	IPHashPrefix     string               `json:"ipHashPrefix"`
	IPHash           string               `json:"ipHash"`
	SubnetHash       string               `json:"subnetHash"`
	Images           []AdminImageView     `json:"images"`
	Reports          []AdminReportSummary `json:"reports"`
	CreatedAt        int64                `json:"createdAt"`
	ExpiresAt        int64                `json:"expiresAt"`
}

type BlockedWord struct {
	ID             int64               `json:"id"`
	WordNormalized string              `json:"wordNormalized"`
	Severity       domain.WordSeverity `json:"severity"`
	Note           string              `json:"note,omitempty"`
	CreatedAt      int64               `json:"createdAt"`
}

type SourceBan struct {
	TargetHash string `json:"targetHash"`
	Scope      string `json:"scope"`
	Reason     string `json:"reason,omitempty"`
	ExpiresAt  int64  `json:"expiresAt"`
	CreatedAt  int64  `json:"createdAt"`
}

type AuditLogEntry struct {
	ID         int64  `json:"id"`
	Action     string `json:"action"`
	TargetType string `json:"targetType"`
	TargetID   string `json:"targetId"`
	Result     string `json:"result"`
	CreatedAt  int64  `json:"createdAt"`
}

type CachedImageDecision struct {
	SHA256    string
	Decision  string
	Label     string
	Provider  string
	ExpiresAt int64
}

func (s *Store) GetSettings(ctx context.Context) (RuntimeSettings, error) {
	rows, err := s.readDB.QueryContext(ctx, `SELECT key, value FROM system_settings`)
	if err != nil {
		return RuntimeSettings{}, err
	}
	defer rows.Close()

	cfg := RuntimeSettings{
		ServiceMode:         domain.ServiceModeNormal,
		PoWDifficulty:       config.DefaultDefaultPoWDifficulty,
		ReportFoldThreshold: config.DefaultReportFoldThreshold,
		MaxPostsPerHour:     config.DefaultMaxPostsPerHourGlobal,
		DiskQuotaBytes:      config.DefaultDiskQuotaBytes,
		ImageModDailyCap:    config.DefaultImageModDailyCap,
		ImageModMonthlyCap:  config.DefaultImageModMonthlyCap,
	}
	for rows.Next() {
		var k, v string
		if err := rows.Scan(&k, &v); err != nil {
			return RuntimeSettings{}, err
		}
		switch k {
		case "service_mode":
			if m := domain.ServiceMode(v); m.Valid() {
				cfg.ServiceMode = m
			}
		case "pow_difficulty":
			if n, err := strconv.Atoi(v); err == nil {
				cfg.PoWDifficulty = n
			}
		case "report_fold_threshold":
			if n, err := strconv.Atoi(v); err == nil {
				cfg.ReportFoldThreshold = n
			}
		case "max_posts_per_hour":
			if n, err := strconv.Atoi(v); err == nil {
				cfg.MaxPostsPerHour = n
			}
		case "disk_quota_bytes":
			if n, err := strconv.ParseInt(v, 10, 64); err == nil {
				cfg.DiskQuotaBytes = n
			}
		case "image_mod_daily_cap":
			if n, err := strconv.Atoi(v); err == nil {
				cfg.ImageModDailyCap = n
			}
		case "image_mod_monthly_cap":
			if n, err := strconv.Atoi(v); err == nil {
				cfg.ImageModMonthlyCap = n
			}
		}
	}
	return cfg, rows.Err()
}

func (s *Store) UpdateSettings(ctx context.Context, next RuntimeSettings, now int64) error {
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	pairs := map[string]string{
		"service_mode":          string(next.ServiceMode),
		"pow_difficulty":        strconv.Itoa(next.PoWDifficulty),
		"report_fold_threshold": strconv.Itoa(next.ReportFoldThreshold),
		"max_posts_per_hour":    strconv.Itoa(next.MaxPostsPerHour),
		"disk_quota_bytes":      strconv.FormatInt(next.DiskQuotaBytes, 10),
		"image_mod_daily_cap":   strconv.Itoa(next.ImageModDailyCap),
		"image_mod_monthly_cap": strconv.Itoa(next.ImageModMonthlyCap),
	}
	for k, v := range pairs {
		if _, err := tx.ExecContext(ctx, `
			INSERT INTO system_settings (key, value, updated_at) VALUES (?, ?, ?)
			ON CONFLICT(key) DO UPDATE SET value = excluded.value, updated_at = excluded.updated_at
		`, k, v, now); err != nil {
			_ = tx.Rollback()
			return err
		}
	}
	if _, err := tx.ExecContext(ctx,
		`INSERT INTO admin_audit_logs (action, target_type, target_id, result, created_at) VALUES (?, ?, ?, ?, ?)`,
		"SETTINGS_UPDATE", "SYSTEM", string(next.ServiceMode), "OK", now); err != nil {
		_ = tx.Rollback()
		return err
	}
	return tx.Commit()
}

func (s *Store) GetAdminOverview(ctx context.Context, now int64, diskUsed int64, modBackend string) (AdminOverview, error) {
	settings, err := s.GetSettings(ctx)
	if err != nil {
		return AdminOverview{}, err
	}
	var ov AdminOverview
	ov.Settings = settings
	ov.DiskUsedBytes = diskUsed
	ov.ModerationBackend = modBackend
	ov.ServerTime = now

	if err := s.readDB.QueryRowContext(ctx,
		`SELECT COUNT(*) FROM posts WHERE status = 'PUBLISHED' AND expires_at > ?`, now).Scan(&ov.PublishedCount); err != nil {
		return ov, err
	}
	if err := s.readDB.QueryRowContext(ctx,
		`SELECT COUNT(*) FROM posts WHERE status = 'PENDING_REVIEW' AND expires_at > ?`, now).Scan(&ov.PendingCount); err != nil {
		return ov, err
	}
	if err := s.readDB.QueryRowContext(ctx,
		`SELECT COUNT(*) FROM posts WHERE status = 'FOLDED_BY_REPORTS' AND expires_at > ?`, now).Scan(&ov.FoldedCount); err != nil {
		return ov, err
	}
	if err := s.readDB.QueryRowContext(ctx,
		`SELECT COUNT(*) FROM posts WHERE created_at >= ?`, now-3600).Scan(&ov.PostsLastHour); err != nil {
		return ov, err
	}
	t := time.Unix(now, 0).UTC()
	dayKey := t.Format("2006-01-02")
	monthKey := t.Format("2006-01")
	_ = s.readDB.QueryRowContext(ctx, `SELECT used_count FROM moderation_quota WHERE period_key = ?`, dayKey).Scan(&ov.DailyModUsed)
	_ = s.readDB.QueryRowContext(ctx, `SELECT used_count FROM moderation_quota WHERE period_key = ?`, monthKey).Scan(&ov.MonthlyModUsed)
	return ov, nil
}

func (s *Store) ListAdminPosts(ctx context.Context, status string, limit int, offset int) ([]AdminPostView, error) {
	if limit <= 0 || limit > 50 {
		limit = 20
	}
	if offset < 0 {
		offset = 0
	}
	var rows *sql.Rows
	var err error
	if status != "" {
		rows, err = s.readDB.QueryContext(ctx, `
			SELECT id, type, campus, category, title, description, location, contact, pickup_location,
			       occurred_at, status, moderation_reason, report_count, ip_hash, subnet_hash, created_at, expires_at
			FROM posts
			WHERE status = ?
			ORDER BY created_at DESC, id DESC
			LIMIT ? OFFSET ?
		`, status, limit, offset)
	} else {
		rows, err = s.readDB.QueryContext(ctx, `
			SELECT id, type, campus, category, title, description, location, contact, pickup_location,
			       occurred_at, status, moderation_reason, report_count, ip_hash, subnet_hash, created_at, expires_at
			FROM posts
			ORDER BY created_at DESC, id DESC
			LIMIT ? OFFSET ?
		`, limit, offset)
	}
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	var out []AdminPostView
	for rows.Next() {
		var p AdminPostView
		var t, c, cat, st string
		if err := rows.Scan(
			&p.ID, &t, &c, &cat, &p.Title, &p.Description, &p.Location, &p.Contact, &p.PickupLocation,
			&p.OccurredAt, &st, &p.ModerationReason, &p.ReportCount, &p.IPHash, &p.SubnetHash, &p.CreatedAt, &p.ExpiresAt,
		); err != nil {
			return nil, err
		}
		p.Type = domain.PostType(t)
		p.Campus = domain.Campus(c)
		p.Category = domain.Category(cat)
		p.Status = domain.PostStatus(st)
		if len(p.IPHash) >= 12 {
			p.IPHashPrefix = p.IPHash[:12]
		} else {
			p.IPHashPrefix = p.IPHash
		}
		p.Images = make([]AdminImageView, 0)
		p.Reports = make([]AdminReportSummary, 0)
		out = append(out, p)
	}
	if err := rows.Err(); err != nil {
		return nil, err
	}

	for i := range out {
		imgRows, err := s.readDB.QueryContext(ctx,
			`SELECT id, moderation_state, moderation_provider FROM post_images WHERE post_id = ? ORDER BY sort_order ASC`,
			out[i].ID)
		if err == nil {
			for imgRows.Next() {
				var img AdminImageView
				if err := imgRows.Scan(&img.ID, &img.State, &img.Provider); err == nil {
					img.ThumbURL = fmt.Sprintf("/admin/api/v1/images/%s?size=thumb", img.ID)
					img.FullURL = fmt.Sprintf("/admin/api/v1/images/%s?size=full", img.ID)
					out[i].Images = append(out[i].Images, img)
				}
			}
			_ = imgRows.Close()
		}

		if out[i].ReportCount > 0 {
			repRows, err := s.readDB.QueryContext(ctx,
				`SELECT reason_code, detail_note, created_at FROM post_reports WHERE post_id = ? ORDER BY created_at DESC LIMIT 10`,
				out[i].ID)
			if err == nil {
				for repRows.Next() {
					var rep AdminReportSummary
					if err := repRows.Scan(&rep.ReasonCode, &rep.DetailNote, &rep.CreatedAt); err == nil {
						out[i].Reports = append(out[i].Reports, rep)
					}
				}
				_ = repRows.Close()
			}
		}
	}
	return out, nil
}

// ApplyAdminPostAction transitions a post's moderation state and returns image paths to delete on REJECT/REMOVE.
func (s *Store) ApplyAdminPostAction(ctx context.Context, postID string, action domain.AdminAction, reasonCode string, now int64) ([]string, error) {
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return nil, err
	}
	var currentStatus string
	err = tx.QueryRowContext(ctx, `SELECT status FROM posts WHERE id = ?`, postID).Scan(&currentStatus)
	if errors.Is(err, sql.ErrNoRows) {
		_ = tx.Rollback()
		return nil, ErrNotFound
	}
	if err != nil {
		_ = tx.Rollback()
		return nil, err
	}

	var nextStatus domain.PostStatus
	var deleteImages bool
	switch action {
	case domain.AdminActionApprove, domain.AdminActionRestore:
		nextStatus = domain.StatusPublished
	case domain.AdminActionReject:
		nextStatus = domain.StatusRejected
		deleteImages = true
	case domain.AdminActionRemove:
		nextStatus = domain.StatusRemoved
		deleteImages = true
	default:
		_ = tx.Rollback()
		return nil, domain.ValidationError{Message: "无效的管理操作"}
	}

	var paths []string
	if deleteImages {
		paths, err = queryPostImagePathsTx(ctx, tx, postID)
		if err != nil {
			_ = tx.Rollback()
			return nil, err
		}
		if _, err := tx.ExecContext(ctx, `DELETE FROM post_images WHERE post_id = ?`, postID); err != nil {
			_ = tx.Rollback()
			return nil, err
		}
	}

	if _, err := tx.ExecContext(ctx,
		`UPDATE posts SET status = ?, moderation_reason = ?, updated_at = ? WHERE id = ?`,
		string(nextStatus), strings.TrimSpace(reasonCode), now, postID,
	); err != nil {
		_ = tx.Rollback()
		return nil, err
	}
	if _, err := tx.ExecContext(ctx,
		`INSERT INTO admin_audit_logs (action, target_type, target_id, result, created_at) VALUES (?, ?, ?, ?, ?)`,
		"POST_"+string(action), "POST", postID, string(nextStatus), now); err != nil {
		_ = tx.Rollback()
		return nil, err
	}
	if err := tx.Commit(); err != nil {
		return nil, err
	}
	return paths, nil
}

func (s *Store) ListBlockedWords(ctx context.Context) ([]BlockedWord, error) {
	rows, err := s.readDB.QueryContext(ctx,
		`SELECT id, word_normalized, severity, note, created_at FROM blocked_words ORDER BY id DESC`)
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

func (s *Store) AddBlockedWord(ctx context.Context, wordNormalized string, severity domain.WordSeverity, note string, now int64) (BlockedWord, error) {
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return BlockedWord{}, err
	}
	res, err := tx.ExecContext(ctx, `
		INSERT INTO blocked_words (word_normalized, severity, note, created_at) VALUES (?, ?, ?, ?)
		ON CONFLICT(word_normalized) DO UPDATE SET severity = excluded.severity, note = excluded.note
	`, wordNormalized, string(severity), note, now)
	if err != nil {
		_ = tx.Rollback()
		return BlockedWord{}, err
	}
	id, _ := res.LastInsertId()
	if id == 0 {
		_ = tx.QueryRowContext(ctx, `SELECT id FROM blocked_words WHERE word_normalized = ?`, wordNormalized).Scan(&id)
	}
	if _, err := tx.ExecContext(ctx,
		`INSERT INTO admin_audit_logs (action, target_type, target_id, result, created_at) VALUES (?, ?, ?, ?, ?)`,
		"WORD_UPSERT", "WORD", strconv.FormatInt(id, 10), string(severity), now); err != nil {
		_ = tx.Rollback()
		return BlockedWord{}, err
	}
	if err := tx.Commit(); err != nil {
		return BlockedWord{}, err
	}
	return BlockedWord{ID: id, WordNormalized: wordNormalized, Severity: severity, Note: note, CreatedAt: now}, nil
}

func (s *Store) DeleteBlockedWord(ctx context.Context, id int64, now int64) error {
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	res, err := tx.ExecContext(ctx, `DELETE FROM blocked_words WHERE id = ?`, id)
	if err != nil {
		_ = tx.Rollback()
		return err
	}
	if n, _ := res.RowsAffected(); n == 0 {
		_ = tx.Rollback()
		return ErrNotFound
	}
	if _, err := tx.ExecContext(ctx,
		`INSERT INTO admin_audit_logs (action, target_type, target_id, result, created_at) VALUES (?, ?, ?, ?, ?)`,
		"WORD_DELETE", "WORD", strconv.FormatInt(id, 10), "OK", now); err != nil {
		_ = tx.Rollback()
		return err
	}
	return tx.Commit()
}

func (s *Store) IsSourceBanned(ctx context.Context, ipHash, subnetHash string, now int64) (bool, error) {
	var n int
	err := s.readDB.QueryRowContext(ctx, `
		SELECT COUNT(*) FROM source_bans
		WHERE expires_at > ? AND target_hash IN (?, ?)
	`, now, ipHash, subnetHash).Scan(&n)
	return n > 0, err
}

func (s *Store) ListSourceBans(ctx context.Context, now int64) ([]SourceBan, error) {
	rows, err := s.readDB.QueryContext(ctx, `
		SELECT target_hash, scope, reason, expires_at, created_at
		FROM source_bans WHERE expires_at > ? ORDER BY created_at DESC
	`, now)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]SourceBan, 0)
	for rows.Next() {
		var b SourceBan
		if err := rows.Scan(&b.TargetHash, &b.Scope, &b.Reason, &b.ExpiresAt, &b.CreatedAt); err != nil {
			return nil, err
		}
		out = append(out, b)
	}
	return out, rows.Err()
}

func (s *Store) UpsertSourceBan(ctx context.Context, b SourceBan) error {
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	if _, err := tx.ExecContext(ctx, `
		INSERT INTO source_bans (target_hash, scope, reason, expires_at, created_at)
		VALUES (?, ?, ?, ?, ?)
		ON CONFLICT(target_hash) DO UPDATE SET scope = excluded.scope, reason = excluded.reason, expires_at = excluded.expires_at
	`, b.TargetHash, b.Scope, b.Reason, b.ExpiresAt, b.CreatedAt); err != nil {
		_ = tx.Rollback()
		return err
	}
	short := b.TargetHash
	if len(short) > 12 {
		short = short[:12]
	}
	if _, err := tx.ExecContext(ctx,
		`INSERT INTO admin_audit_logs (action, target_type, target_id, result, created_at) VALUES (?, ?, ?, ?, ?)`,
		"BAN_UPSERT", b.Scope, short, "OK", b.CreatedAt); err != nil {
		_ = tx.Rollback()
		return err
	}
	return tx.Commit()
}

func (s *Store) DeleteSourceBan(ctx context.Context, targetHash string, now int64) error {
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	if _, err := tx.ExecContext(ctx, `DELETE FROM source_bans WHERE target_hash = ?`, targetHash); err != nil {
		_ = tx.Rollback()
		return err
	}
	short := targetHash
	if len(short) > 12 {
		short = short[:12]
	}
	if _, err := tx.ExecContext(ctx,
		`INSERT INTO admin_audit_logs (action, target_type, target_id, result, created_at) VALUES (?, ?, ?, ?, ?)`,
		"BAN_DELETE", "SOURCE", short, "OK", now); err != nil {
		_ = tx.Rollback()
		return err
	}
	return tx.Commit()
}

// GetPostSourceHashes resolves hashed IP/subnet for admin banning without showing plaintext IPs.
func (s *Store) GetPostSourceHashes(ctx context.Context, postID string) (string, string, error) {
	var ipHash, subnetHash string
	err := s.readDB.QueryRowContext(ctx,
		`SELECT ip_hash, subnet_hash FROM posts WHERE id = ?`, postID).Scan(&ipHash, &subnetHash)
	if errors.Is(err, sql.ErrNoRows) {
		return "", "", ErrNotFound
	}
	return ipHash, subnetHash, err
}

func (s *Store) ListAuditLogs(ctx context.Context, limit int) ([]AuditLogEntry, error) {
	if limit <= 0 || limit > 200 {
		limit = 50
	}
	rows, err := s.readDB.QueryContext(ctx, `
		SELECT id, action, target_type, target_id, result, created_at
		FROM admin_audit_logs ORDER BY created_at DESC, id DESC LIMIT ?
	`, limit)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]AuditLogEntry, 0)
	for rows.Next() {
		var e AuditLogEntry
		if err := rows.Scan(&e.ID, &e.Action, &e.TargetType, &e.TargetID, &e.Result, &e.CreatedAt); err != nil {
			return nil, err
		}
		out = append(out, e)
	}
	return out, rows.Err()
}

func (s *Store) RecordAudit(ctx context.Context, action, targetType, targetID, result string, now int64) {
	_, _ = s.writeDB.ExecContext(ctx,
		`INSERT INTO admin_audit_logs (action, target_type, target_id, result, created_at) VALUES (?, ?, ?, ?, ?)`,
		action, targetType, targetID, result, now)
}

func (s *Store) GetCachedImageModeration(ctx context.Context, sha256Hex string, now int64) (CachedImageDecision, bool, error) {
	var c CachedImageDecision
	err := s.readDB.QueryRowContext(ctx, `
		SELECT sha256, decision, label, provider, expires_at
		FROM image_moderation_cache WHERE sha256 = ? AND expires_at > ?
	`, sha256Hex, now).Scan(&c.SHA256, &c.Decision, &c.Label, &c.Provider, &c.ExpiresAt)
	if errors.Is(err, sql.ErrNoRows) {
		return CachedImageDecision{}, false, nil
	}
	if err != nil {
		return CachedImageDecision{}, false, err
	}
	return c, true, nil
}

func (s *Store) PutCachedImageModeration(ctx context.Context, c CachedImageDecision) error {
	_, err := s.writeDB.ExecContext(ctx, `
		INSERT INTO image_moderation_cache (sha256, decision, label, provider, expires_at)
		VALUES (?, ?, ?, ?, ?)
		ON CONFLICT(sha256) DO UPDATE SET decision = excluded.decision, label = excluded.label,
			provider = excluded.provider, expires_at = excluded.expires_at
	`, c.SHA256, c.Decision, c.Label, c.Provider, c.ExpiresAt)
	return err
}

// TryConsumeModerationQuota atomically checks and increments daily and monthly API call counters.
func (s *Store) TryConsumeModerationQuota(ctx context.Context, now int64, dailyCap, monthlyCap int) (bool, error) {
	if dailyCap <= 0 || monthlyCap <= 0 {
		return false, nil
	}
	t := time.Unix(now, 0).UTC()
	dayKey := t.Format("2006-01-02")
	monthKey := t.Format("2006-01")

	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return false, err
	}
	var dayUsed, monthUsed int
	_ = tx.QueryRowContext(ctx, `SELECT used_count FROM moderation_quota WHERE period_key = ?`, dayKey).Scan(&dayUsed)
	_ = tx.QueryRowContext(ctx, `SELECT used_count FROM moderation_quota WHERE period_key = ?`, monthKey).Scan(&monthUsed)
	if dayUsed >= dailyCap || monthUsed >= monthlyCap {
		_ = tx.Rollback()
		return false, nil
	}
	if _, err := tx.ExecContext(ctx, `
		INSERT INTO moderation_quota (period_key, used_count, updated_at) VALUES (?, 1, ?)
		ON CONFLICT(period_key) DO UPDATE SET used_count = used_count + 1, updated_at = excluded.updated_at
	`, dayKey, now); err != nil {
		_ = tx.Rollback()
		return false, err
	}
	if _, err := tx.ExecContext(ctx, `
		INSERT INTO moderation_quota (period_key, used_count, updated_at) VALUES (?, 1, ?)
		ON CONFLICT(period_key) DO UPDATE SET used_count = used_count + 1, updated_at = excluded.updated_at
	`, monthKey, now); err != nil {
		_ = tx.Rollback()
		return false, err
	}
	if err := tx.Commit(); err != nil {
		return false, err
	}
	return true, nil
}
