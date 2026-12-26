package store

import (
	"context"
	"database/sql"
	"encoding/base64"
	"encoding/json"
	"errors"
	"strings"

	"github.com/dlam12138/UPCPocket/services/dining/internal/domain"
)

var (
	ErrDuplicateReview = errors.New("duplicate active review")
	ErrReviewNotFound  = errors.New("review not found")
	ErrForbidden       = errors.New("forbidden")
	ErrAlreadyReported = errors.New("already reported")
	ErrImageNotFound   = errors.New("review image not found")
)

type ReviewImageRecord struct {
	ID                 string `json:"id"`
	ReviewID           string `json:"-"`
	SortOrder          int    `json:"sortOrder"`
	SHA256             string `json:"-"`
	MimeType           string `json:"mimeType"`
	Width              int    `json:"width"`
	Height             int    `json:"height"`
	SizeBytes          int64  `json:"sizeBytes"`
	ThumbSizeBytes     int64  `json:"thumbSizeBytes"`
	StorageRelPath     string `json:"-"`
	ThumbRelPath       string `json:"-"`
	ModerationState    string `json:"-"`
	ModerationProvider string `json:"-"`
	CreatedAt          int64  `json:"-"`
	FullURL            string `json:"fullUrl"`
	ThumbURL           string `json:"thumbUrl"`
}

type ReviewRecord struct {
	ID               string              `json:"id"`
	StallID          string              `json:"stallId"`
	StallName        string              `json:"stallName,omitempty"`
	UserID           string              `json:"userId"`
	AuthorNickname   string              `json:"authorNickname"`
	TasteScore       int                 `json:"tasteScore"`
	ValueScore       int                 `json:"valueScore"`
	SpeedScore       int                 `json:"speedScore"`
	OverallScore     float64             `json:"overallScore"`
	Content          string              `json:"content"`
	SpentYuan        *float64            `json:"spentYuan,omitempty"`
	RecommendedDish  string              `json:"recommendedDish,omitempty"`
	Status           domain.ReviewStatus `json:"status"`
	ModerationReason string              `json:"moderationReason,omitempty"`
	LikeCount        int                 `json:"likeCount"`
	ReportCount      int                 `json:"reportCount"`
	LikedByMe        bool                `json:"likedByMe"`
	IsMine           bool                `json:"isMine"`
	Images           []ReviewImageRecord `json:"images"`
	CreatedAt        int64               `json:"createdAt"`
	UpdatedAt        int64               `json:"updatedAt"`
}

type CreateReviewParams struct {
	ID               string
	StallID          string
	UserID           string
	TasteScore       int
	ValueScore       int
	SpeedScore       int
	Content          string
	SpentYuan        *float64
	RecommendedDish  string
	Status           domain.ReviewStatus
	ModerationReason string
	Images           []ReviewImageRecord
	Now              int64
}

type UpdateReviewParams struct {
	ReviewID         string
	UserID           string
	TasteScore       int
	ValueScore       int
	SpeedScore       int
	Content          string
	SpentYuan        *float64
	RecommendedDish  string
	Status           domain.ReviewStatus
	ModerationReason string
	KeepImageIDs     []string
	NewImages        []ReviewImageRecord
	Now              int64
}

type reviewCursor struct {
	Sort      string `json:"s"`
	LikeCount int    `json:"l"`
	CreatedAt int64  `json:"t"`
	ID        string `json:"i"`
}

func encodeCursor(c reviewCursor) string {
	b, _ := json.Marshal(c)
	return base64.RawURLEncoding.EncodeToString(b)
}

func decodeCursor(raw string) (reviewCursor, bool) {
	if raw == "" {
		return reviewCursor{}, false
	}
	b, err := base64.RawURLEncoding.DecodeString(raw)
	if err != nil {
		return reviewCursor{}, false
	}
	var c reviewCursor
	if err := json.Unmarshal(b, &c); err != nil || c.ID == "" {
		return reviewCursor{}, false
	}
	return c, true
}

