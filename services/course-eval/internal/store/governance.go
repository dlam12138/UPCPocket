package store

import (
	"context"
	"database/sql"
	"encoding/json"
	"errors"
	"strings"
	"unicode/utf8"

	"github.com/dlam12138/UPCPocket/services/course-eval/internal/domain"
)

var ErrGovernanceNotFound = errors.New("governance request not found")

type GovernanceRequestRecord struct {
	ID               string                       `json:"id"`
	RequestType      domain.GovernanceRequestType `json:"requestType"`
	RequesterKind    string                       `json:"requesterKind"`
	TargetTeacherID  *string                      `json:"targetTeacherId,omitempty"`
	TargetCourseID   *string                      `json:"targetCourseId,omitempty"`
	TargetOfferingID *string                      `json:"targetOfferingId,omitempty"`
	TargetReviewID   *string                      `json:"targetReviewId,omitempty"`
	Statement        string                       `json:"statement"`
	EvidenceSummary  string                       `json:"evidenceSummary,omitempty"`
	Status           domain.GovernanceStatus      `json:"status"`
	Resolution       string                       `json:"resolution,omitempty"`
	CreatedAt        int64                        `json:"createdAt"`
	UpdatedAt        int64                        `json:"updatedAt"`
	ResolvedAt       *int64                       `json:"resolvedAt,omitempty"`
}

type DataCorrectionRecord struct {
	ID           int64           `json:"id"`
	RequestID    *string         `json:"requestId,omitempty"`
	ActorHubUser string          `json:"actorHubUser"`
	TargetType   string          `json:"targetType"`
	TargetID     string          `json:"targetId"`
	Action       string          `json:"action"`
	BeforeJSON   json.RawMessage `json:"before"`
	AfterJSON    json.RawMessage `json:"after"`
	SourceBasis  string          `json:"sourceBasis"`
	CreatedAt    int64           `json:"createdAt"`
}

type CreateGovernanceParams struct {
	ID               string
	RequestType      domain.GovernanceRequestType
	RequesterUserID  string
	RequesterKind    string
	TargetTeacherID  *string
	TargetCourseID   *string
	TargetOfferingID *string
	TargetReviewID   *string
	Statement        string
	EvidenceSummary  string
	Now              int64
}

func (s *Store) CreateGovernanceRequest(ctx context.Context, p CreateGovernanceParams) (GovernanceRequestRecord, error) {
	if !p.RequestType.Valid() {
		return GovernanceRequestRecord{}, domain.ErrValidationFailed
	}
	stmt := strings.TrimSpace(p.Statement)
	if n := utf8.RuneCountInString(stmt); n < 5 || n > 1000 {
		return GovernanceRequestRecord{}, domain.ErrValidationFailed
	}
	ev := strings.TrimSpace(p.EvidenceSummary)
	if utf8.RuneCountInString(ev) > 1000 {
		return GovernanceRequestRecord{}, domain.ErrValidationFailed
	}
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return GovernanceRequestRecord{}, err
	}
	defer func() { _ = tx.Rollback() }()
	if _, err := tx.ExecContext(ctx,
		`INSERT INTO governance_requests (
			id, request_type, requester_user_id, requester_kind,
			target_teacher_id, target_course_id, target_offering_id, target_review_id,
			statement, evidence_summary, status, resolution, created_at, updated_at
		) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'submitted', '', ?, ?)`,
		p.ID, string(p.RequestType), p.RequesterUserID, p.RequesterKind,
		p.TargetTeacherID, p.TargetCourseID, p.TargetOfferingID, p.TargetReviewID,
		stmt, ev, p.Now, p.Now,
	); err != nil {
		return GovernanceRequestRecord{}, err
	}
	if _, err := tx.ExecContext(ctx,
		`INSERT INTO governance_events (request_id, actor_type, actor_id, action, from_status, to_status, note, created_at)
		 VALUES (?, 'user', ?, 'SUBMIT', '', 'submitted', '', ?)`,
		p.ID, p.RequesterUserID, p.Now,
	); err != nil {
		return GovernanceRequestRecord{}, err
	}
	if err := tx.Commit(); err != nil {
		return GovernanceRequestRecord{}, err
	}
	return GovernanceRequestRecord{
		ID: p.ID, RequestType: p.RequestType, RequesterKind: p.RequesterKind,
		TargetTeacherID: p.TargetTeacherID, TargetCourseID: p.TargetCourseID,
		TargetOfferingID: p.TargetOfferingID, TargetReviewID: p.TargetReviewID,
		Statement: stmt, EvidenceSummary: ev, Status: domain.GovernanceStatusSubmitted,
		CreatedAt: p.Now, UpdatedAt: p.Now,
	}, nil
}

