package store

import (
	"context"
	"database/sql"
	"errors"

	"github.com/dlam12138/UPCPocket/services/dining/internal/domain"
)

var (
	ErrOTPInvalid          = errors.New("otp invalid")
	ErrOTPExpired          = errors.New("otp expired")
	ErrOTPAttemptsExceeded = errors.New("otp attempts exceeded")
	ErrUserNotFound        = errors.New("user not found")
	ErrUserAlreadyExists   = errors.New("user already exists")
	ErrSessionNotFound     = errors.New("session not found")
)

// UserPublic contains strictly safe fields suitable for API and admin responses (never email_hash or password_hash).
type UserPublic struct {
	ID          string             `json:"id"`
	Nickname    string             `json:"nickname"`
	Status      domain.UserStatus  `json:"status"`
	AccountKind domain.AccountKind `json:"accountKind"`
	MuteUntil   int64              `json:"muteUntil"`
	CreatedAt   int64              `json:"createdAt"`
}

// UserAuthRecord is used only internally during password login checks.
type UserAuthRecord struct {
	UserPublic
	PasswordHash string
}

// AdminUserView adds review statistics for admin governance without exposing email_hash.
type AdminUserView struct {
	UserPublic
	ReviewCount int `json:"reviewCount"`
}

func (s *Store) UpsertOTP(ctx context.Context, emailHash string, purpose domain.OTPPurpose, codeHash string, now, expiresAt int64) error {
	_, err := s.writeDB.ExecContext(ctx,
		`INSERT INTO email_otp_codes (email_hash, purpose, code_hash, attempts, expires_at, created_at)
		 VALUES (?, ?, ?, 0, ?, ?)
		 ON CONFLICT(email_hash, purpose) DO UPDATE SET
		     code_hash = excluded.code_hash,
		     attempts = 0,
		     expires_at = excluded.expires_at,
		     created_at = excluded.created_at`,
		emailHash, string(purpose), codeHash, expiresAt, now,
	)
	return err
}

// VerifyAndConsumeOTP checks expiry, attempts, and matches code using the injected constant-time comparator.
// On success or expiry or max attempts, the OTP row is deleted immediately.
func (s *Store) VerifyAndConsumeOTP(
	ctx context.Context,
	emailHash string,
	purpose domain.OTPPurpose,
	now int64,
	maxAttempts int,
	verifyFn func(storedHash string) bool,
) error {
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer func() { _ = tx.Rollback() }()

	var storedHash string
	var attempts int
	var expiresAt int64
	err = tx.QueryRowContext(ctx,
		`SELECT code_hash, attempts, expires_at FROM email_otp_codes WHERE email_hash = ? AND purpose = ?`,
		emailHash, string(purpose),
	).Scan(&storedHash, &attempts, &expiresAt)
	if errors.Is(err, sql.ErrNoRows) {
		return ErrOTPInvalid
	}
	if err != nil {
		return err
	}
	if now > expiresAt {
		_, _ = tx.ExecContext(ctx, `DELETE FROM email_otp_codes WHERE email_hash = ? AND purpose = ?`, emailHash, string(purpose))
		_ = tx.Commit()
		return ErrOTPExpired
	}
	if attempts >= maxAttempts {
		_, _ = tx.ExecContext(ctx, `DELETE FROM email_otp_codes WHERE email_hash = ? AND purpose = ?`, emailHash, string(purpose))
		_ = tx.Commit()
		return ErrOTPAttemptsExceeded
	}
	if !verifyFn(storedHash) {
		attempts++
		if attempts >= maxAttempts {
			_, _ = tx.ExecContext(ctx, `DELETE FROM email_otp_codes WHERE email_hash = ? AND purpose = ?`, emailHash, string(purpose))
			_ = tx.Commit()
			return ErrOTPAttemptsExceeded
		}
		_, _ = tx.ExecContext(ctx,
			`UPDATE email_otp_codes SET attempts = ? WHERE email_hash = ? AND purpose = ?`,
			attempts, emailHash, string(purpose),
		)
		_ = tx.Commit()
		return ErrOTPInvalid
	}
	if _, err := tx.ExecContext(ctx, `DELETE FROM email_otp_codes WHERE email_hash = ? AND purpose = ?`, emailHash, string(purpose)); err != nil {
		return err
	}
	return tx.Commit()
}

