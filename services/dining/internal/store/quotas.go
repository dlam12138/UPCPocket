package store

import (
	"context"
	"database/sql"
	"errors"
	"time"
)

// CachedImageDecision stores a short-lived image moderation verdict keyed by SHA-256.
type CachedImageDecision struct {
	SHA256    string
	Decision  string
	Label     string
	Provider  string
	ExpiresAt int64
}

func (s *Store) GetCachedImageModeration(ctx context.Context, sha256 string, now int64) (CachedImageDecision, bool, error) {
	var c CachedImageDecision
	err := s.readDB.QueryRowContext(ctx,
		`SELECT sha256, decision, label, provider, expires_at
		 FROM image_moderation_cache
		 WHERE sha256 = ? AND expires_at > ?`,
		sha256, now,
	).Scan(&c.SHA256, &c.Decision, &c.Label, &c.Provider, &c.ExpiresAt)
	if errors.Is(err, sql.ErrNoRows) {
		return CachedImageDecision{}, false, nil
	}
	if err != nil {
		return CachedImageDecision{}, false, err
	}
	return c, true, nil
}

func (s *Store) PutCachedImageModeration(ctx context.Context, c CachedImageDecision) error {
	_, err := s.writeDB.ExecContext(ctx,
		`INSERT INTO image_moderation_cache (sha256, decision, label, provider, expires_at)
		 VALUES (?, ?, ?, ?, ?)
		 ON CONFLICT(sha256) DO UPDATE SET
		     decision = excluded.decision,
		     label = excluded.label,
		     provider = excluded.provider,
		     expires_at = excluded.expires_at`,
		c.SHA256, c.Decision, c.Label, c.Provider, c.ExpiresAt,
	)
	return err
}

// TryConsumeQuota atomically increments quotaKey if its current value is below maxCap.
// When maxCap <= 0, it always denies consumption without incrementing.
func (s *Store) TryConsumeQuota(ctx context.Context, quotaKey string, now int64, maxCap int) (allowed bool, used int, err error) {
	if maxCap <= 0 {
		cur, _ := s.GetQuotaUsage(ctx, quotaKey)
		return false, cur, nil
	}
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return false, 0, err
	}
	defer func() { _ = tx.Rollback() }()

	if _, err := tx.ExecContext(ctx,
		`INSERT OR IGNORE INTO daily_quotas (quota_key, used_count, updated_at) VALUES (?, 0, ?)`,
		quotaKey, now,
	); err != nil {
		return false, 0, err
	}

	var cur int
	if err := tx.QueryRowContext(ctx,
		`SELECT used_count FROM daily_quotas WHERE quota_key = ?`, quotaKey,
	).Scan(&cur); err != nil {
		return false, 0, err
	}
	if cur >= maxCap {
		return false, cur, nil
	}
	cur++
	if _, err := tx.ExecContext(ctx,
		`UPDATE daily_quotas SET used_count = ?, updated_at = ? WHERE quota_key = ?`,
		cur, now, quotaKey,
	); err != nil {
		return false, 0, err
	}
	if err := tx.Commit(); err != nil {
		return false, 0, err
	}
	return true, cur, nil
}

// TryConsumeModerationQuota atomically checks and increments both daily and monthly image moderation quotas.
func (s *Store) TryConsumeModerationQuota(ctx context.Context, now int64, dailyCap, monthlyCap int) (bool, error) {
	if dailyCap <= 0 || monthlyCap <= 0 {
		return false, nil
	}
	ts := time.Unix(now, 0).UTC()
	dayKey := "imgmod:" + ts.Format("2006-01-02")
	monthKey := "imgmod_m:" + ts.Format("2006-01")

	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return false, err
	}
	defer func() { _ = tx.Rollback() }()

	for _, key := range []string{dayKey, monthKey} {
		if _, err := tx.ExecContext(ctx,
			`INSERT OR IGNORE INTO daily_quotas (quota_key, used_count, updated_at) VALUES (?, 0, ?)`,
			key, now,
		); err != nil {
			return false, err
		}
	}

	var dayUsed, monthUsed int
	if err := tx.QueryRowContext(ctx, `SELECT used_count FROM daily_quotas WHERE quota_key = ?`, dayKey).Scan(&dayUsed); err != nil {
		return false, err
	}
	if err := tx.QueryRowContext(ctx, `SELECT used_count FROM daily_quotas WHERE quota_key = ?`, monthKey).Scan(&monthUsed); err != nil {
		return false, err
	}
	if dayUsed >= dailyCap || monthUsed >= monthlyCap {
		return false, nil
	}
	if _, err := tx.ExecContext(ctx,
		`UPDATE daily_quotas SET used_count = used_count + 1, updated_at = ? WHERE quota_key IN (?, ?)`,
		now, dayKey, monthKey,
	); err != nil {
		return false, err
	}
	if err := tx.Commit(); err != nil {
		return false, err
	}
	return true, nil
}

func (s *Store) GetQuotaUsage(ctx context.Context, quotaKey string) (int, error) {
	var used int
	err := s.readDB.QueryRowContext(ctx,
		`SELECT used_count FROM daily_quotas WHERE quota_key = ?`, quotaKey,
	).Scan(&used)
	if errors.Is(err, sql.ErrNoRows) {
		return 0, nil
	}
	return used, err
}

func SMTPQuotaKey(now time.Time) string {
	return "smtp:" + now.UTC().Format("2006-01-02")
}
