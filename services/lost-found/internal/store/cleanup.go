package store

import (
	"context"
	"strings"
	"time"

	"github.com/dlam12138/UPCPocket/services/lost-found/internal/config"
)

const cleanupBatchSize = 200

// CleanupResult summarizes one cleanup pass.
type CleanupResult struct {
	DeletedPosts  int
	DeletedPaths  []string
	DeletedCache  int64
	DeletedBans   int64
	DeletedAudits int64
}

// RunCleanup hard-deletes expired posts (and rejected/removed posts older than 24h) in bounded batches,
// returning image relative paths to remove from disk after commit.
func (s *Store) RunCleanup(ctx context.Context, now int64) (CleanupResult, error) {
	var res CleanupResult
	rejectedCutoff := now - int64(config.DefaultRejectedRetentionHours)*3600

	for {
		tx, err := s.writeDB.BeginTx(ctx, nil)
		if err != nil {
			return res, err
		}
		rows, err := tx.QueryContext(ctx, `
			SELECT id FROM posts
			WHERE expires_at <= ? OR (status IN ('REJECTED', 'REMOVED') AND updated_at <= ?)
			ORDER BY expires_at ASC
			LIMIT ?
		`, now, rejectedCutoff, cleanupBatchSize)
		if err != nil {
			_ = tx.Rollback()
			return res, err
		}
		var ids []string
		for rows.Next() {
			var id string
			if err := rows.Scan(&id); err != nil {
				_ = rows.Close()
				_ = tx.Rollback()
				return res, err
			}
			ids = append(ids, id)
		}
		_ = rows.Close()
		if len(ids) == 0 {
			_ = tx.Rollback()
			break
		}

		placeholders := strings.TrimSuffix(strings.Repeat("?,", len(ids)), ",")
		args := make([]any, len(ids))
		for i, id := range ids {
			args[i] = id
		}

		imgRows, err := tx.QueryContext(ctx,
			`SELECT storage_rel_path, thumb_rel_path FROM post_images WHERE post_id IN (`+placeholders+`)`,
			args...)
		if err != nil {
			_ = tx.Rollback()
			return res, err
		}
		for imgRows.Next() {
			var full, thumb string
			if err := imgRows.Scan(&full, &thumb); err != nil {
				_ = imgRows.Close()
				_ = tx.Rollback()
				return res, err
			}
			if full != "" {
				res.DeletedPaths = append(res.DeletedPaths, full)
			}
			if thumb != "" {
				res.DeletedPaths = append(res.DeletedPaths, thumb)
			}
		}
		_ = imgRows.Close()

		if _, err := tx.ExecContext(ctx, `DELETE FROM posts WHERE id IN (`+placeholders+`)`, args...); err != nil {
			_ = tx.Rollback()
			return res, err
		}
		if err := tx.Commit(); err != nil {
			return res, err
		}
		res.DeletedPosts += len(ids)
		if len(ids) < cleanupBatchSize {
			break
		}
	}

	if r, err := s.writeDB.ExecContext(ctx, `DELETE FROM image_moderation_cache WHERE expires_at <= ?`, now); err == nil {
		res.DeletedCache, _ = r.RowsAffected()
	}
	if r, err := s.writeDB.ExecContext(ctx, `DELETE FROM source_bans WHERE expires_at <= ?`, now); err == nil {
		res.DeletedBans, _ = r.RowsAffected()
	}
	auditCutoff := now - int64(config.DefaultAuditRetentionDays)*24*3600
	if r, err := s.writeDB.ExecContext(ctx, `DELETE FROM admin_audit_logs WHERE created_at <= ?`, auditCutoff); err == nil {
		res.DeletedAudits, _ = r.RowsAffected()
	}
	// Trim old daily quota rows beyond 60 days.
	quotaCutoffDay := time.Unix(now, 0).UTC().AddDate(0, 0, -60).Format("2006-01-02")
	_, _ = s.writeDB.ExecContext(ctx, `DELETE FROM moderation_quota WHERE length(period_key) = 10 AND period_key < ?`, quotaCutoffDay)

	return res, nil
}

// AllReferencedImagePaths returns every storage_rel_path and thumb_rel_path currently referenced by post_images.
func (s *Store) AllReferencedImagePaths(ctx context.Context) (map[string]struct{}, error) {
	rows, err := s.readDB.QueryContext(ctx, `SELECT storage_rel_path, thumb_rel_path FROM post_images`)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make(map[string]struct{})
	for rows.Next() {
		var full, thumb string
		if err := rows.Scan(&full, &thumb); err != nil {
			return nil, err
		}
		if full != "" {
			out[full] = struct{}{}
		}
		if thumb != "" {
			out[thumb] = struct{}{}
		}
	}
	return out, rows.Err()
}