func (s *Store) UserExistsByEmailHash(ctx context.Context, emailHash string) (bool, error) {
	var ok int
	err := s.readDB.QueryRowContext(ctx, `SELECT 1 FROM users WHERE email_hash = ?`, emailHash).Scan(&ok)
	if errors.Is(err, sql.ErrNoRows) {
		return false, nil
	}
	return err == nil, err
}

func (s *Store) GetUserAuthByEmailHash(ctx context.Context, emailHash string) (UserAuthRecord, error) {
	var u UserAuthRecord
	var status, kind string
	err := s.readDB.QueryRowContext(ctx,
		`SELECT id, password_hash, nickname, status, account_kind, mute_until, created_at FROM users WHERE email_hash = ?`,
		emailHash,
	).Scan(&u.ID, &u.PasswordHash, &u.Nickname, &status, &kind, &u.MuteUntil, &u.CreatedAt)
	if errors.Is(err, sql.ErrNoRows) {
		return UserAuthRecord{}, ErrUserNotFound
	}
	u.Status = domain.UserStatus(status)
	u.AccountKind = normalizeAccountKind(kind)
	return u, err
}

func (s *Store) GetUserPasswordHashByID(ctx context.Context, userID string) (string, error) {
	var pwHash string
	err := s.readDB.QueryRowContext(ctx,
		`SELECT password_hash FROM users WHERE id = ?`,
		userID,
	).Scan(&pwHash)
	if errors.Is(err, sql.ErrNoRows) {
		return "", ErrUserNotFound
	}
	return pwHash, err
}

func (s *Store) GetUserByID(ctx context.Context, userID string) (UserPublic, error) {
	var u UserPublic
	var status, kind string
	err := s.readDB.QueryRowContext(ctx,
		`SELECT id, nickname, status, account_kind, mute_until, created_at FROM users WHERE id = ?`,
		userID,
	).Scan(&u.ID, &u.Nickname, &status, &kind, &u.MuteUntil, &u.CreatedAt)
	if errors.Is(err, sql.ErrNoRows) {
		return UserPublic{}, ErrUserNotFound
	}
	u.Status = domain.UserStatus(status)
	u.AccountKind = normalizeAccountKind(kind)
	return u, err
}

func (s *Store) CreateUser(ctx context.Context, id, emailHash, passwordHash, nickname string, accountKind domain.AccountKind, now int64) (UserPublic, error) {
	if !accountKind.Valid() {
		accountKind = domain.AccountKindUnknown
	}
	_, err := s.writeDB.ExecContext(ctx,
		`INSERT INTO users (id, email_hash, password_hash, nickname, status, account_kind, mute_until, created_at, updated_at)
		 VALUES (?, ?, ?, ?, 'ACTIVE', ?, 0, ?, ?)`,
		id, emailHash, passwordHash, nickname, string(accountKind), now, now,
	)
	if isUniqueConstraintErr(err) {
		return UserPublic{}, ErrUserAlreadyExists
	}
	if err != nil {
		return UserPublic{}, err
	}
	return UserPublic{
		ID:          id,
		Nickname:    nickname,
		Status:      domain.UserStatusActive,
		AccountKind: accountKind,
		MuteUntil:   0,
		CreatedAt:   now,
	}, nil
}

func (s *Store) BackfillUserAccountKind(ctx context.Context, userID string, kind domain.AccountKind, now int64) error {
	if !kind.Valid() || kind == domain.AccountKindUnknown {
		return nil
	}
	_, err := s.writeDB.ExecContext(ctx,
		`UPDATE users SET account_kind = ?, updated_at = ? WHERE id = ? AND account_kind = 'UNKNOWN'`,
		string(kind), now, userID,
	)
	return err
}

func (s *Store) BackfillUserAccountKindByEmailHash(ctx context.Context, emailHash string, kind domain.AccountKind, now int64) error {
	if !kind.Valid() || kind == domain.AccountKindUnknown {
		return nil
	}
	_, err := s.writeDB.ExecContext(ctx,
		`UPDATE users SET account_kind = ?, updated_at = ? WHERE email_hash = ? AND account_kind = 'UNKNOWN'`,
		string(kind), now, emailHash,
	)
	return err
}

