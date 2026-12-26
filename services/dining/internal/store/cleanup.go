package store

import (
	"context"
)

// CleanupResult summarizes expired rows purged during maintenance.
type CleanupResult struct {
	ExpiredOTPs     int64
	ExpiredSessions int64
	ExpiredBans     int64
	ExpiredModCache int64
	OldAuditLogs    int64
}

const auditRetentionSeconds = 30 * 24 * 3600

// RunCleanup deletes expired OTPs, sessions, source bans, image moderation cache entries, and old audit logs.
func (s *Store) RunCleanup(ctx context.Context, now int64) (CleanupResult, error) {
	var res CleanupResult
	if r, err := s.writeDB.ExecContext(ctx, `DELETE FROM email_otp_codes WHERE expires_at <= ?`, now); err == nil {
		res.ExpiredOTPs, _ = r.RowsAffected()
	} else {
		return res, err
	}
	if r, err := s.writeDB.ExecContext(ctx, `DELETE FROM user_sessions WHERE expires_at <= ?`, now); err == nil {
		res.ExpiredSessions, _ = r.RowsAffected()
	} else {
		return res, err
	}
	if r, err := s.writeDB.ExecContext(ctx, `DELETE FROM source_bans WHERE expires_at <= ?`, now); err == nil {
		res.ExpiredBans, _ = r.RowsAffected()
	} else {
		return res, err
	}
	if r, err := s.writeDB.ExecContext(ctx, `DELETE FROM image_moderation_cache WHERE expires_at <= ?`, now); err == nil {
		res.ExpiredModCache, _ = r.RowsAffected()
	} else {
		return res, err
	}
	if r, err := s.writeDB.ExecContext(ctx, `DELETE FROM admin_audit_logs WHERE created_at < ?`, now-auditRetentionSeconds); err == nil {
		res.OldAuditLogs, _ = r.RowsAffected()
	} else {
		return res, err
	}
	return res, nil
}

// ActiveReviewImageRelPaths returns all relative file paths currently referenced by review_images.
func (s *Store) ActiveReviewImageRelPaths(ctx context.Context) (map[string]struct{}, error) {
	rows, err := s.readDB.QueryContext(ctx, `SELECT storage_rel_path, thumb_rel_path FROM review_images`)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	refs := make(map[string]struct{})
	for rows.Next() {
		var full, thumb string
		if err := rows.Scan(&full, &thumb); err != nil {
			return nil, err
		}
		if full != "" {
			refs[full] = struct{}{}
		}
		if thumb != "" {
			refs[thumb] = struct{}{}
		}
	}
	return refs, rows.Err()
}

// ActiveCatalogPhotoRelPaths returns all relative file paths currently referenced by catalog_photos.
func (s *Store) ActiveCatalogPhotoRelPaths(ctx context.Context) (map[string]struct{}, error) {
	rows, err := s.readDB.QueryContext(ctx, `SELECT storage_rel_path FROM catalog_photos`)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	refs := make(map[string]struct{})
	for rows.Next() {
		var rel string
		if err := rows.Scan(&rel); err != nil {
			return nil, err
		}
		if rel != "" {
			refs[rel] = struct{}{}
		}
	}
	return refs, rows.Err()
}