func recalcStallAggregatesTx(ctx context.Context, tx *sql.Tx, stallID string, now int64) (StallSummary, error) {
	var cnt int
	var avgScore, avgTaste, avgValue, avgSpeed sql.NullFloat64
	err := tx.QueryRowContext(ctx,
		`SELECT COUNT(*), AVG(overall_score), AVG(taste_score), AVG(value_score), AVG(speed_score)
		 FROM reviews
		 WHERE stall_id = ? AND status = 'PUBLISHED'`,
		stallID,
	).Scan(&cnt, &avgScore, &avgTaste, &avgValue, &avgSpeed)
	if err != nil {
		return StallSummary{}, err
	}
	if cnt == 0 {
		avgScore = sql.NullFloat64{}
		avgTaste = sql.NullFloat64{}
		avgValue = sql.NullFloat64{}
		avgSpeed = sql.NullFloat64{}
	}
	if _, err := tx.ExecContext(ctx,
		`UPDATE stalls
		 SET review_count = ?, avg_score = ?, avg_taste = ?, avg_value = ?, avg_speed = ?, updated_at = ?
		 WHERE id = ?`,
		cnt, avgScore, avgTaste, avgValue, avgSpeed, now, stallID,
	); err != nil {
		return StallSummary{}, err
	}
	sum := StallSummary{ID: stallID, ReviewCount: cnt, UpdatedAt: now}
	if avgScore.Valid {
		v := avgScore.Float64
		sum.AvgScore = &v
	}
	if avgTaste.Valid {
		v := avgTaste.Float64
		sum.AvgTaste = &v
	}
	if avgValue.Valid {
		v := avgValue.Float64
		sum.AvgValue = &v
	}
	if avgSpeed.Valid {
		v := avgSpeed.Float64
		sum.AvgSpeed = &v
	}
	return sum, nil
}

