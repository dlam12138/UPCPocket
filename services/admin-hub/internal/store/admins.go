package store

import (
	"context"
	"database/sql"
	"errors"
	"regexp"
	"strings"

	"github.com/dlam12138/UPCPocket/services/admin-hub/internal/security"
	"github.com/dlam12138/UPCPocket/services/common/hubcontract"
)

const (
	StatusActive   = "ACTIVE"
	StatusDisabled = "DISABLED"
)

var usernamePattern = regexp.MustCompile(`^[a-zA-Z0-9._-]{2,32}$`)

type AdminUser struct {
	ID                 string            `json:"id"`
	Username           string            `json:"username"`
	DisplayName        string            `json:"displayName"`
	PasswordHash       string            `json:"-"`
	GlobalRole         string            `json:"globalRole"`
	Status             string            `json:"status"`
	MustChangePassword bool              `json:"mustChangePassword"`
	TotpEnabled        bool              `json:"totpEnabled"`
	TotpSecretEnc      string            `json:"-"`
	TotpPendingEnc     string            `json:"-"`
	TotpLastStep       int64             `json:"-"`
	TotpRecoveryHashes string            `json:"-"`
	CreatedBy          string            `json:"createdBy"`
	CreatedAt          int64             `json:"createdAt"`
	UpdatedAt          int64             `json:"updatedAt"`
	LastLoginAt        int64             `json:"lastLoginAt"`
	Grants             map[string]string `json:"grants"`
}

type AdminUpdate struct {
	DisplayName *string
	GlobalRole  *string
	Status      *string
	Grants      map[string]string // nil means leave unchanged
}

func ValidUsername(u string) bool {
	return usernamePattern.MatchString(u)
}

// EnsureSuperAdmin creates an initial SUPER_ADMIN only if no active SUPER_ADMIN exists.
// Returns (user, initialPassword, created, err).
func (s *Store) EnsureSuperAdmin(ctx context.Context, username, displayName string, now int64) (AdminUser, string, bool, error) {
	username = strings.TrimSpace(username)
	if !ValidUsername(username) {
		return AdminUser{}, "", false, errors.New("invalid superadmin username")
	}
	if strings.TrimSpace(displayName) == "" {
		displayName = "超级管理员"
	}
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return AdminUser{}, "", false, err
	}
	defer func() { _ = tx.Rollback() }()

	var count int
	if err := tx.QueryRowContext(ctx,
		`SELECT COUNT(1) FROM admin_users WHERE global_role = ? AND status = ?`,
		hubcontract.RoleSuperAdmin, StatusActive,
	).Scan(&count); err != nil {
		return AdminUser{}, "", false, err
	}
	if count > 0 {
		return AdminUser{}, "", false, nil
	}

	pw, err := security.GenerateInitialPassword()
	if err != nil {
		return AdminUser{}, "", false, err
	}
	hash, err := security.HashPassword(pw)
	if err != nil {
		return AdminUser{}, "", false, err
	}
	id := security.RandomHex(12)
	if _, err := tx.ExecContext(ctx, `
		INSERT INTO admin_users (id, username, display_name, password_hash, global_role, status, must_change_password, created_by, created_at, updated_at)
		VALUES (?, ?, ?, ?, ?, ?, 1, 'bootstrap', ?, ?)`,
		id, username, displayName, hash, hubcontract.RoleSuperAdmin, StatusActive, now, now,
	); err != nil {
		return AdminUser{}, "", false, err
	}
	if err := tx.Commit(); err != nil {
		return AdminUser{}, "", false, err
	}
	user := AdminUser{
		ID:                 id,
		Username:           username,
		DisplayName:        displayName,
		GlobalRole:         hubcontract.RoleSuperAdmin,
		Status:             StatusActive,
		MustChangePassword: true,
		CreatedBy:          "bootstrap",
		CreatedAt:          now,
		UpdatedAt:          now,
		Grants:             map[string]string{},
	}
	return user, pw, true, nil
}