func normalizeAccountKind(raw string) domain.AccountKind {
	k := domain.AccountKind(raw)
	if !k.Valid() {
		return domain.AccountKindUnknown
	}
	return k
}

func (s *Store) UpdateUserNickname(ctx context.Context, userID, nickname string, now int64) (UserPublic, error) {
	res, err := s.writeDB.ExecContext(ctx,
		`UPDATE users SET nickname = ?, updated_at = ? WHERE id = ?`,
		nickname, now, userID,
	)
	if err != nil {
		return UserPublic{}, err
	}
	if n, _ := res.RowsAffected(); n == 0 {
		return UserPublic{}, ErrUserNotFound
	}
	return s.GetUserByID(ctx, userID)
}

func (s *Store) ResetUserPasswordAndRevokeSessions(ctx context.Context, emailHash, newPasswordHash string, now int64) (string, error) {
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return "", err
	}
	defer func() { _ = tx.Rollback() }()

	var userID string
	if err := tx.QueryRowContext(ctx, `SELECT id FROM users WHERE email_hash = ?`, emailHash).Scan(&userID); errors.Is(err, sql.ErrNoRows) {
		return "", ErrUserNotFound
	} else if err != nil {
		return "", err
	}
	if _, err := tx.ExecContext(ctx, `UPDATE users SET password_hash = ?, updated_at = ? WHERE id = ?`, newPasswordHash, now, userID); err != nil {
		return "", err
	}
	if _, err := tx.ExecContext(ctx, `DELETE FROM user_sessions WHERE user_id = ?`, userID); err != nil {
		return "", err
	}
	if err := tx.Commit(); err != nil {
		return "", err
	}
	return userID, nil
}

// CreateSession inserts a new session and evicts oldest sessions so active count stays <= maxSessions.
func (s *Store) CreateSession(ctx context.Context, tokenHash, userID, deviceLabel string, now, expiresAt int64, maxSessions int) error {
	if maxSessions < 1 {
		maxSessions = 5
	}
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer func() { _ = tx.Rollback() }()

	// Clean expired sessions for this user first.
	if _, err := tx.ExecContext(ctx, `DELETE FROM user_sessions WHERE user_id = ? AND expires_at <= ?`, userID, now); err != nil {
		return err
	}
	if _, err := tx.ExecContext(ctx,
		`INSERT INTO user_sessions (token_hash, user_id, device_label, expires_at, created_at, last_used_at)
		 VALUES (?, ?, ?, ?, ?, ?)`,
		tokenHash, userID, deviceLabel, expiresAt, now, now,
	); err != nil {
		return err
	}
	// Evict oldest sessions beyond maxSessions.
	if _, err := tx.ExecContext(ctx,
		`DELETE FROM user_sessions
		 WHERE user_id = ? AND token_hash NOT IN (
		     SELECT token_hash FROM user_sessions
		     WHERE user_id = ?
		     ORDER BY last_used_at DESC, created_at DESC, token_hash DESC
		     LIMIT ?
		 )`,
		userID, userID, maxSessions,
	); err != nil {
		return err
	}
	return tx.Commit()
}

// GetSessionWithUser validates tokenHash and rolls last_used_at/expires_at when older than 1 hour.
func (s *Store) GetSessionWithUser(ctx context.Context, tokenHash string, now, rollingTTLSeconds int64) (UserPublic, int64, error) {
	var u UserPublic
	var status, kind string
	var expiresAt, lastUsedAt int64
	err := s.readDB.QueryRowContext(ctx,
		`SELECT u.id, u.nickname, u.status, u.account_kind, u.mute_until, u.created_at, s.expires_at, s.last_used_at
		 FROM user_sessions s
		 JOIN users u ON u.id = s.user_id
		 WHERE s.token_hash = ?`,
		tokenHash,
	).Scan(&u.ID, &u.Nickname, &status, &kind, &u.MuteUntil, &u.CreatedAt, &expiresAt, &lastUsedAt)
	if errors.Is(err, sql.ErrNoRows) {
		return UserPublic{}, 0, ErrSessionNotFound
	}
	if err != nil {
		return UserPublic{}, 0, err
	}
	if now > expiresAt {
		_, _ = s.writeDB.ExecContext(ctx, `DELETE FROM user_sessions WHERE token_hash = ?`, tokenHash)
		return UserPublic{}, 0, ErrSessionNotFound
	}
	u.Status = domain.UserStatus(status)
	u.AccountKind = normalizeAccountKind(kind)
	if rollingTTLSeconds > 0 && now-lastUsedAt >= 3600 {
		newExp := now + rollingTTLSeconds
		_, _ = s.writeDB.ExecContext(ctx,
			`UPDATE user_sessions SET last_used_at = ?, expires_at = ? WHERE token_hash = ?`,
			now, newExp, tokenHash,
		)
		expiresAt = newExp
	}
	return u, expiresAt, nil
}