func (s *Store) CreateReview(ctx context.Context, p CreateReviewParams) (ReviewRecord, StallSummary, error) {
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return ReviewRecord{}, StallSummary{}, err
	}
	defer func() { _ = tx.Rollback() }()

	var exists int
	if err := tx.QueryRowContext(ctx, `SELECT 1 FROM stalls WHERE id = ?`, p.StallID).Scan(&exists); errors.Is(err, sql.ErrNoRows) {
		return ReviewRecord{}, StallSummary{}, ErrStallNotFound
	} else if err != nil {
		return ReviewRecord{}, StallSummary{}, err
	}

	overall := domain.ComputeOverallScore(p.TasteScore, p.ValueScore, p.SpeedScore)
	var spent sql.NullFloat64
	if p.SpentYuan != nil {
		spent = sql.NullFloat64{Float64: *p.SpentYuan, Valid: true}
	}

	_, err = tx.ExecContext(ctx,
		`INSERT INTO reviews (
			id, stall_id, user_id, taste_score, value_score, speed_score, overall_score,
			content, spent_yuan, recommended_dish, status, moderation_reason,
			like_count, report_count, created_at, updated_at
		) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, 0, ?, ?)`,
		p.ID, p.StallID, p.UserID, p.TasteScore, p.ValueScore, p.SpeedScore, overall,
		p.Content, spent, p.RecommendedDish, string(p.Status), p.ModerationReason, p.Now, p.Now,
	)
	if isUniqueConstraintErr(err) {
		return ReviewRecord{}, StallSummary{}, ErrDuplicateReview
	}
	if err != nil {
		return ReviewRecord{}, StallSummary{}, err
	}

	for idx, img := range p.Images {
		if _, err := tx.ExecContext(ctx,
			`INSERT INTO review_images (
				id, review_id, sort_order, sha256, mime_type, width, height,
				size_bytes, thumb_size_bytes, storage_rel_path, thumb_rel_path,
				moderation_state, moderation_provider, created_at
			) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
			img.ID, p.ID, idx, img.SHA256, img.MimeType, img.Width, img.Height,
			img.SizeBytes, img.ThumbSizeBytes, img.StorageRelPath, img.ThumbRelPath,
			img.ModerationState, img.ModerationProvider, p.Now,
		); err != nil {
			return ReviewRecord{}, StallSummary{}, err
		}
	}

	summary, err := recalcStallAggregatesTx(ctx, tx, p.StallID, p.Now)
	if err != nil {
		return ReviewRecord{}, StallSummary{}, err
	}
	if err := tx.Commit(); err != nil {
		return ReviewRecord{}, StallSummary{}, err
	}

	rec, err := s.getReviewByIDInternal(ctx, p.ID, p.UserID, false)
	return rec, summary, err
}

func (s *Store) GetReviewForAuthorCheck(ctx context.Context, reviewID string) (stallID, userID string, status domain.ReviewStatus, existingImages []ReviewImageRecord, err error) {
	var st string
	err = s.readDB.QueryRowContext(ctx,
		`SELECT stall_id, user_id, status FROM reviews WHERE id = ?`, reviewID,
	).Scan(&stallID, &userID, &st)
	if errors.Is(err, sql.ErrNoRows) {
		return "", "", "", nil, ErrReviewNotFound
	}
	if err != nil {
		return "", "", "", nil, err
	}
	status = domain.ReviewStatus(st)
	imgs, err := s.loadReviewImages(ctx, []string{reviewID}, false)
	if err != nil {
		return "", "", "", nil, err
	}
	return stallID, userID, status, imgs[reviewID], nil
}

// UpdateReview modifies an author's editable review atomically and returns removed image disk paths.
func (s *Store) UpdateReview(ctx context.Context, p UpdateReviewParams) (ReviewRecord, StallSummary, []string, error) {
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return ReviewRecord{}, StallSummary{}, nil, err
	}
	defer func() { _ = tx.Rollback() }()

	var stallID, ownerID, curStatus string
	err = tx.QueryRowContext(ctx,
		`SELECT stall_id, user_id, status FROM reviews WHERE id = ?`, p.ReviewID,
	).Scan(&stallID, &ownerID, &curStatus)
	if errors.Is(err, sql.ErrNoRows) {
		return ReviewRecord{}, StallSummary{}, nil, ErrReviewNotFound
	}
	if err != nil {
		return ReviewRecord{}, StallSummary{}, nil, err
	}
	if ownerID != p.UserID {
		return ReviewRecord{}, StallSummary{}, nil, ErrForbidden
	}
	if curStatus == string(domain.ReviewStatusRemoved) || curStatus == string(domain.ReviewStatusRejected) {
		return ReviewRecord{}, StallSummary{}, nil, ErrReviewNotFound
	}

	keepSet := make(map[string]struct{}, len(p.KeepImageIDs))
	for _, id := range p.KeepImageIDs {
		keepSet[id] = struct{}{}
	}

	rows, err := tx.QueryContext(ctx,
		`SELECT id, storage_rel_path, thumb_rel_path FROM review_images WHERE review_id = ? ORDER BY sort_order ASC`,
		p.ReviewID,
	)
	if err != nil {
		return ReviewRecord{}, StallSummary{}, nil, err
	}
	type oldImg struct {
		id, full, thumb string
	}
	var olds []oldImg
	for rows.Next() {
		var o oldImg
		if err := rows.Scan(&o.id, &o.full, &o.thumb); err != nil {
			_ = rows.Close()
			return ReviewRecord{}, StallSummary{}, nil, err
		}
		olds = append(olds, o)
	}
	_ = rows.Close()

	var droppedPaths []string
	var keptIDs []string
	for _, o := range olds {
		if _, keep := keepSet[o.id]; keep {
			keptIDs = append(keptIDs, o.id)
		} else {
			if _, err := tx.ExecContext(ctx, `DELETE FROM review_images WHERE id = ?`, o.id); err != nil {
				return ReviewRecord{}, StallSummary{}, nil, err
			}
			droppedPaths = append(droppedPaths, o.full, o.thumb)
		}
	}

	// Re-index kept images.
	sortIdx := 0
	for _, id := range keptIDs {
		if _, err := tx.ExecContext(ctx, `UPDATE review_images SET sort_order = ? WHERE id = ?`, sortIdx, id); err != nil {
			return ReviewRecord{}, StallSummary{}, nil, err
		}
		sortIdx++
	}
	for _, img := range p.NewImages {
		if _, err := tx.ExecContext(ctx,
			`INSERT INTO review_images (
				id, review_id, sort_order, sha256, mime_type, width, height,
				size_bytes, thumb_size_bytes, storage_rel_path, thumb_rel_path,
				moderation_state, moderation_provider, created_at
			) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
			img.ID, p.ReviewID, sortIdx, img.SHA256, img.MimeType, img.Width, img.Height,
			img.SizeBytes, img.ThumbSizeBytes, img.StorageRelPath, img.ThumbRelPath,
			img.ModerationState, img.ModerationProvider, p.Now,
		); err != nil {
			return ReviewRecord{}, StallSummary{}, nil, err
		}
		sortIdx++
	}

	overall := domain.ComputeOverallScore(p.TasteScore, p.ValueScore, p.SpeedScore)
	var spent sql.NullFloat64
	if p.SpentYuan != nil {
		spent = sql.NullFloat64{Float64: *p.SpentYuan, Valid: true}
	}
	if _, err := tx.ExecContext(ctx,
		`UPDATE reviews
		 SET taste_score = ?, value_score = ?, speed_score = ?, overall_score = ?,
		     content = ?, spent_yuan = ?, recommended_dish = ?, status = ?,
		     moderation_reason = ?, updated_at = ?
		 WHERE id = ?`,
		p.TasteScore, p.ValueScore, p.SpeedScore, overall,
		p.Content, spent, p.RecommendedDish, string(p.Status), p.ModerationReason, p.Now, p.ReviewID,
	); err != nil {
		return ReviewRecord{}, StallSummary{}, nil, err
	}

	summary, err := recalcStallAggregatesTx(ctx, tx, stallID, p.Now)
	if err != nil {
		return ReviewRecord{}, StallSummary{}, nil, err
	}
	if err := tx.Commit(); err != nil {
		return ReviewRecord{}, StallSummary{}, nil, err
	}

	rec, err := s.getReviewByIDInternal(ctx, p.ReviewID, p.UserID, false)
	return rec, summary, droppedPaths, err
}