func (s *Store) CreateAdmin(ctx context.Context, username, displayName, passwordHash, globalRole, actor string, grants map[string]string, now int64) (AdminUser, error) {
	id := security.RandomHex(12)
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return AdminUser{}, err
	}
	defer func() { _ = tx.Rollback() }()

	if _, err := tx.ExecContext(ctx, `
		INSERT INTO admin_users (id, username, display_name, password_hash, global_role, status, must_change_password, created_by, created_at, updated_at)
		VALUES (?, ?, ?, ?, ?, ?, 1, ?, ?, ?)`,
		id, username, displayName, passwordHash, globalRole, StatusActive, actor, now, now,
	); err != nil {
		if strings.Contains(strings.ToLower(err.Error()), "unique") {
			return AdminUser{}, ErrAlreadyExists
		}
		return AdminUser{}, err
	}
	cleanGrants := make(map[string]string)
	for modID, scope := range grants {
		if !hubcontract.ValidGrantScope(scope) {
			continue
		}
		if _, err := tx.ExecContext(ctx, `
			INSERT INTO admin_module_grants (user_id, module_id, scope, updated_by, updated_at)
			VALUES (?, ?, ?, ?, ?)`,
			id, modID, scope, actor, now,
		); err != nil {
			return AdminUser{}, err
		}
		cleanGrants[modID] = scope
	}
	if err := tx.Commit(); err != nil {
		return AdminUser{}, err
	}
	return AdminUser{
		ID:                 id,
		Username:           username,
		DisplayName:        displayName,
		GlobalRole:         globalRole,
		Status:             StatusActive,
		MustChangePassword: true,
		CreatedBy:          actor,
		CreatedAt:          now,
		UpdatedAt:          now,
		Grants:             cleanGrants,
	}, nil
}

func (s *Store) GetAdminByUsername(ctx context.Context, username string) (AdminUser, error) {
	var u AdminUser
	var mustChange, totpEnabled int
	err := s.readDB.QueryRowContext(ctx, `
		SELECT id, username, display_name, password_hash, global_role, status, must_change_password,
		       totp_enabled, totp_secret_enc, totp_pending_enc, totp_last_step, totp_recovery_hashes,
		       created_by, created_at, updated_at, last_login_at
		FROM admin_users WHERE username = ? COLLATE NOCASE`, username,
	).Scan(&u.ID, &u.Username, &u.DisplayName, &u.PasswordHash, &u.GlobalRole, &u.Status, &mustChange,
		&totpEnabled, &u.TotpSecretEnc, &u.TotpPendingEnc, &u.TotpLastStep, &u.TotpRecoveryHashes,
		&u.CreatedBy, &u.CreatedAt, &u.UpdatedAt, &u.LastLoginAt)
	if errors.Is(err, sql.ErrNoRows) {
		return AdminUser{}, ErrNotFound
	}
	if err != nil {
		return AdminUser{}, err
	}
	u.MustChangePassword = mustChange != 0
	u.TotpEnabled = totpEnabled != 0
	u.Grants, err = s.loadGrants(ctx, u.ID)
	return u, err
}

func (s *Store) GetAdminByID(ctx context.Context, id string) (AdminUser, error) {
	var u AdminUser
	var mustChange, totpEnabled int
	err := s.readDB.QueryRowContext(ctx, `
		SELECT id, username, display_name, password_hash, global_role, status, must_change_password,
		       totp_enabled, totp_secret_enc, totp_pending_enc, totp_last_step, totp_recovery_hashes,
		       created_by, created_at, updated_at, last_login_at
		FROM admin_users WHERE id = ?`, id,
	).Scan(&u.ID, &u.Username, &u.DisplayName, &u.PasswordHash, &u.GlobalRole, &u.Status, &mustChange,
		&totpEnabled, &u.TotpSecretEnc, &u.TotpPendingEnc, &u.TotpLastStep, &u.TotpRecoveryHashes,
		&u.CreatedBy, &u.CreatedAt, &u.UpdatedAt, &u.LastLoginAt)
	if errors.Is(err, sql.ErrNoRows) {
		return AdminUser{}, ErrNotFound
	}
	if err != nil {
		return AdminUser{}, err
	}
	u.MustChangePassword = mustChange != 0
	u.TotpEnabled = totpEnabled != 0
	u.Grants, err = s.loadGrants(ctx, u.ID)
	return u, err
}