func (s *Store) DeleteSession(ctx context.Context, tokenHash string) error {
	_, err := s.writeDB.ExecContext(ctx, `DELETE FROM user_sessions WHERE token_hash = ?`, tokenHash)
	return err
}

func (s *Store) DeleteAllUserSessions(ctx context.Context, userID string) error {
	_, err := s.writeDB.ExecContext(ctx, `DELETE FROM user_sessions WHERE user_id = ?`, userID)
	return err
}

func (s *Store) ListUsersForAdmin(ctx context.Context, limit, offset int) ([]AdminUserView, error) {
	if limit <= 0 || limit > 100 {
		limit = 50
	}
	if offset < 0 {
		offset = 0
	}
	rows, err := s.readDB.QueryContext(ctx,
		`SELECT u.id, u.nickname, u.status, u.account_kind, u.mute_until, u.created_at,
		        (SELECT COUNT(*) FROM reviews r WHERE r.user_id = u.id AND r.status != 'REMOVED') AS review_cnt
		 FROM users u
		 ORDER BY u.created_at DESC
		 LIMIT ? OFFSET ?`,
		limit, offset,
	)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]AdminUserView, 0)
	for rows.Next() {
		var u AdminUserView
		var status, kind string
		if err := rows.Scan(&u.ID, &u.Nickname, &status, &kind, &u.MuteUntil, &u.CreatedAt, &u.ReviewCount); err != nil {
			return nil, err
		}
		u.Status = domain.UserStatus(status)
		u.AccountKind = normalizeAccountKind(kind)
		out = append(out, u)
	}
	return out, rows.Err()
}

// SetUserStatus updates a user's governance status and revokes all active sessions when BANNED.
func (s *Store) SetUserStatus(ctx context.Context, userID string, status domain.UserStatus, muteUntil, now int64) (UserPublic, error) {
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return UserPublic{}, err
	}
	defer func() { _ = tx.Rollback() }()

	if status != domain.UserStatusMuted {
		muteUntil = 0
	}
	res, err := tx.ExecContext(ctx,
		`UPDATE users SET status = ?, mute_until = ?, updated_at = ? WHERE id = ?`,
		string(status), muteUntil, now, userID,
	)
	if err != nil {
		return UserPublic{}, err
	}
	if n, _ := res.RowsAffected(); n == 0 {
		return UserPublic{}, ErrUserNotFound
	}
	if status == domain.UserStatusBanned {
		if _, err := tx.ExecContext(ctx, `DELETE FROM user_sessions WHERE user_id = ?`, userID); err != nil {
			return UserPublic{}, err
		}
	}
	var u UserPublic
	var st, kind string
	if err := tx.QueryRowContext(ctx,
		`SELECT id, nickname, status, account_kind, mute_until, created_at FROM users WHERE id = ?`, userID,
	).Scan(&u.ID, &u.Nickname, &st, &kind, &u.MuteUntil, &u.CreatedAt); err != nil {
		return UserPublic{}, err
	}
	u.Status = domain.UserStatus(st)
	u.AccountKind = normalizeAccountKind(kind)
	if err := tx.Commit(); err != nil {
		return UserPublic{}, err
	}
	return u, nil
}