func (s *Store) DeleteReviewByAuthor(ctx context.Context, reviewID, userID string, now int64) (StallSummary, []string, error) {
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return StallSummary{}, nil, err
	}
	defer func() { _ = tx.Rollback() }()

	var stallID, ownerID, status string
	err = tx.QueryRowContext(ctx, `SELECT stall_id, user_id, status FROM reviews WHERE id = ?`, reviewID).
		Scan(&stallID, &ownerID, &status)
	if errors.Is(err, sql.ErrNoRows) {
		return StallSummary{}, nil, ErrReviewNotFound
	}
	if err != nil {
		return StallSummary{}, nil, err
	}
	if ownerID != userID {
		return StallSummary{}, nil, ErrForbidden
	}
	if status == string(domain.ReviewStatusRemoved) {
		return StallSummary{}, nil, ErrReviewNotFound
	}

	paths, err := collectAndDeleteReviewImagesTx(ctx, tx, reviewID)
	if err != nil {
		return StallSummary{}, nil, err
	}
	if _, err := tx.ExecContext(ctx,
		`UPDATE reviews SET status = 'REMOVED', moderation_reason = 'AUTHOR_DELETED', updated_at = ? WHERE id = ?`,
		now, reviewID,
	); err != nil {
		return StallSummary{}, nil, err
	}
	summary, err := recalcStallAggregatesTx(ctx, tx, stallID, now)
	if err != nil {
		return StallSummary{}, nil, err
	}
	if err := tx.Commit(); err != nil {
		return StallSummary{}, nil, err
	}
	return summary, paths, nil
}

func collectAndDeleteReviewImagesTx(ctx context.Context, tx *sql.Tx, reviewID string) ([]string, error) {
	rows, err := tx.QueryContext(ctx, `SELECT storage_rel_path, thumb_rel_path FROM review_images WHERE review_id = ?`, reviewID)
	if err != nil {
		return nil, err
	}
	var paths []string
	for rows.Next() {
		var full, thumb string
		if err := rows.Scan(&full, &thumb); err != nil {
			_ = rows.Close()
			return nil, err
		}
		if full != "" {
			paths = append(paths, full)
		}
		if thumb != "" {
			paths = append(paths, thumb)
		}
	}
	_ = rows.Close()
	if _, err := tx.ExecContext(ctx, `DELETE FROM review_images WHERE review_id = ?`, reviewID); err != nil {
		return nil, err
	}
	return paths, nil
}

