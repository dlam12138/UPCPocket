package store

import (
	"context"
	"database/sql"
	"errors"

	"github.com/dlam12138/UPCPocket/services/admin-hub/internal/security"
)

type Session struct {
	Hash      string
	UserID    string
	CSRFToken string
	ExpiresAt int64
	User      AdminUser
}

// CreateSession stores only the SHA-256 digest of the opaque session token.
func (s *Store) CreateSession(ctx context.Context, userID, ipHash string, now, maxTTLSec int64) (rawToken string, sess Session, err error) {
	rawToken = security.RandomHex(32)
	hash := security.HashTokenSHA256(rawToken)
	csrf := security.RandomHex(24)
	exp := now + maxTTLSec
	if _, err = s.writeDB.ExecContext(ctx, `
		INSERT INTO admin_sessions (session_hash, user_id, csrf_token, ip_hash, created_at, last_seen_at, expires_at)
		VALUES (?, ?, ?, ?, ?, ?, ?)`,
		hash, userID, csrf, ipHash, now, now, exp,
	); err != nil {
		return "", Session{}, err
	}
	return rawToken, Session{Hash: hash, UserID: userID, CSRFToken: csrf, ExpiresAt: exp}, nil
}

// VerifySession checks revocation, max TTL, idle TTL, and that the user is still ACTIVE.
func (s *Store) VerifySession(ctx context.Context, rawToken string, now, idleTTLSec int64) (Session, error) {
	if rawToken == "" {
		return Session{}, ErrNotFound
	}
	hash := security.HashTokenSHA256(rawToken)
	var sess Session
	var lastSeen int64
	var mustChange, totpEnabled int
	var u AdminUser
	err := s.readDB.QueryRowContext(ctx, `
		SELECT s.session_hash, s.user_id, s.csrf_token, s.last_seen_at, s.expires_at,
		       u.id, u.username, u.display_name, u.global_role, u.status, u.must_change_password,
		       u.totp_enabled, u.created_by, u.created_at, u.updated_at, u.last_login_at
		FROM admin_sessions s
		JOIN admin_users u ON u.id = s.user_id
		WHERE s.session_hash = ? AND s.revoked_at IS NULL AND u.status = ?`,
		hash, StatusActive,
	).Scan(
		&sess.Hash, &sess.UserID, &sess.CSRFToken, &lastSeen, &sess.ExpiresAt,
		&u.ID, &u.Username, &u.DisplayName, &u.GlobalRole, &u.Status, &mustChange,
		&totpEnabled, &u.CreatedBy, &u.CreatedAt, &u.UpdatedAt, &u.LastLoginAt,
	)
	if errors.Is(err, sql.ErrNoRows) {
		return Session{}, ErrNotFound
	}
	if err != nil {
		return Session{}, err
	}
	if now >= sess.ExpiresAt || now-lastSeen > idleTTLSec {
		_ = s.RevokeSessionByHash(ctx, hash, now)
		return Session{}, ErrNotFound
	}
	u.MustChangePassword = mustChange != 0
	u.TotpEnabled = totpEnabled != 0
	u.Grants, err = s.loadGrants(ctx, u.ID)
	if err != nil {
		return Session{}, err
	}
	sess.User = u
	_, _ = s.writeDB.ExecContext(ctx, `UPDATE admin_sessions SET last_seen_at = ? WHERE session_hash = ?`, now, hash)
	return sess, nil
}

func (s *Store) RevokeSessionByHash(ctx context.Context, hash string, now int64) error {
	_, err := s.writeDB.ExecContext(ctx, `UPDATE admin_sessions SET revoked_at = ? WHERE session_hash = ? AND revoked_at IS NULL`, now, hash)
	return err
}

func (s *Store) RevokeUserSessions(ctx context.Context, userID string, now int64) error {
	_, err := s.writeDB.ExecContext(ctx, `UPDATE admin_sessions SET revoked_at = ? WHERE user_id = ? AND revoked_at IS NULL`, now, userID)
	return err
}

func (s *Store) PruneExpiredSessions(ctx context.Context, now int64) {
	_, _ = s.writeDB.ExecContext(ctx, `DELETE FROM admin_sessions WHERE expires_at <= ? OR (revoked_at IS NOT NULL AND revoked_at <= ?)`, now, now-7*86400)
}