func (s *Store) ListAdmins(ctx context.Context) ([]AdminUser, error) {
	rows, err := s.readDB.QueryContext(ctx, `
		SELECT id, username, display_name, global_role, status, must_change_password, totp_enabled, created_by, created_at, updated_at, last_login_at
		FROM admin_users ORDER BY created_at ASC`)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	users := make([]AdminUser, 0)
	byIdx := make(map[string]int)
	for rows.Next() {
		var u AdminUser
		var mustChange, totpEnabled int
		if err := rows.Scan(&u.ID, &u.Username, &u.DisplayName, &u.GlobalRole, &u.Status, &mustChange, &totpEnabled, &u.CreatedBy, &u.CreatedAt, &u.UpdatedAt, &u.LastLoginAt); err != nil {
			return nil, err
		}
		u.MustChangePassword = mustChange != 0
		u.TotpEnabled = totpEnabled != 0
		u.Grants = make(map[string]string)
		byIdx[u.ID] = len(users)
		users = append(users, u)
	}
	if err := rows.Err(); err != nil {
		return nil, err
	}

	gRows, err := s.readDB.QueryContext(ctx, `SELECT user_id, module_id, scope FROM admin_module_grants`)
	if err != nil {
		return nil, err
	}
	defer gRows.Close()
	for gRows.Next() {
		var uid, modID, scope string
		if err := gRows.Scan(&uid, &modID, &scope); err != nil {
			return nil, err
		}
		if idx, ok := byIdx[uid]; ok {
			users[idx].Grants[modID] = scope
		}
	}
	return users, gRows.Err()
}

func (s *Store) UpdateAdmin(ctx context.Context, id string, upd AdminUpdate, actor string, now int64) (AdminUser, error) {
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return AdminUser{}, err
	}
	defer func() { _ = tx.Rollback() }()

	var curRole, curStatus, curDisplay string
	var mustChange int
	var username, createdBy string
	var createdAt, lastLoginAt int64
	err = tx.QueryRowContext(ctx, `
		SELECT username, display_name, global_role, status, must_change_password, created_by, created_at, last_login_at
		FROM admin_users WHERE id = ?`, id,
	).Scan(&username, &curDisplay, &curRole, &curStatus, &mustChange, &createdBy, &createdAt, &lastLoginAt)
	if errors.Is(err, sql.ErrNoRows) {
		return AdminUser{}, ErrNotFound
	}
	if err != nil {
		return AdminUser{}, err
	}

	nextDisplay := curDisplay
	if upd.DisplayName != nil {
		nextDisplay = strings.TrimSpace(*upd.DisplayName)
	}
	nextRole := curRole
	if upd.GlobalRole != nil {
		nextRole = *upd.GlobalRole
	}
	nextStatus := curStatus
	if upd.Status != nil {
		nextStatus = *upd.Status
	}

	// Protect the last active SUPER_ADMIN from being disabled or demoted.
	if curRole == hubcontract.RoleSuperAdmin && curStatus == StatusActive &&
		(nextRole != hubcontract.RoleSuperAdmin || nextStatus != StatusActive) {
		var activeSupers int
		if err := tx.QueryRowContext(ctx,
			`SELECT COUNT(1) FROM admin_users WHERE global_role = ? AND status = ?`,
			hubcontract.RoleSuperAdmin, StatusActive,
		).Scan(&activeSupers); err != nil {
			return AdminUser{}, err
		}
		if activeSupers <= 1 {
			return AdminUser{}, ErrLastSuperAdmin
		}
	}

	if _, err := tx.ExecContext(ctx, `
		UPDATE admin_users SET display_name = ?, global_role = ?, status = ?, updated_at = ? WHERE id = ?`,
		nextDisplay, nextRole, nextStatus, now, id,
	); err != nil {
		return AdminUser{}, err
	}

	if upd.Grants != nil {
		if _, err := tx.ExecContext(ctx, `DELETE FROM admin_module_grants WHERE user_id = ?`, id); err != nil {
			return AdminUser{}, err
		}
		for modID, scope := range upd.Grants {
			if !hubcontract.ValidGrantScope(scope) {
				continue
			}
			if _, err := tx.ExecContext(ctx, `
				INSERT INTO admin_module_grants (user_id, module_id, scope, updated_by, updated_at)
				VALUES (?, ?, ?, ?, ?)`,
				id, modID, scope, actor, now,
			); err != nil {
				return AdminUser{}, err
			}
		}
	}

	// Revoke all sessions immediately if disabled or demoted.
	if nextStatus != StatusActive || (curRole == hubcontract.RoleSuperAdmin && nextRole != hubcontract.RoleSuperAdmin) {
		if _, err := tx.ExecContext(ctx, `UPDATE admin_sessions SET revoked_at = ? WHERE user_id = ? AND revoked_at IS NULL`, now, id); err != nil {
			return AdminUser{}, err
		}
	}

	if err := tx.Commit(); err != nil {
		return AdminUser{}, err
	}
	grants, err := s.loadGrants(ctx, id)
	if err != nil {
		return AdminUser{}, err
	}
	return AdminUser{
		ID:                 id,
		Username:           username,
		DisplayName:        nextDisplay,
		GlobalRole:         nextRole,
		Status:             nextStatus,
		MustChangePassword: mustChange != 0,
		CreatedBy:          createdBy,
		CreatedAt:          createdAt,
		UpdatedAt:          now,
		LastLoginAt:        lastLoginAt,
		Grants:             grants,
	}, nil
}