func (s *Store) ListStallReviews(ctx context.Context, stallID, sortMode, cursorRaw string, limit int, viewerUserID string) ([]ReviewRecord, string, error) {
	if limit <= 0 || limit > 30 {
		limit = 20
	}
	if sortMode != "hot" {
		sortMode = "latest"
	}

	args := []any{stallID}
	where := "r.stall_id = ? AND r.status = 'PUBLISHED'"
	if cur, ok := decodeCursor(cursorRaw); ok && cur.Sort == sortMode {
		if sortMode == "hot" {
			where += " AND (r.like_count < ? OR (r.like_count = ? AND (r.created_at < ? OR (r.created_at = ? AND r.id < ?))))"
			args = append(args, cur.LikeCount, cur.LikeCount, cur.CreatedAt, cur.CreatedAt, cur.ID)
		} else {
			where += " AND (r.created_at < ? OR (r.created_at = ? AND r.id < ?))"
			args = append(args, cur.CreatedAt, cur.CreatedAt, cur.ID)
		}
	}
	orderBy := "r.created_at DESC, r.id DESC"
	if sortMode == "hot" {
		orderBy = "r.like_count DESC, r.created_at DESC, r.id DESC"
	}
	args = append(args, limit+1)

	rows, err := s.readDB.QueryContext(ctx,
		`SELECT r.id, r.stall_id, st.short_name, r.user_id, u.nickname,
		        r.taste_score, r.value_score, r.speed_score, r.overall_score,
		        r.content, r.spent_yuan, r.recommended_dish, r.status, r.moderation_reason,
		        r.like_count, r.report_count, r.created_at, r.updated_at
		 FROM reviews r
		 JOIN users u ON u.id = r.user_id
		 JOIN stalls st ON st.id = r.stall_id
		 WHERE `+where+`
		 ORDER BY `+orderBy+`
		 LIMIT ?`,
		args...,
	)
	if err != nil {
		return nil, "", err
	}
	items, err := scanReviewRows(rows, viewerUserID)
	_ = rows.Close()
	if err != nil {
		return nil, "", err
	}

	nextCursor := ""
	if len(items) > limit {
		items = items[:limit]
		last := items[len(items)-1]
		nextCursor = encodeCursor(reviewCursor{
			Sort:      sortMode,
			LikeCount: last.LikeCount,
			CreatedAt: last.CreatedAt,
			ID:        last.ID,
		})
	}
	if err := s.hydrateReviews(ctx, items, viewerUserID, false); err != nil {
		return nil, "", err
	}
	return items, nextCursor, nil
}

func (s *Store) ListMyReviews(ctx context.Context, userID, cursorRaw string, limit int) ([]ReviewRecord, string, error) {
	if limit <= 0 || limit > 30 {
		limit = 20
	}
	args := []any{userID}
	where := "r.user_id = ? AND r.status != 'REMOVED'"
	if cur, ok := decodeCursor(cursorRaw); ok {
		where += " AND (r.created_at < ? OR (r.created_at = ? AND r.id < ?))"
		args = append(args, cur.CreatedAt, cur.CreatedAt, cur.ID)
	}
	args = append(args, limit+1)
	rows, err := s.readDB.QueryContext(ctx,
		`SELECT r.id, r.stall_id, st.short_name, r.user_id, u.nickname,
		        r.taste_score, r.value_score, r.speed_score, r.overall_score,
		        r.content, r.spent_yuan, r.recommended_dish, r.status, r.moderation_reason,
		        r.like_count, r.report_count, r.created_at, r.updated_at
		 FROM reviews r
		 JOIN users u ON u.id = r.user_id
		 JOIN stalls st ON st.id = r.stall_id
		 WHERE `+where+`
		 ORDER BY r.created_at DESC, r.id DESC
		 LIMIT ?`,
		args...,
	)
	if err != nil {
		return nil, "", err
	}
	items, err := scanReviewRows(rows, userID)
	_ = rows.Close()
	if err != nil {
		return nil, "", err
	}
	nextCursor := ""
	if len(items) > limit {
		items = items[:limit]
		last := items[len(items)-1]
		nextCursor = encodeCursor(reviewCursor{Sort: "mine", CreatedAt: last.CreatedAt, ID: last.ID})
	}
	if err := s.hydrateReviews(ctx, items, userID, false); err != nil {
		return nil, "", err
	}
	return items, nextCursor, nil
}