func (s *Store) ListMyGovernanceRequests(ctx context.Context, userID string, limit int) ([]GovernanceRequestRecord, error) {
	if limit <= 0 || limit > 50 {
		limit = 20
	}
	return s.queryGovernance(ctx, `requester_user_id = ?`, []any{userID}, limit)
}

func (s *Store) ListAdminGovernanceRequests(ctx context.Context, status string, limit int) ([]GovernanceRequestRecord, error) {
	if limit <= 0 || limit > 100 {
		limit = 50
	}
	if status == "" || status == "ALL" {
		return s.queryGovernance(ctx, `1=1`, nil, limit)
	}
	return s.queryGovernance(ctx, `status = ?`, []any{status}, limit)
}

func (s *Store) queryGovernance(ctx context.Context, where string, args []any, limit int) ([]GovernanceRequestRecord, error) {
	qArgs := append(append([]any{}, args...), limit)
	rows, err := s.readDB.QueryContext(ctx,
		`SELECT id, request_type, requester_kind, target_teacher_id, target_course_id, target_offering_id, target_review_id,
		        statement, evidence_summary, status, resolution, created_at, updated_at, resolved_at
		 FROM governance_requests WHERE `+where+` ORDER BY created_at DESC LIMIT ?`,
		qArgs...,
	)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]GovernanceRequestRecord, 0)
	for rows.Next() {
		var r GovernanceRequestRecord
		var rt, st string
		var tid, cid, oid, rid sql.NullString
		var resAt sql.NullInt64
		if err := rows.Scan(
			&r.ID, &rt, &r.RequesterKind, &tid, &cid, &oid, &rid,
			&r.Statement, &r.EvidenceSummary, &st, &r.Resolution, &r.CreatedAt, &r.UpdatedAt, &resAt,
		); err != nil {
			return nil, err
		}
		r.RequestType = domain.GovernanceRequestType(rt)
		r.Status = domain.GovernanceStatus(st)
		if tid.Valid {
			v := tid.String
			r.TargetTeacherID = &v
		}
		if cid.Valid {
			v := cid.String
			r.TargetCourseID = &v
		}
		if oid.Valid {
			v := oid.String
			r.TargetOfferingID = &v
		}
		if rid.Valid {
			v := rid.String
			r.TargetReviewID = &v
		}
		if resAt.Valid {
			ts := resAt.Int64
			r.ResolvedAt = &ts
		}
		out = append(out, r)
	}
	return out, rows.Err()
}

func (s *Store) WithdrawGovernanceRequest(ctx context.Context, requestID, userID string, now int64) error {
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer func() { _ = tx.Rollback() }()

	var ownerID, status string
	err = tx.QueryRowContext(ctx,
		`SELECT COALESCE(requester_user_id, ''), status FROM governance_requests WHERE id = ?`, requestID,
	).Scan(&ownerID, &status)
	if errors.Is(err, sql.ErrNoRows) {
		return ErrGovernanceNotFound
	}
	if err != nil {
		return err
	}
	if ownerID != userID {
		return ErrForbidden
	}
	if status == string(domain.GovernanceStatusCompleted) || status == string(domain.GovernanceStatusAccepted) || status == string(domain.GovernanceStatusRejected) {
		return domain.ErrValidationFailed
	}
	if _, err := tx.ExecContext(ctx,
		`UPDATE governance_requests SET status = 'withdrawn', updated_at = ?, resolved_at = ? WHERE id = ?`,
		now, now, requestID,
	); err != nil {
		return err
	}
	if _, err := tx.ExecContext(ctx,
		`INSERT INTO governance_events (request_id, actor_type, actor_id, action, from_status, to_status, note, created_at)
		 VALUES (?, 'user', ?, 'WITHDRAW', ?, 'withdrawn', '', ?)`,
		requestID, userID, status, now,
	); err != nil {
		return err
	}
	return tx.Commit()
}

