package store

import (
	"context"
	"strings"
)

type AuditLog struct {
	ID        int64  `json:"id"`
	Actor     string `json:"actor"`
	Action    string `json:"action"`
	ModuleID  string `json:"moduleId"`
	Target    string `json:"target"`
	Detail    string `json:"detail"`
	CreatedAt int64  `json:"createdAt"`
}

func (s *Store) AppendAuditLog(ctx context.Context, actor, action, moduleID, target, detail string, now int64) {
	_, _ = s.writeDB.ExecContext(ctx, `
		INSERT INTO hub_audit_logs (actor, action, module_id, target, detail, created_at)
		VALUES (?, ?, ?, ?, ?, ?)`,
		truncate(actor, 64),
		truncate(action, 64),
		truncate(moduleID, 32),
		truncate(target, 128),
		truncate(detail, 256),
		now,
	)
}

func (s *Store) ListAuditLogs(ctx context.Context, moduleFilter, actorFilter string, limit int) ([]AuditLog, error) {
	if limit <= 0 || limit > 200 {
		limit = 50
	}
	var clauses []string
	var args []any
	if m := strings.TrimSpace(moduleFilter); m != "" {
		clauses = append(clauses, "module_id = ?")
		args = append(args, m)
	}
	if a := strings.TrimSpace(actorFilter); a != "" {
		clauses = append(clauses, "actor = ?")
		args = append(args, a)
	}
	query := `SELECT id, actor, action, module_id, target, detail, created_at FROM hub_audit_logs`
	if len(clauses) > 0 {
		query += " WHERE " + strings.Join(clauses, " AND ")
	}
	query += " ORDER BY id DESC LIMIT ?"
	args = append(args, limit)

	rows, err := s.readDB.QueryContext(ctx, query, args...)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]AuditLog, 0)
	for rows.Next() {
		var l AuditLog
		if err := rows.Scan(&l.ID, &l.Actor, &l.Action, &l.ModuleID, &l.Target, &l.Detail, &l.CreatedAt); err != nil {
			return nil, err
		}
		out = append(out, l)
	}
	return out, rows.Err()
}

func truncate(s string, maxLen int) string {
	s = strings.TrimSpace(s)
	if len(s) <= maxLen {
		return s
	}
	return s[:maxLen]
}