// DeleteUserAndData atomically deletes a user's dining reviews, likes, favorites, reports,
// sessions, and account row, recalculates affected stall aggregates, and returns stored image paths to remove.
func (s *Store) DeleteUserAndData(ctx context.Context, userID string, now int64) ([]string, error) {
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return nil, err
	}
	defer func() { _ = tx.Rollback() }()

	// Collect affected stalls before deleting reviews.
	stallRows, err := tx.QueryContext(ctx, `SELECT DISTINCT stall_id FROM reviews WHERE user_id = ?`, userID)
	if err != nil {
		return nil, err
	}
	var stallIDs []string
	for stallRows.Next() {
		var sid string
		if err := stallRows.Scan(&sid); err != nil {
			_ = stallRows.Close()
			return nil, err
		}
		stallIDs = append(stallIDs, sid)
	}
	_ = stallRows.Close()
	if err := stallRows.Err(); err != nil {
		return nil, err
	}

	// Collect review image paths for disk cleanup after commit.
	imgRows, err := tx.QueryContext(ctx,
		`SELECT ri.storage_rel_path, ri.thumb_rel_path
		 FROM review_images ri
		 JOIN reviews r ON r.id = ri.review_id
		 WHERE r.user_id = ?`,
		userID,
	)
	if err != nil {
		return nil, err
	}
	var imagePaths []string
	for imgRows.Next() {
		var fullPath, thumbPath string
		if err := imgRows.Scan(&fullPath, &thumbPath); err != nil {
			_ = imgRows.Close()
			return nil, err
		}
		if fullPath != "" {
			imagePaths = append(imagePaths, fullPath)
		}
		if thumbPath != "" {
			imagePaths = append(imagePaths, thumbPath)
		}
	}
	_ = imgRows.Close()
	if err := imgRows.Err(); err != nil {
		return nil, err
	}

	// Decrement like_count on other users' reviews liked by this user.
	if _, err := tx.ExecContext(ctx,
		`UPDATE reviews
		 SET like_count = CASE WHEN like_count > 0 THEN like_count - 1 ELSE 0 END,
		     updated_at = ?
		 WHERE user_id != ? AND id IN (SELECT review_id FROM review_likes WHERE user_id = ?)`,
		now, userID, userID,
	); err != nil {
		return nil, err
	}
	// Decrement report_count on other users' reviews reported by this user.
	if _, err := tx.ExecContext(ctx,
		`UPDATE reviews
		 SET report_count = CASE WHEN report_count > 0 THEN report_count - 1 ELSE 0 END,
		     updated_at = ?
		 WHERE user_id != ? AND id IN (SELECT review_id FROM review_reports WHERE reporter_user_id = ?)`,
		now, userID, userID,
	); err != nil {
		return nil, err
	}

	if _, err := tx.ExecContext(ctx, `DELETE FROM review_likes WHERE user_id = ?`, userID); err != nil {
		return nil, err
	}
	if _, err := tx.ExecContext(ctx, `DELETE FROM review_reports WHERE reporter_user_id = ?`, userID); err != nil {
		return nil, err
	}
	if _, err := tx.ExecContext(ctx, `DELETE FROM user_favorites WHERE user_id = ?`, userID); err != nil {
		return nil, err
	}
	if _, err := tx.ExecContext(ctx, `DELETE FROM reviews WHERE user_id = ?`, userID); err != nil {
		return nil, err
	}
	for _, stallID := range stallIDs {
		if _, err := recalcStallAggregatesTx(ctx, tx, stallID, now); err != nil {
			return nil, err
		}
	}
	if _, err := tx.ExecContext(ctx, `DELETE FROM user_sessions WHERE user_id = ?`, userID); err != nil {
		return nil, err
	}
	res, err := tx.ExecContext(ctx, `DELETE FROM users WHERE id = ?`, userID)
	if err != nil {
		return nil, err
	}
	if n, _ := res.RowsAffected(); n == 0 {
		return nil, ErrUserNotFound
	}
	if _, err := tx.ExecContext(ctx,
		`INSERT INTO admin_audit_logs (action, target_type, target_id, result, created_at)
		 VALUES ('USER_SELF_DELETE', 'user', ?, 'OK', ?)`,
		userID, now,
	); err != nil {
		return nil, err
	}
	if err := tx.Commit(); err != nil {
		return nil, err
	}
	return imagePaths, nil
}