func (s *Store) ProcessGovernanceRequest(ctx context.Context, requestID string, status domain.GovernanceStatus, resolution, actor string, now int64) error {
	if !status.Valid() {
		return domain.ErrValidationFailed
	}
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer func() { _ = tx.Rollback() }()

	var fromStatus string
	err = tx.QueryRowContext(ctx, `SELECT status FROM governance_requests WHERE id = ?`, requestID).Scan(&fromStatus)
	if errors.Is(err, sql.ErrNoRows) {
		return ErrGovernanceNotFound
	}
	if err != nil {
		return err
	}
	var resolvedAt any
	if status == domain.GovernanceStatusAccepted || status == domain.GovernanceStatusRejected || status == domain.GovernanceStatusCompleted {
		resolvedAt = now
	}
	if _, err := tx.ExecContext(ctx,
		`UPDATE governance_requests SET status = ?, resolution = ?, updated_at = ?, resolved_at = COALESCE(?, resolved_at) WHERE id = ?`,
		string(status), strings.TrimSpace(resolution), now, resolvedAt, requestID,
	); err != nil {
		return err
	}
	if _, err := tx.ExecContext(ctx,
		`INSERT INTO governance_events (request_id, actor_type, actor_id, action, from_status, to_status, note, created_at)
		 VALUES (?, 'hub_admin', ?, 'PROCESS', ?, ?, ?, ?)`,
		requestID, actor, fromStatus, string(status), strings.TrimSpace(resolution), now,
	); err != nil {
		return err
	}
	if err := insertAuditTx(ctx, tx, actor, "PROCESS_GOVERNANCE", "governance", requestID, fromStatus+"->"+string(status), now); err != nil {
		return err
	}
	return tx.Commit()
}

type ApplyCorrectionParams struct {
	RequestID   string
	TargetType  string // teacher | course | offering
	TargetID    string
	Action      string // update | remove
	FieldName   string // teacher: name|title|college_id|campus; course: code|name|college_id; offering: relation
	NewValue    string
	SourceBasis string
	Actor       string
	Now         int64
}

