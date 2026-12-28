package store

import (
	"context"
)

// PurgeUser clears all course-eval personal associations for a deleted community account.
// Accepted catalog corrections and pins survive with request_id nulled.
func (s *Store) PurgeUser(ctx context.Context, userID, actor string, now int64) error {
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer func() { _ = tx.Rollback() }()

	// Collect affected teachers before anonymizing/withdrawing reviews.
	tRows, err := tx.QueryContext(ctx, `SELECT DISTINCT teacher_id FROM reviews WHERE user_id = ?`, userID)
	if err != nil {
		return err
	}
	var teacherIDs []string
	for tRows.Next() {
		var tid string
		if err := tRows.Scan(&tid); err != nil {
			_ = tRows.Close()
			return err
		}
		teacherIDs = append(teacherIDs, tid)
	}
	_ = tRows.Close()
	if err := tRows.Err(); err != nil {
		return err
	}

	// Decrement like_count on reviews liked by this user.
	if _, err := tx.ExecContext(ctx,
		`UPDATE reviews
		 SET like_count = CASE WHEN like_count > 0 THEN like_count - 1 ELSE 0 END,
		     updated_at = ?
		 WHERE id IN (SELECT review_id FROM review_likes WHERE user_id = ?)`,
		now, userID,
	); err != nil {
		return err
	}
	if _, err := tx.ExecContext(ctx, `DELETE FROM review_likes WHERE user_id = ?`, userID); err != nil {
		return err
	}

	// Drop reporter metadata without automatically unfolding moderated content.
	if _, err := tx.ExecContext(ctx,
		`UPDATE reviews SET report_count = MAX(0, report_count - 1), updated_at = ?
		 WHERE id IN (SELECT review_id FROM review_reports WHERE reporter_user_id = ?)`,
		now, userID,
	); err != nil {
		return err
	}
	if _, err := tx.ExecContext(ctx, `DELETE FROM review_reports WHERE reporter_user_id = ?`, userID); err != nil {
		return err
	}

	// Wipe personal comments & user linkage; withdraw from public ratings.
	if _, err := tx.ExecContext(ctx,
		`UPDATE reviews SET user_id = NULL, subnet_hash = '', comment = NULL, comment_visible = 0, status = 'WITHDRAWN', updated_at = ?
		 WHERE user_id = ?`,
		now, userID,
	); err != nil {
		return err
	}

	// Keep data_corrections/correction_pins intact with request_id SET NULL via FK.
	if _, err := tx.ExecContext(ctx, `DELETE FROM governance_requests WHERE requester_user_id = ?`, userID); err != nil {
		return err
	}
	if _, err := tx.ExecContext(ctx, `DELETE FROM review_rate_limits WHERE user_id = ?`, userID); err != nil {
		return err
	}

	minInd, err := getMinIndependentTx(ctx, tx)
	if err != nil {
		return err
	}
	for _, tid := range teacherIDs {
		if err := recalcTeacherRatingsTx(ctx, tx, tid, minInd, now); err != nil {
			return err
		}
	}
	if _, err := bumpCatalogVersionTx(ctx, tx, now); err != nil {
		return err
	}
	if err := insertAuditTx(ctx, tx, actor, "USER_PURGED", "user", userID, "OK", now); err != nil {
		return err
	}
	return tx.Commit()
}