func (s *Store) getReviewByIDInternal(ctx context.Context, reviewID, viewerUserID string, adminURLs bool) (ReviewRecord, error) {
	rows, err := s.readDB.QueryContext(ctx,
		`SELECT r.id, r.stall_id, st.short_name, r.user_id, u.nickname,
		        r.taste_score, r.value_score, r.speed_score, r.overall_score,
		        r.content, r.spent_yuan, r.recommended_dish, r.status, r.moderation_reason,
		        r.like_count, r.report_count, r.created_at, r.updated_at
		 FROM reviews r
		 JOIN users u ON u.id = r.user_id
		 JOIN stalls st ON st.id = r.stall_id
		 WHERE r.id = ?`,
		reviewID,
	)
	if err != nil {
		return ReviewRecord{}, err
	}
	items, err := scanReviewRows(rows, viewerUserID)
	_ = rows.Close()
	if err != nil {
		return ReviewRecord{}, err
	}
	if len(items) == 0 {
		return ReviewRecord{}, ErrReviewNotFound
	}
	if err := s.hydrateReviews(ctx, items, viewerUserID, adminURLs); err != nil {
		return ReviewRecord{}, err
	}
	return items[0], nil
}

func scanReviewRows(rows *sql.Rows, viewerUserID string) ([]ReviewRecord, error) {
	items := make([]ReviewRecord, 0)
	for rows.Next() {
		var r ReviewRecord
		var spent sql.NullFloat64
		var status string
		if err := rows.Scan(
			&r.ID, &r.StallID, &r.StallName, &r.UserID, &r.AuthorNickname,
			&r.TasteScore, &r.ValueScore, &r.SpeedScore, &r.OverallScore,
			&r.Content, &spent, &r.RecommendedDish, &status, &r.ModerationReason,
			&r.LikeCount, &r.ReportCount, &r.CreatedAt, &r.UpdatedAt,
		); err != nil {
			return nil, err
		}
		if spent.Valid {
			v := spent.Float64
			r.SpentYuan = &v
		}
		r.Status = domain.ReviewStatus(status)
		r.IsMine = viewerUserID != "" && r.UserID == viewerUserID
		r.Images = []ReviewImageRecord{}
		items = append(items, r)
	}
	return items, rows.Err()
}

func (s *Store) hydrateReviews(ctx context.Context, items []ReviewRecord, viewerUserID string, adminURLs bool) error {
	if len(items) == 0 {
		return nil
	}
	ids := make([]string, len(items))
	for i := range items {
		ids[i] = items[i].ID
	}
	imgMap, err := s.loadReviewImages(ctx, ids, adminURLs)
	if err != nil {
		return err
	}
	for i := range items {
		if imgs, ok := imgMap[items[i].ID]; ok {
			items[i].Images = imgs
		}
	}
	if viewerUserID != "" {
		placeholders := strings.TrimRight(strings.Repeat("?,", len(ids)), ",")
		args := make([]any, 0, len(ids)+1)
		args = append(args, viewerUserID)
		for _, id := range ids {
			args = append(args, id)
		}
		lRows, err := s.readDB.QueryContext(ctx,
			`SELECT review_id FROM review_likes WHERE user_id = ? AND review_id IN (`+placeholders+`)`,
			args...,
		)
		if err != nil {
			return err
		}
		liked := make(map[string]struct{})
		for lRows.Next() {
			var rid string
			if err := lRows.Scan(&rid); err != nil {
				_ = lRows.Close()
				return err
			}
			liked[rid] = struct{}{}
		}
		_ = lRows.Close()
		for i := range items {
			_, items[i].LikedByMe = liked[items[i].ID]
		}
	}
	return nil
}

