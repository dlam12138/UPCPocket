package store

import (
	"context"
	"database/sql"
	"errors"
)

func (s *Store) SetPendingTOTPSecret(ctx context.Context, userID, pendingEnc string, now int64) error {
	res, err := s.writeDB.ExecContext(ctx,
		`UPDATE admin_users SET totp_pending_enc = ?, updated_at = ? WHERE id = ?`,
		pendingEnc, now, userID,
	)
	if err != nil {
		return err
	}
	if n, _ := res.RowsAffected(); n == 0 {
		return ErrNotFound
	}
	return nil
}

func (s *Store) EnableTOTP(ctx context.Context, userID, secretEnc, recoveryHashesJSON string, lastStep, now int64) error {
	res, err := s.writeDB.ExecContext(ctx,
		`UPDATE admin_users
		 SET totp_secret_enc = ?, totp_pending_enc = '', totp_enabled = 1,
		     totp_last_step = ?, totp_recovery_hashes = ?, updated_at = ?
		 WHERE id = ?`,
		secretEnc, lastStep, recoveryHashesJSON, now, userID,
	)
	if err != nil {
		return err
	}
	if n, _ := res.RowsAffected(); n == 0 {
		return ErrNotFound
	}
	return nil
}

func (s *Store) DisableTOTP(ctx context.Context, userID string, revokeOtherSessions bool, keepSessionHash string, now int64) error {
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer func() { _ = tx.Rollback() }()
	res, err := tx.ExecContext(ctx,
		`UPDATE admin_users
		 SET totp_secret_enc = '', totp_pending_enc = '', totp_enabled = 0,
		     totp_last_step = 0, totp_recovery_hashes = '[]', updated_at = ?
		 WHERE id = ?`,
		now, userID,
	)
	if err != nil {
		return err
	}
	if n, _ := res.RowsAffected(); n == 0 {
		return ErrNotFound
	}
	if revokeOtherSessions && keepSessionHash != "" {
		if _, err := tx.ExecContext(ctx,
			`UPDATE admin_sessions SET revoked_at = ? WHERE user_id = ? AND session_hash != ? AND revoked_at IS NULL`,
			now, userID, keepSessionHash,
		); err != nil {
			return err
		}
	}
	return tx.Commit()
}

func (s *Store) ResetAdminTOTPByID(ctx context.Context, userID string, now int64) error {
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer func() { _ = tx.Rollback() }()
	res, err := tx.ExecContext(ctx,
		`UPDATE admin_users
		 SET totp_secret_enc = '', totp_pending_enc = '', totp_enabled = 0,
		     totp_last_step = 0, totp_recovery_hashes = '[]', updated_at = ?
		 WHERE id = ?`,
		now, userID,
	)
	if err != nil {
		return err
	}
	if n, _ := res.RowsAffected(); n == 0 {
		return ErrNotFound
	}
	if _, err := tx.ExecContext(ctx,
		`UPDATE admin_sessions SET revoked_at = ? WHERE user_id = ? AND revoked_at IS NULL`,
		now, userID,
	); err != nil {
		return err
	}
	return tx.Commit()
}

func (s *Store) ResetAdminTOTPByUsername(ctx context.Context, username string, now int64) error {
	var id string
	err := s.readDB.QueryRowContext(ctx,
		`SELECT id FROM admin_users WHERE username = ? COLLATE NOCASE`, username,
	).Scan(&id)
	if errors.Is(err, sql.ErrNoRows) {
		return ErrNotFound
	}
	if err != nil {
		return err
	}
	return s.ResetAdminTOTPByID(ctx, id, now)
}

// RecordTOTPStep atomically advances totp_last_step only if step is strictly greater,
// blocking concurrent replay attacks with the same 6-digit code.
func (s *Store) RecordTOTPStep(ctx context.Context, userID string, step, now int64) (bool, error) {
	res, err := s.writeDB.ExecContext(ctx,
		`UPDATE admin_users SET totp_last_step = ?, updated_at = ? WHERE id = ? AND totp_last_step < ?`,
		step, now, userID, step,
	)
	if err != nil {
		return false, err
	}
	n, _ := res.RowsAffected()
	return n == 1, nil
}

func (s *Store) UpdateRecoveryHashes(ctx context.Context, userID, hashesJSON string, now int64) error {
	_, err := s.writeDB.ExecContext(ctx,
		`UPDATE admin_users SET totp_recovery_hashes = ?, updated_at = ? WHERE id = ?`,
		hashesJSON, now, userID,
	)
	return err
}