// ApplyGovernanceCorrection writes back a verified catalog correction, pins the field
// against future import-seed overwrites, and records an immutable ledger entry.
func (s *Store) ApplyGovernanceCorrection(ctx context.Context, p ApplyCorrectionParams) error {
	basis := strings.TrimSpace(p.SourceBasis)
	if utf8.RuneCountInString(basis) < 10 || utf8.RuneCountInString(basis) > 2000 {
		return domain.ErrValidationFailed
	}
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer func() { _ = tx.Rollback() }()

	var reqExists int
	if err := tx.QueryRowContext(ctx, `SELECT 1 FROM governance_requests WHERE id = ?`, p.RequestID).Scan(&reqExists); errors.Is(err, sql.ErrNoRows) {
		return ErrGovernanceNotFound
	} else if err != nil {
		return err
	}

	var pinTable, pinTargetID, beforeJSON, afterJSON string
	switch p.TargetType {
	case "teacher":
		if p.Action != "update" {
			return domain.ErrValidationFailed
		}
		allowed := map[string]bool{"name": true, "title": true, "college_id": true, "campus": true}
		if !allowed[p.FieldName] {
			return domain.ErrValidationFailed
		}
		var prev sql.NullString
		err := tx.QueryRowContext(ctx, `SELECT `+p.FieldName+` FROM teachers WHERE id = ?`, p.TargetID).Scan(&prev)
		if errors.Is(err, sql.ErrNoRows) {
			return ErrTeacherNotFound
		} else if err != nil {
			return err
		}
		var newVal any
		if strings.TrimSpace(p.NewValue) != "" {
			newVal = strings.TrimSpace(p.NewValue)
		} else if p.FieldName == "name" || p.FieldName == "college_id" {
			return domain.ErrValidationFailed
		}
		if _, err := tx.ExecContext(ctx, `UPDATE teachers SET `+p.FieldName+` = ?, updated_at = ? WHERE id = ?`, newVal, p.Now, p.TargetID); err != nil {
			return err
		}
		bb, _ := json.Marshal(map[string]any{p.FieldName: nullStrToAny(prev)})
		ab, _ := json.Marshal(map[string]any{p.FieldName: newVal})
		beforeJSON, afterJSON = string(bb), string(ab)
		pinTable, pinTargetID = "teachers", p.TargetID

	case "course":
		if p.Action != "update" {
			return domain.ErrValidationFailed
		}
		allowed := map[string]bool{"code": true, "name": true, "college_id": true}
		if !allowed[p.FieldName] {
			return domain.ErrValidationFailed
		}
		var prev sql.NullString
		err := tx.QueryRowContext(ctx, `SELECT `+p.FieldName+` FROM courses WHERE id = ?`, p.TargetID).Scan(&prev)
		if errors.Is(err, sql.ErrNoRows) {
			return ErrOfferingNotFound
		} else if err != nil {
			return err
		}
		var newVal any
		if strings.TrimSpace(p.NewValue) != "" {
			newVal = strings.TrimSpace(p.NewValue)
		} else if p.FieldName == "name" {
			return domain.ErrValidationFailed
		}
		if _, err := tx.ExecContext(ctx, `UPDATE courses SET `+p.FieldName+` = ? WHERE id = ?`, newVal, p.TargetID); err != nil {
			return err
		}
		bb, _ := json.Marshal(map[string]any{p.FieldName: nullStrToAny(prev)})
		ab, _ := json.Marshal(map[string]any{p.FieldName: newVal})
		beforeJSON, afterJSON = string(bb), string(ab)
		pinTable, pinTargetID = "courses", p.TargetID

	case "offering":
		if p.Action != "remove" {
			return domain.ErrValidationFailed
		}
		var tid, cid, termID string
		err := tx.QueryRowContext(ctx,
			`SELECT teacher_id, course_id, term_id FROM course_offerings WHERE id = ?`, p.TargetID,
		).Scan(&tid, &cid, &termID)
		if errors.Is(err, sql.ErrNoRows) {
			return ErrOfferingNotFound
		} else if err != nil {
			return err
		}
		if _, err := tx.ExecContext(ctx, `DELETE FROM course_offerings WHERE id = ?`, p.TargetID); err != nil {
			return err
		}
		pinTable = "course_offerings"
		pinTargetID = offeringPinKey(tid, cid, termID)
		p.FieldName = "relation"
		bb, _ := json.Marshal(map[string]any{"teacherId": tid, "courseId": cid, "termId": termID})
		ab, _ := json.Marshal(map[string]any{"removed": true})
		beforeJSON, afterJSON = string(bb), string(ab)

	default:
		return domain.ErrValidationFailed
	}

	if _, err := tx.ExecContext(ctx,
		`INSERT INTO data_corrections (request_id, actor_hub_user, target_type, target_id, action, before_json, after_json, source_basis, created_at)
		 VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`,
		p.RequestID, p.Actor, p.TargetType, p.TargetID, p.Action, beforeJSON, afterJSON, basis, p.Now,
	); err != nil {
		return err
	}
	if _, err := tx.ExecContext(ctx,
		`INSERT INTO correction_pins (target_table, target_id, field_name, request_id, corrected_value_json, applied_at)
		 VALUES (?, ?, ?, ?, ?, ?)
		 ON CONFLICT(target_table, target_id, field_name) DO UPDATE SET
		     request_id = excluded.request_id,
		     corrected_value_json = excluded.corrected_value_json,
		     applied_at = excluded.applied_at`,
		pinTable, pinTargetID, p.FieldName, p.RequestID, afterJSON, p.Now,
	); err != nil {
		return err
	}
	if _, err := tx.ExecContext(ctx,
		`UPDATE governance_requests SET status = 'completed', resolution = ?, updated_at = ?, resolved_at = ? WHERE id = ?`,
		"已采纳并写回目录（已锁定防重导覆盖）", p.Now, p.Now, p.RequestID,
	); err != nil {
		return err
	}
	if _, err := tx.ExecContext(ctx,
		`INSERT INTO governance_events (request_id, actor_type, actor_id, action, from_status, to_status, note, created_at)
		 VALUES (?, 'hub_admin', ?, 'APPLY_CORRECTION', '', 'completed', ?, ?)`,
		p.RequestID, p.Actor, p.TargetType+":"+p.FieldName, p.Now,
	); err != nil {
		return err
	}
	if _, err := bumpCatalogVersionTx(ctx, tx, p.Now); err != nil {
		return err
	}
	if err := insertAuditTx(ctx, tx, p.Actor, "APPLY_CORRECTION", p.TargetType, p.TargetID, p.FieldName, p.Now); err != nil {
		return err
	}
	return tx.Commit()
}

func (s *Store) ListDataCorrections(ctx context.Context, limit int) ([]DataCorrectionRecord, error) {
	if limit <= 0 || limit > 100 {
		limit = 50
	}
	rows, err := s.readDB.QueryContext(ctx,
		`SELECT id, request_id, actor_hub_user, target_type, target_id, action, before_json, after_json, source_basis, created_at
		 FROM data_corrections ORDER BY id DESC LIMIT ?`,
		limit,
	)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]DataCorrectionRecord, 0)
	for rows.Next() {
		var r DataCorrectionRecord
		var reqID sql.NullString
		var beforeRaw, afterRaw string
		if err := rows.Scan(&r.ID, &reqID, &r.ActorHubUser, &r.TargetType, &r.TargetID, &r.Action, &beforeRaw, &afterRaw, &r.SourceBasis, &r.CreatedAt); err != nil {
			return nil, err
		}
		if reqID.Valid {
			v := reqID.String
			r.RequestID = &v
		}
		r.BeforeJSON = json.RawMessage(beforeRaw)
		r.AfterJSON = json.RawMessage(afterRaw)
		out = append(out, r)
	}
	return out, rows.Err()
}

func nullStrToAny(ns sql.NullString) any {
	if !ns.Valid {
		return nil
	}
	return ns.String
}