func (s *Store) loadReviewImages(ctx context.Context, reviewIDs []string, adminURLs bool) (map[string][]ReviewImageRecord, error) {
	out := make(map[string][]ReviewImageRecord)
	if len(reviewIDs) == 0 {
		return out, nil
	}
	placeholders := strings.TrimRight(strings.Repeat("?,", len(reviewIDs)), ",")
	args := make([]any, len(reviewIDs))
	for i, id := range reviewIDs {
		args[i] = id
	}
	rows, err := s.readDB.QueryContext(ctx,
		`SELECT id, review_id, sort_order, sha256, mime_type, width, height,
		        size_bytes, thumb_size_bytes, storage_rel_path, thumb_rel_path,
		        moderation_state, moderation_provider, created_at
		 FROM review_images
		 WHERE review_id IN (`+placeholders+`)
		 ORDER BY review_id ASC, sort_order ASC`,
		args...,
	)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	for rows.Next() {
		var img ReviewImageRecord
		if err := rows.Scan(
			&img.ID, &img.ReviewID, &img.SortOrder, &img.SHA256, &img.MimeType,
			&img.Width, &img.Height, &img.SizeBytes, &img.ThumbSizeBytes,
			&img.StorageRelPath, &img.ThumbRelPath, &img.ModerationState,
			&img.ModerationProvider, &img.CreatedAt,
		); err != nil {
			return nil, err
		}
		basePath := "/api/v1/review-images/" + img.ID
		if adminURLs {
			basePath = "/admin/api/v1/review-images/" + img.ID
		}
		img.FullURL = basePath + "?size=full"
		img.ThumbURL = basePath + "?size=thumb"
		out[img.ReviewID] = append(out[img.ReviewID], img)
	}
	return out, rows.Err()
}

func (s *Store) GetReviewImageForPublic(ctx context.Context, imageID string) (ReviewImageRecord, error) {
	var img ReviewImageRecord
	err := s.readDB.QueryRowContext(ctx,
		`SELECT i.id, i.review_id, i.mime_type, i.storage_rel_path, i.thumb_rel_path
		 FROM review_images i
		 JOIN reviews r ON r.id = i.review_id
		 WHERE i.id = ? AND r.status = 'PUBLISHED'`,
		imageID,
	).Scan(&img.ID, &img.ReviewID, &img.MimeType, &img.StorageRelPath, &img.ThumbRelPath)
	if errors.Is(err, sql.ErrNoRows) {
		return ReviewImageRecord{}, ErrImageNotFound
	}
	return img, err
}

func (s *Store) GetReviewImageForAdmin(ctx context.Context, imageID string) (ReviewImageRecord, error) {
	var img ReviewImageRecord
	err := s.readDB.QueryRowContext(ctx,
		`SELECT id, review_id, mime_type, storage_rel_path, thumb_rel_path
		 FROM review_images WHERE id = ?`,
		imageID,
	).Scan(&img.ID, &img.ReviewID, &img.MimeType, &img.StorageRelPath, &img.ThumbRelPath)
	if errors.Is(err, sql.ErrNoRows) {
		return ReviewImageRecord{}, ErrImageNotFound
	}
	return img, err
}

func (s *Store) SetReviewLike(ctx context.Context, reviewID, userID string, like bool, now int64) (liked bool, likeCount int, err error) {
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return false, 0, err
	}
	defer func() { _ = tx.Rollback() }()

	var status string
	err = tx.QueryRowContext(ctx, `SELECT status FROM reviews WHERE id = ?`, reviewID).Scan(&status)
	if errors.Is(err, sql.ErrNoRows) || status != string(domain.ReviewStatusPublished) {
		return false, 0, ErrReviewNotFound
	}
	if err != nil {
		return false, 0, err
	}

	if like {
		if _, err := tx.ExecContext(ctx,
			`INSERT OR IGNORE INTO review_likes (review_id, user_id, created_at) VALUES (?, ?, ?)`,
			reviewID, userID, now,
		); err != nil {
			return false, 0, err
		}
	} else {
		if _, err := tx.ExecContext(ctx,
			`DELETE FROM review_likes WHERE review_id = ? AND user_id = ?`,
			reviewID, userID,
		); err != nil {
			return false, 0, err
		}
	}

	if err := tx.QueryRowContext(ctx, `SELECT COUNT(*) FROM review_likes WHERE review_id = ?`, reviewID).Scan(&likeCount); err != nil {
		return false, 0, err
	}
	if _, err := tx.ExecContext(ctx, `UPDATE reviews SET like_count = ? WHERE id = ?`, likeCount, reviewID); err != nil {
		return false, 0, err
	}
	if err := tx.Commit(); err != nil {
		return false, 0, err
	}
	return like, likeCount, nil
}