func (s *Store) SetPasswordHash(ctx context.Context, userID, passwordHash string, mustChange bool, revokeAll bool, keepSessionHash string, now int64) error {
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer func() { _ = tx.Rollback() }()
	flag := 0
	if mustChange {
		flag = 1
	}
	res, err := tx.ExecContext(ctx, `
		UPDATE admin_users SET password_hash = ?, must_change_password = ?, updated_at = ? WHERE id = ?`,
		passwordHash, flag, now, userID,
	)
	if err != nil {
		return err
	}
	n, _ := res.RowsAffected()
	if n == 0 {
		return ErrNotFound
	}
	if revokeAll {
		if _, err := tx.ExecContext(ctx, `UPDATE admin_sessions SET revoked_at = ? WHERE user_id = ? AND revoked_at IS NULL`, now, userID); err != nil {
			return err
		}
	} else if keepSessionHash != "" {
		if _, err := tx.ExecContext(ctx, `UPDATE admin_sessions SET revoked_at = ? WHERE user_id = ? AND session_hash != ? AND revoked_at IS NULL`, now, userID, keepSessionHash); err != nil {
			return err
		}
	}
	return tx.Commit()
}

func (s *Store) ResetSuperAdminPassword(ctx context.Context, username string, now int64) (string, error) {
	u, err := s.GetAdminByUsername(ctx, username)
	if err != nil {
		return "", err
	}
	if u.GlobalRole != hubcontract.RoleSuperAdmin {
		return "", errors.New("target user is not a SUPER_ADMIN")
	}
	pw, err := security.GenerateInitialPassword()
	if err != nil {
		return "", err
	}
	hash, err := security.HashPassword(pw)
	if err != nil {
		return "", err
	}
	if err := s.SetPasswordHash(ctx, u.ID, hash, true, true, "", now); err != nil {
		return "", err
	}
	return pw, nil
}

func (s *Store) RecordLoginTime(ctx context.Context, userID string, now int64) {
	_, _ = s.writeDB.ExecContext(ctx, `UPDATE admin_users SET last_login_at = ? WHERE id = ?`, now, userID)
}

func (s *Store) loadGrants(ctx context.Context, userID string) (map[string]string, error) {
	rows, err := s.readDB.QueryContext(ctx, `SELECT module_id, scope FROM admin_module_grants WHERE user_id = ?`, userID)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make(map[string]string)
	for rows.Next() {
		var modID, scope string
		if err := rows.Scan(&modID, &scope); err != nil {
			return nil, err
		}
		out[modID] = scope
	}
	return out, rows.Err()
}