func (s *Store) ListFavorites(ctx context.Context, userID string) ([]string, error) {
	rows, err := s.readDB.QueryContext(ctx,
		`SELECT stall_id FROM user_favorites WHERE user_id = ? ORDER BY created_at DESC, stall_id ASC`,
		userID,
	)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]string, 0)
	for rows.Next() {
		var id string
		if err := rows.Scan(&id); err != nil {
			return nil, err
		}
		out = append(out, id)
	}
	return out, rows.Err()
}

func (s *Store) SetFavorite(ctx context.Context, userID, stallID string, fav bool, now int64) error {
	if fav {
		exists, err := s.StallExists(ctx, stallID)
		if err != nil {
			return err
		}
		if !exists {
			return ErrStallNotFound
		}
		_, err = s.writeDB.ExecContext(ctx,
			`INSERT OR IGNORE INTO user_favorites (user_id, stall_id, created_at) VALUES (?, ?, ?)`,
			userID, stallID, now,
		)
		return err
	}
	_, err := s.writeDB.ExecContext(ctx,
		`DELETE FROM user_favorites WHERE user_id = ? AND stall_id = ?`,
		userID, stallID,
	)
	return err
}

// ReportReview records a deduplicated report (unique by both user_id and ip_hash) and auto-folds at threshold.
func (s *Store) ReportReview(ctx context.Context, reviewID, reporterUserID, reporterIPHash string, reason domain.ReportReason, note string, foldThreshold int, now int64) (folded bool, reportCount int, err error) {
	if foldThreshold < 1 {
		foldThreshold = 3
	}
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return false, 0, err
	}
	defer func() { _ = tx.Rollback() }()

	var stallID, status string
	err = tx.QueryRowContext(ctx, `SELECT stall_id, status FROM reviews WHERE id = ?`, reviewID).Scan(&stallID, &status)
	if errors.Is(err, sql.ErrNoRows) || status != string(domain.ReviewStatusPublished) {
		return false, 0, ErrReviewNotFound
	}
	if err != nil {
		return false, 0, err
	}

	if _, err := tx.ExecContext(ctx,
		`INSERT INTO review_reports (review_id, reporter_user_id, reporter_ip_hash, reason_code, detail_note, created_at)
		 VALUES (?, ?, ?, ?, ?, ?)`,
		reviewID, reporterUserID, reporterIPHash, string(reason), note, now,
	); err != nil {
		if isUniqueConstraintErr(err) {
			return false, 0, ErrAlreadyReported
		}
		return false, 0, err
	}

	if err := tx.QueryRowContext(ctx, `SELECT COUNT(*) FROM review_reports WHERE review_id = ?`, reviewID).Scan(&reportCount); err != nil {
		return false, 0, err
	}
	newStatus := status
	if reportCount >= foldThreshold {
		newStatus = string(domain.ReviewStatusFoldedByReports)
		folded = true
	}
	if _, err := tx.ExecContext(ctx,
		`UPDATE reviews SET report_count = ?, status = ?, moderation_reason = CASE WHEN ? THEN 'REPORT_THRESHOLD' ELSE moderation_reason END, updated_at = ? WHERE id = ?`,
		reportCount, newStatus, folded, now, reviewID,
	); err != nil {
		return false, 0, err
	}
	if folded {
		if _, err := recalcStallAggregatesTx(ctx, tx, stallID, now); err != nil {
			return false, 0, err
		}
	}
	if err := tx.Commit(); err != nil {
		return false, 0, err
	}
	return folded, reportCount, nil
}
