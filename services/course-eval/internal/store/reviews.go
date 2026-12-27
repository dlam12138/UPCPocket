package store

import (
	"context"
	"database/sql"
	"encoding/json"
	"errors"
	"math"
	"strings"

	"github.com/dlam12138/UPCPocket/services/course-eval/internal/domain"
)

var (
	ErrDuplicateReview    = errors.New("duplicate offering review")
	ErrReviewNotFound     = errors.New("review not found")
	ErrOfferingNotFound   = errors.New("offering not found")
	ErrTeacherNotFound    = errors.New("teacher not found")
	ErrForbidden          = errors.New("forbidden")
	ErrAlreadyReported    = errors.New("already reported")
	ErrRateLimited        = errors.New("review rate limited")
	ErrDailyLimitExceeded = errors.New("review daily limit exceeded")
)

type ReviewPublicView struct {
	ID                   string               `json:"id"`
	TeacherID            string               `json:"teacherId"`
	CourseID             string               `json:"courseId"`
	CourseName           string               `json:"courseName"`
	TermID               string               `json:"termId"`
	YearTerm             string               `json:"yearTerm"`
	Dimensions           domain.SixDimensions   `json:"dimensions"`
	AssessmentMode       *domain.AssessmentMode `json:"assessmentMode,omitempty"`
	Comment              *string                `json:"comment,omitempty"`
	AuthorNickname       string               `json:"authorNickname"`
	CreatedWeek          string               `json:"createdWeek"`
	LikeCount            int                  `json:"likeCount"`
	LikedByMe            bool                 `json:"likedByMe"`
	RatingVersion        int                  `json:"ratingVersion"`
	IsHistoricalMigrated bool                 `json:"isHistoricalMigrated"`
}

type ReviewOwnerView struct {
	ID             string               `json:"id"`
	TeacherID      string               `json:"teacherId"`
	TeacherName    string               `json:"teacherName"`
	CourseID       string               `json:"courseId"`
	CourseName     string               `json:"courseName"`
	TermID         string               `json:"termId"`
	YearTerm       string               `json:"yearTerm"`
	Dimensions     domain.SixDimensions   `json:"dimensions"`
	AssessmentMode *domain.AssessmentMode `json:"assessmentMode,omitempty"`
	Comment        *string                `json:"comment,omitempty"`
	Status         domain.ReviewStatus  `json:"status"`
	RejectReason   string               `json:"rejectReason,omitempty"`
	RiskFlags      []string             `json:"riskFlags,omitempty"`
	RiskReason     string               `json:"riskReason,omitempty"`
	LikeCount      int                  `json:"likeCount"`
	ReportCount    int                  `json:"reportCount"`
	RatingVersion  int                  `json:"ratingVersion"`
	CreatedAt      int64                `json:"createdAt"`
	UpdatedAt      int64                `json:"updatedAt"`
	ReviewedAt     *int64               `json:"reviewedAt,omitempty"`
	ReviewedBy     string               `json:"reviewedBy,omitempty"`
}

type CreateReviewParams struct {
	ID              string
	TeacherID       string
	CourseID        string
	TermID          string
	UserID          string
	UserCreatedAt   int64
	SubnetHash      string
	Dimensions      domain.SixDimensions
	AssessmentMode  *domain.AssessmentMode
	Comment         *string
	ExtraRiskFlags  []string
	Settings        SystemSettings
	Now             int64
}

type UpdateReviewParams struct {
	ReviewID       string
	UserID         string
	UserCreatedAt  int64
	SubnetHash     string
	Dimensions     domain.SixDimensions
	AssessmentMode *domain.AssessmentMode
	Comment        *string
	ExtraRiskFlags []string
	Settings       SystemSettings
	Now            int64
}

func nullableFloat(v float64) *float64 {
	r := math.Round(v*10.0) / 10.0
	return &r
}

func checkAndUpdateRateLimitTx(ctx context.Context, tx *sql.Tx, userID string, settings SystemSettings, now int64) (repeatRisk bool, retrySec int, err error) {
	today := domain.DayBucket(now)
	var winStart, lastSub int64
	var winCount, dayCount int
	var dayBucket string

	err = tx.QueryRowContext(ctx,
		`SELECT window_started_at, window_count, day_bucket, day_count, last_submitted_at
		 FROM review_rate_limits WHERE user_id = ?`,
		userID,
	).Scan(&winStart, &winCount, &dayBucket, &dayCount, &lastSub)
	if errors.Is(err, sql.ErrNoRows) {
		if _, ierr := tx.ExecContext(ctx,
			`INSERT INTO review_rate_limits (user_id, window_started_at, window_count, day_bucket, day_count, last_submitted_at)
			 VALUES (?, ?, 1, ?, 1, ?)`,
			userID, now, today, now,
		); ierr != nil {
			return false, 0, ierr
		}
		return false, 0, nil
	}
	if err != nil {
		return false, 0, err
	}

	cooldown := int64(settings.ReviewRateSeconds)
	if cooldown > 0 && now < winStart+cooldown && winCount >= 1 {
		wait := int((winStart + cooldown) - now)
		if wait < 1 {
			wait = 1
		}
		return false, wait, ErrRateLimited
	}
	if dayBucket != today {
		dayBucket = today
		dayCount = 0
	}
	if dayCount >= settings.ReviewDailyLimit {
		return false, 3600, ErrDailyLimitExceeded
	}
	dayCount++
	if dayCount >= 4 {
		repeatRisk = true
	}
	if _, err := tx.ExecContext(ctx,
		`UPDATE review_rate_limits
		 SET window_started_at = ?, window_count = 1, day_bucket = ?, day_count = ?, last_submitted_at = ?
		 WHERE user_id = ?`,
		now, dayBucket, dayCount, now, userID,
	); err != nil {
		return false, 0, err
	}
	return repeatRisk, 0, nil
}

func isExtremeUniformDimensions(d domain.SixDimensions) (bool, float64) {
	vals := d.Values()
	first := *vals[0]
	if first != 4.0 && first != 5.0 {
		return false, 0
	}
	for _, ptr := range vals[1:] {
		if *ptr != first {
			return false, 0
		}
	}
	return true, first
}

func detectRiskFlagsTx(ctx context.Context, tx *sql.Tx, teacherID, courseID, termID, subnetHash string, dims domain.SixDimensions, userCreatedAt int64, repeatRisk bool, extra []string, settings SystemSettings, now int64) (flagsJSON, reason string) {
	seen := make(map[string]bool)
	var flags []string
	var reasons []string
	add := func(f, r string) {
		if f == "" || seen[f] {
			return
		}
		seen[f] = true
		flags = append(flags, f)
		if r != "" {
			reasons = append(reasons, r)
		}
	}

	if settings.NewAccountReviewHours > 0 && userCreatedAt > 0 && now-userCreatedAt < int64(settings.NewAccountReviewHours)*3600 {
		add("new_account_review", "新注册账户首日提交，需人工复核")
	}

	since := now - int64(settings.OfferingBurstWindowMinutes)*60
	var burstUsers int
	_ = tx.QueryRowContext(ctx,
		`SELECT COUNT(DISTINCT user_id) FROM reviews
		 WHERE teacher_id = ? AND course_id = ? AND term_id = ? AND user_id IS NOT NULL AND created_at >= ?`,
		teacherID, courseID, termID, since,
	).Scan(&burstUsers)
	if burstUsers+1 >= settings.OfferingBurstUniqueUsers {
		add("offering_burst", "同一教师×课程×学期短时出现多名账户集中提交")
	}
	if subnetHash != "" {
		if extreme, score := isExtremeUniformDimensions(dims); extreme {
			var subnetExtremeUsers int
			_ = tx.QueryRowContext(ctx,
				`SELECT COUNT(DISTINCT user_id) FROM reviews
				 WHERE teacher_id = ? AND subnet_hash = ? AND user_id IS NOT NULL AND created_at >= ?
				   AND attendance_strictness = ? AND grading_leniency = ? AND effort_matters = ?
				   AND workload_difficulty = ? AND approachability = ? AND teaching_quality = ?`,
				teacherID, subnetHash, since,
				score, score, score, score, score, score,
			).Scan(&subnetExtremeUsers)
			if subnetExtremeUsers+1 >= 3 {
				add("subnet_extreme_cluster", "同网段短时多账户集中提交极端评分")
			}
		}
	}
	if repeatRisk {
		add("repeat_pending_pattern", "该账户 24 小时内存在重复提交模式")
	}
	for _, ef := range extra {
		if ef == "sensitive_review" {
			add("sensitive_review", "文字内容命中灰词，需人工重点复核")
		} else {
			add(ef, "")
		}
	}
	if flags == nil {
		flags = []string{}
	}
	b, _ := json.Marshal(flags)
	return string(b), strings.Join(reasons, "；")
}

func (s *Store) CreateReview(ctx context.Context, p CreateReviewParams) (ReviewOwnerView, int, error) {
	if err := domain.ValidateSixDimensions(p.Dimensions); err != nil {
		return ReviewOwnerView{}, 0, err
	}
	if p.AssessmentMode != nil && !p.AssessmentMode.Valid() {
		return ReviewOwnerView{}, 0, domain.ErrValidationFailed
	}
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return ReviewOwnerView{}, 0, err
	}
	defer func() { _ = tx.Rollback() }()

	var offOK int
	if err := tx.QueryRowContext(ctx,
		`SELECT 1 FROM course_offerings WHERE teacher_id = ? AND course_id = ? AND term_id = ?`,
		p.TeacherID, p.CourseID, p.TermID,
	).Scan(&offOK); errors.Is(err, sql.ErrNoRows) {
		return ReviewOwnerView{}, 0, ErrOfferingNotFound
	} else if err != nil {
		return ReviewOwnerView{}, 0, err
	}

	repeatRisk, retrySec, err := checkAndUpdateRateLimitTx(ctx, tx, p.UserID, p.Settings, p.Now)
	if err != nil {
		return ReviewOwnerView{}, retrySec, err
	}

	flagsJSON, riskReason := detectRiskFlagsTx(ctx, tx, p.TeacherID, p.CourseID, p.TermID, p.SubnetHash, p.Dimensions, p.UserCreatedAt, repeatRisk, p.ExtraRiskFlags, p.Settings, p.Now)
	var commentVal any
	hasComment := p.Comment != nil && strings.TrimSpace(*p.Comment) != ""
	if hasComment {
		commentVal = *p.Comment
	}
	var assessVal any
	if p.AssessmentMode != nil {
		assessVal = string(*p.AssessmentMode)
	}
	hasRisk := flagsJSON != "[]" && flagsJSON != ""
	autoApprove := p.Settings.AutoApproveScoreOnly && !hasComment && !hasRisk
	status := string(domain.ReviewStatusPendingReview)
	var reviewedAt any
	var reviewedBy any
	if autoApprove {
		status = string(domain.ReviewStatusApproved)
		reviewedAt = p.Now
		reviewedBy = "auto:score_only"
	}

	_, err = tx.ExecContext(ctx,
		`INSERT INTO reviews (
			id, teacher_id, course_id, term_id, user_id, subnet_hash,
			attendance_strictness, grading_leniency, effort_matters,
			workload_difficulty, approachability, teaching_quality,
			assessment_mode, comment, comment_visible, status, reject_reason,
			risk_flags_json, risk_reason, like_count, report_count,
			rating_version, is_historical_migrated, created_at, updated_at,
			reviewed_at, reviewed_by
		) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, '', ?, ?, 0, 0, 2, 0, ?, ?, ?, ?)`,
		p.ID, p.TeacherID, p.CourseID, p.TermID, p.UserID, p.SubnetHash,
		*p.Dimensions.AttendanceStrictness, *p.Dimensions.GradingLeniency, *p.Dimensions.EffortMatters,
		*p.Dimensions.WorkloadDifficulty, *p.Dimensions.Approachability, *p.Dimensions.TeachingQuality,
		assessVal, commentVal, status, flagsJSON, riskReason, p.Now, p.Now,
		reviewedAt, reviewedBy,
	)
	if isUniqueConstraintErr(err) {
		return ReviewOwnerView{}, 0, ErrDuplicateReview
	}
	if err != nil {
		return ReviewOwnerView{}, 0, err
	}
	if autoApprove {
		minInd, err := getMinIndependentTx(ctx, tx)
		if err != nil {
			return ReviewOwnerView{}, 0, err
		}
		if err := recalcTeacherRatingsTx(ctx, tx, p.TeacherID, minInd, p.Now); err != nil {
			return ReviewOwnerView{}, 0, err
		}
		if _, err := bumpCatalogVersionTx(ctx, tx, p.Now); err != nil {
			return ReviewOwnerView{}, 0, err
		}
	}
	if err := tx.Commit(); err != nil {
		return ReviewOwnerView{}, 0, err
	}
	view, err := s.getReviewOwnerView(ctx, p.ID)
	return view, 0, err
}

func (s *Store) UpdateReview(ctx context.Context, p UpdateReviewParams) (ReviewOwnerView, int, error) {
	if err := domain.ValidateSixDimensions(p.Dimensions); err != nil {
		return ReviewOwnerView{}, 0, err
	}
	if p.AssessmentMode != nil && !p.AssessmentMode.Valid() {
		return ReviewOwnerView{}, 0, domain.ErrValidationFailed
	}
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return ReviewOwnerView{}, 0, err
	}
	defer func() { _ = tx.Rollback() }()

	var ownerID, teacherID, courseID, termID, status string
	err = tx.QueryRowContext(ctx,
		`SELECT COALESCE(user_id, ''), teacher_id, course_id, term_id, status FROM reviews WHERE id = ?`,
		p.ReviewID,
	).Scan(&ownerID, &teacherID, &courseID, &termID, &status)
	if errors.Is(err, sql.ErrNoRows) {
		return ReviewOwnerView{}, 0, ErrReviewNotFound
	}
	if err != nil {
		return ReviewOwnerView{}, 0, err
	}
	if ownerID != p.UserID {
		return ReviewOwnerView{}, 0, ErrForbidden
	}
	if status != string(domain.ReviewStatusPendingReview) &&
		status != string(domain.ReviewStatusRejected) &&
		status != string(domain.ReviewStatusApproved) {
		return ReviewOwnerView{}, 0, domain.ErrValidationFailed
	}

	repeatRisk, retrySec, err := checkAndUpdateRateLimitTx(ctx, tx, p.UserID, p.Settings, p.Now)
	if err != nil {
		return ReviewOwnerView{}, retrySec, err
	}
	flagsJSON, riskReason := detectRiskFlagsTx(ctx, tx, teacherID, courseID, termID, p.SubnetHash, p.Dimensions, p.UserCreatedAt, repeatRisk, p.ExtraRiskFlags, p.Settings, p.Now)
	var commentVal any
	hasComment := p.Comment != nil && strings.TrimSpace(*p.Comment) != ""
	if hasComment {
		commentVal = *p.Comment
	}
	var assessVal any
	if p.AssessmentMode != nil {
		assessVal = string(*p.AssessmentMode)
	}
	hasRisk := flagsJSON != "[]" && flagsJSON != ""
	autoApprove := p.Settings.AutoApproveScoreOnly && !hasComment && !hasRisk
	nextStatus := string(domain.ReviewStatusPendingReview)
	var reviewedAt any
	var reviewedBy any
	if autoApprove {
		nextStatus = string(domain.ReviewStatusApproved)
		reviewedAt = p.Now
		reviewedBy = "auto:score_only"
	}

	if _, err := tx.ExecContext(ctx,
		`UPDATE reviews SET
			subnet_hash = ?,
			attendance_strictness = ?, grading_leniency = ?, effort_matters = ?,
			workload_difficulty = ?, approachability = ?, teaching_quality = ?,
			assessment_mode = ?, comment = ?, comment_visible = 0, status = ?, reject_reason = '',
			risk_flags_json = ?, risk_reason = ?, updated_at = ?, reviewed_at = ?, reviewed_by = ?
		 WHERE id = ?`,
		p.SubnetHash,
		*p.Dimensions.AttendanceStrictness, *p.Dimensions.GradingLeniency, *p.Dimensions.EffortMatters,
		*p.Dimensions.WorkloadDifficulty, *p.Dimensions.Approachability, *p.Dimensions.TeachingQuality,
		assessVal, commentVal, nextStatus, flagsJSON, riskReason, p.Now, reviewedAt, reviewedBy, p.ReviewID,
	); err != nil {
		return ReviewOwnerView{}, 0, err
	}
	if status == string(domain.ReviewStatusApproved) || autoApprove {
		minInd, err := getMinIndependentTx(ctx, tx)
		if err != nil {
			return ReviewOwnerView{}, 0, err
		}
		if err := recalcTeacherRatingsTx(ctx, tx, teacherID, minInd, p.Now); err != nil {
			return ReviewOwnerView{}, 0, err
		}
		if _, err := bumpCatalogVersionTx(ctx, tx, p.Now); err != nil {
			return ReviewOwnerView{}, 0, err
		}
	}
	if err := tx.Commit(); err != nil {
		return ReviewOwnerView{}, 0, err
	}
	view, err := s.getReviewOwnerView(ctx, p.ReviewID)
	return view, 0, err
}

func (s *Store) WithdrawReview(ctx context.Context, reviewID, userID string, now int64) error {
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer func() { _ = tx.Rollback() }()

	var ownerID, teacherID, status string
	err = tx.QueryRowContext(ctx,
		`SELECT COALESCE(user_id, ''), teacher_id, status FROM reviews WHERE id = ?`, reviewID,
	).Scan(&ownerID, &teacherID, &status)
	if errors.Is(err, sql.ErrNoRows) {
		return ErrReviewNotFound
	}
	if err != nil {
		return err
	}
	if ownerID != userID {
		return ErrForbidden
	}
	if status == string(domain.ReviewStatusWithdrawn) || status == string(domain.ReviewStatusRemoved) {
		return nil
	}
	if _, err := tx.ExecContext(ctx,
		`UPDATE reviews SET status = 'WITHDRAWN', comment_visible = 0, updated_at = ? WHERE id = ?`,
		now, reviewID,
	); err != nil {
		return err
	}
	minInd, err := getMinIndependentTx(ctx, tx)
	if err != nil {
		return err
	}
	if err := recalcTeacherRatingsTx(ctx, tx, teacherID, minInd, now); err != nil {
		return err
	}
	if _, err := bumpCatalogVersionTx(ctx, tx, now); err != nil {
		return err
	}
	return tx.Commit()
}

func (s *Store) ModerateReview(ctx context.Context, reviewID, action, reason, actor string, now int64) (ReviewOwnerView, error) {
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return ReviewOwnerView{}, err
	}
	defer func() { _ = tx.Rollback() }()

	var teacherID, curStatus string
	var hasComment bool
	var comment sql.NullString
	err = tx.QueryRowContext(ctx,
		`SELECT teacher_id, status, comment FROM reviews WHERE id = ?`, reviewID,
	).Scan(&teacherID, &curStatus, &comment)
	if errors.Is(err, sql.ErrNoRows) {
		return ReviewOwnerView{}, ErrReviewNotFound
	}
	if err != nil {
		return ReviewOwnerView{}, err
	}
	hasComment = comment.Valid && strings.TrimSpace(comment.String) != ""

	var nextStatus domain.ReviewStatus
	var commentVisible int
	rejectReason := ""
	switch strings.ToUpper(strings.TrimSpace(action)) {
	case "APPROVE", "RESTORE":
		nextStatus = domain.ReviewStatusApproved
		if hasComment {
			commentVisible = 1
		}
	case "REJECT":
		nextStatus = domain.ReviewStatusRejected
		rejectReason = strings.TrimSpace(reason)
		if rejectReason == "" {
			rejectReason = "未通过审核，请核对后重新提交"
		}
	case "REMOVE":
		nextStatus = domain.ReviewStatusRemoved
		rejectReason = strings.TrimSpace(reason)
	default:
		return ReviewOwnerView{}, domain.ErrValidationFailed
	}

	if _, err := tx.ExecContext(ctx,
		`UPDATE reviews SET status = ?, comment_visible = ?, reject_reason = ?, reviewed_at = ?, reviewed_by = ?, updated_at = ?
		 WHERE id = ?`,
		string(nextStatus), commentVisible, rejectReason, now, actor, now, reviewID,
	); err != nil {
		return ReviewOwnerView{}, err
	}
	minInd, err := getMinIndependentTx(ctx, tx)
	if err != nil {
		return ReviewOwnerView{}, err
	}
	if err := recalcTeacherRatingsTx(ctx, tx, teacherID, minInd, now); err != nil {
		return ReviewOwnerView{}, err
	}
	if _, err := bumpCatalogVersionTx(ctx, tx, now); err != nil {
		return ReviewOwnerView{}, err
	}
	if err := insertAuditTx(ctx, tx, actor, "MODERATE_REVIEW_"+strings.ToUpper(action), "review", reviewID, curStatus+"->"+string(nextStatus), now); err != nil {
		return ReviewOwnerView{}, err
	}
	if err := tx.Commit(); err != nil {
		return ReviewOwnerView{}, err
	}
	return s.getReviewOwnerView(ctx, reviewID)
}

func getMinIndependentTx(ctx context.Context, tx *sql.Tx) (int, error) {
	var raw string
	err := tx.QueryRowContext(ctx, `SELECT value FROM system_settings WHERE key = 'min_independent_reviews'`).Scan(&raw)
	if errors.Is(err, sql.ErrNoRows) {
		return 5, nil
	}
	if err != nil {
		return 0, err
	}
	var n int
	if err := json.Unmarshal([]byte(raw), &n); err != nil || n < 1 {
		return 5, nil
	}
	return n, nil
}

// recalcTeacherRatingsTx strictly enforces COUNT(DISTINCT user_id) >= minIndependent on both
// per-offering stats and teacher-level summaries. Below threshold, all score columns remain NULL.
func recalcTeacherRatingsTx(ctx context.Context, tx *sql.Tx, teacherID string, minIndependent int, now int64) error {
	if _, err := tx.ExecContext(ctx, `DELETE FROM offering_rating_stats WHERE teacher_id = ?`, teacherID); err != nil {
		return err
	}
	if _, err := tx.ExecContext(ctx,
		`INSERT INTO offering_rating_stats (
			teacher_id, course_id, term_id, review_count, independent_reviewer_count,
			rating_public, overall_score, avg_attendance, avg_grading, avg_effort,
			avg_workload, avg_approachability, avg_teaching, updated_at
		)
		SELECT
			teacher_id, course_id, term_id,
			COUNT(*),
			COUNT(DISTINCT user_id),
			CASE WHEN COUNT(DISTINCT user_id) >= ? THEN 1 ELSE 0 END,
			CASE WHEN COUNT(DISTINCT user_id) >= ? THEN ROUND(AVG((attendance_strictness + grading_leniency + effort_matters + workload_difficulty + approachability + teaching_quality) / 6.0), 1) END,
			CASE WHEN COUNT(DISTINCT user_id) >= ? THEN ROUND(AVG(attendance_strictness), 1) END,
			CASE WHEN COUNT(DISTINCT user_id) >= ? THEN ROUND(AVG(grading_leniency), 1) END,
			CASE WHEN COUNT(DISTINCT user_id) >= ? THEN ROUND(AVG(effort_matters), 1) END,
			CASE WHEN COUNT(DISTINCT user_id) >= ? THEN ROUND(AVG(workload_difficulty), 1) END,
			CASE WHEN COUNT(DISTINCT user_id) >= ? THEN ROUND(AVG(approachability), 1) END,
			CASE WHEN COUNT(DISTINCT user_id) >= ? THEN ROUND(AVG(teaching_quality), 1) END,
			?
		FROM reviews
		WHERE teacher_id = ? AND status = 'APPROVED' AND user_id IS NOT NULL
		GROUP BY teacher_id, course_id, term_id`,
		minIndependent, minIndependent, minIndependent, minIndependent,
		minIndependent, minIndependent, minIndependent, minIndependent,
		now, teacherID,
	); err != nil {
		return err
	}

	var revCount, indCount int
	var overall, att, grd, eff, wrk, app, tch sql.NullFloat64
	if err := tx.QueryRowContext(ctx,
		`SELECT
			COUNT(*),
			COUNT(DISTINCT user_id),
			CASE WHEN COUNT(DISTINCT user_id) >= ? THEN ROUND(AVG((attendance_strictness + grading_leniency + effort_matters + workload_difficulty + approachability + teaching_quality) / 6.0), 1) END,
			CASE WHEN COUNT(DISTINCT user_id) >= ? THEN ROUND(AVG(attendance_strictness), 1) END,
			CASE WHEN COUNT(DISTINCT user_id) >= ? THEN ROUND(AVG(grading_leniency), 1) END,
			CASE WHEN COUNT(DISTINCT user_id) >= ? THEN ROUND(AVG(effort_matters), 1) END,
			CASE WHEN COUNT(DISTINCT user_id) >= ? THEN ROUND(AVG(workload_difficulty), 1) END,
			CASE WHEN COUNT(DISTINCT user_id) >= ? THEN ROUND(AVG(approachability), 1) END,
			CASE WHEN COUNT(DISTINCT user_id) >= ? THEN ROUND(AVG(teaching_quality), 1) END
		FROM reviews
		WHERE teacher_id = ? AND status = 'APPROVED' AND user_id IS NOT NULL`,
		minIndependent, minIndependent, minIndependent, minIndependent,
		minIndependent, minIndependent, minIndependent,
		teacherID,
	).Scan(&revCount, &indCount, &overall, &att, &grd, &eff, &wrk, &app, &tch); err != nil {
		return err
	}
	pub := 0
	if indCount >= minIndependent {
		pub = 1
	}
	_, err := tx.ExecContext(ctx,
		`UPDATE teachers SET
			review_count = ?, independent_reviewer_count = ?, rating_public = ?,
			overall_score = ?, avg_attendance = ?, avg_grading = ?, avg_effort = ?,
			avg_workload = ?, avg_approachability = ?, avg_teaching = ?, updated_at = ?
		 WHERE id = ?`,
		revCount, indCount, pub,
		overall, att, grd, eff, wrk, app, tch, now, teacherID,
	)
	return err
}

func rebuildAllPublicRatingsTx(ctx context.Context, tx *sql.Tx, minIndependent int, now int64) error {
	rows, err := tx.QueryContext(ctx, `SELECT id FROM teachers`)
	if err != nil {
		return err
	}
	var ids []string
	for rows.Next() {
		var id string
		if err := rows.Scan(&id); err != nil {
			_ = rows.Close()
			return err
		}
		ids = append(ids, id)
	}
	_ = rows.Close()
	if err := rows.Err(); err != nil {
		return err
	}
	for _, id := range ids {
		if err := recalcTeacherRatingsTx(ctx, tx, id, minIndependent, now); err != nil {
			return err
		}
	}
	return nil
}

func (s *Store) SetReviewLike(ctx context.Context, reviewID, userID string, liked bool, now int64) (int, error) {
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return 0, err
	}
	defer func() { _ = tx.Rollback() }()

	var status string
	err = tx.QueryRowContext(ctx, `SELECT status FROM reviews WHERE id = ?`, reviewID).Scan(&status)
	if errors.Is(err, sql.ErrNoRows) || status != string(domain.ReviewStatusApproved) {
		return 0, ErrReviewNotFound
	}
	if err != nil {
		return 0, err
	}
	if liked {
		if _, err := tx.ExecContext(ctx,
			`INSERT OR IGNORE INTO review_likes (review_id, user_id, created_at) VALUES (?, ?, ?)`,
			reviewID, userID, now,
		); err != nil {
			return 0, err
		}
	} else {
		if _, err := tx.ExecContext(ctx,
			`DELETE FROM review_likes WHERE review_id = ? AND user_id = ?`,
			reviewID, userID,
		); err != nil {
			return 0, err
		}
	}
	var count int
	if err := tx.QueryRowContext(ctx, `SELECT COUNT(*) FROM review_likes WHERE review_id = ?`, reviewID).Scan(&count); err != nil {
		return 0, err
	}
	if _, err := tx.ExecContext(ctx, `UPDATE reviews SET like_count = ?, updated_at = ? WHERE id = ?`, count, now, reviewID); err != nil {
		return 0, err
	}
	return count, tx.Commit()
}

func (s *Store) ReportReview(ctx context.Context, reviewID, reporterUserID, reporterIPHash string, reason domain.ReportReason, note string, foldThreshold int, now int64) (folded bool, reportCount int, err error) {
	if foldThreshold < 1 {
		foldThreshold = 3
	}
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return false, 0, err
	}
	defer func() { _ = tx.Rollback() }()

	var teacherID, status string
	err = tx.QueryRowContext(ctx, `SELECT teacher_id, status FROM reviews WHERE id = ?`, reviewID).Scan(&teacherID, &status)
	if errors.Is(err, sql.ErrNoRows) || status != string(domain.ReviewStatusApproved) {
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
		`UPDATE reviews SET report_count = ?, status = ?, updated_at = ? WHERE id = ?`,
		reportCount, newStatus, now, reviewID,
	); err != nil {
		return false, 0, err
	}
	if folded {
		minInd, err := getMinIndependentTx(ctx, tx)
		if err != nil {
			return false, 0, err
		}
		if err := recalcTeacherRatingsTx(ctx, tx, teacherID, minInd, now); err != nil {
			return false, 0, err
		}
		if _, err := bumpCatalogVersionTx(ctx, tx, now); err != nil {
			return false, 0, err
		}
	}
	if err := tx.Commit(); err != nil {
		return false, 0, err
	}
	return folded, reportCount, nil
}

func (s *Store) ListPublicTeacherReviews(ctx context.Context, teacherID, courseID, courseName, termID, viewerUserID string, includeComments bool, page, pageSize int) ([]ReviewPublicView, int, error) {
	if page < 0 {
		page = 0
	}
	if pageSize <= 0 || pageSize > 30 {
		pageSize = 20
	}
	where := `r.teacher_id = ? AND r.status = 'APPROVED'`
	args := []any{teacherID}
	if courseID != "" {
		where += ` AND r.course_id = ?`
		args = append(args, courseID)
	} else if strings.TrimSpace(courseName) != "" {
		where += ` AND LOWER(REPLACE(REPLACE(TRIM(c.name), '（', '('), '）', ')')) = LOWER(REPLACE(REPLACE(TRIM(?), '（', '('), '）', ')'))`
		args = append(args, strings.TrimSpace(courseName))
	}
	if termID != "" {
		where += ` AND r.term_id = ?`
		args = append(args, termID)
	}

	var total int
	if err := s.readDB.QueryRowContext(ctx,
		`SELECT COUNT(*) FROM reviews r LEFT JOIN courses c ON c.id = r.course_id WHERE `+where,
		args...,
	).Scan(&total); err != nil {
		return nil, 0, err
	}
	qArgs := append(append([]any{}, args...), pageSize, page*pageSize)
	rows, err := s.readDB.QueryContext(ctx,
		`SELECT r.id, r.teacher_id, r.course_id, COALESCE(c.name, ''), r.term_id, COALESCE(t.year_term, ''),
		        r.attendance_strictness, r.grading_leniency, r.effort_matters,
		        r.workload_difficulty, r.approachability, r.teaching_quality,
		        r.assessment_mode, r.comment, r.comment_visible, r.created_at, r.like_count, r.rating_version, r.is_historical_migrated
		 FROM reviews r
		 LEFT JOIN courses c ON c.id = r.course_id
		 LEFT JOIN terms t ON t.id = r.term_id
		 WHERE `+where+`
		 ORDER BY r.created_at DESC, r.id DESC
		 LIMIT ? OFFSET ?`,
		qArgs...,
	)
	if err != nil {
		return nil, 0, err
	}
	defer rows.Close()

	items := make([]ReviewPublicView, 0)
	var ids []string
	for rows.Next() {
		var r ReviewPublicView
		var att, grd, eff, wrk, app, tch float64
		var assessMode, comment sql.NullString
		var commentVis, hist int
		var createdAt int64
		if err := rows.Scan(
			&r.ID, &r.TeacherID, &r.CourseID, &r.CourseName, &r.TermID, &r.YearTerm,
			&att, &grd, &eff, &wrk, &app, &tch,
			&assessMode, &comment, &commentVis, &createdAt, &r.LikeCount, &r.RatingVersion, &hist,
		); err != nil {
			return nil, 0, err
		}
		r.Dimensions = domain.SixDimensions{
			AttendanceStrictness: nullableFloat(att),
			GradingLeniency:      nullableFloat(grd),
			EffortMatters:        nullableFloat(eff),
			WorkloadDifficulty:   nullableFloat(wrk),
			Approachability:      nullableFloat(app),
			TeachingQuality:      nullableFloat(tch),
		}
		if assessMode.Valid && domain.AssessmentMode(assessMode.String).Valid() {
			m := domain.AssessmentMode(assessMode.String)
			r.AssessmentMode = &m
		}
		if includeComments && commentVis == 1 && comment.Valid && strings.TrimSpace(comment.String) != "" {
			txt := comment.String
			r.Comment = &txt
		}
		r.AuthorNickname = domain.AnonymousAuthorNickname
		r.CreatedWeek = domain.WeekBucket(createdAt)
		r.IsHistoricalMigrated = hist == 1
		items = append(items, r)
		ids = append(ids, r.ID)
	}
	if err := rows.Err(); err != nil {
		return nil, 0, err
	}
	if viewerUserID != "" && len(ids) > 0 {
		ph := strings.TrimRight(strings.Repeat("?,", len(ids)), ",")
		lArgs := make([]any, 0, len(ids)+1)
		lArgs = append(lArgs, viewerUserID)
		for _, id := range ids {
			lArgs = append(lArgs, id)
		}
		lRows, err := s.readDB.QueryContext(ctx, `SELECT review_id FROM review_likes WHERE user_id = ? AND review_id IN (`+ph+`)`, lArgs...)
		if err == nil {
			likedSet := make(map[string]bool)
			for lRows.Next() {
				var rid string
				if lRows.Scan(&rid) == nil {
					likedSet[rid] = true
				}
			}
			_ = lRows.Close()
			for i := range items {
				items[i].LikedByMe = likedSet[items[i].ID]
			}
		}
	}
	return items, total, nil
}

func (s *Store) getReviewOwnerView(ctx context.Context, reviewID string) (ReviewOwnerView, error) {
	items, _, err := s.queryOwnerReviews(ctx, `r.id = ?`, []any{reviewID}, 1, 0)
	if err != nil {
		return ReviewOwnerView{}, err
	}
	if len(items) == 0 {
		return ReviewOwnerView{}, ErrReviewNotFound
	}
	return items[0], nil
}

func (s *Store) ListMyReviews(ctx context.Context, userID string, page, pageSize int) ([]ReviewOwnerView, int, error) {
	if page < 0 {
		page = 0
	}
	if pageSize <= 0 || pageSize > 50 {
		pageSize = 20
	}
	return s.queryOwnerReviews(ctx, `r.user_id = ?`, []any{userID}, pageSize, page*pageSize)
}

func (s *Store) ListAdminReviews(ctx context.Context, statusFilter string, page, pageSize int) ([]ReviewOwnerView, int, error) {
	if page < 0 {
		page = 0
	}
	if pageSize <= 0 || pageSize > 100 {
		pageSize = 30
	}
	if statusFilter == "" || statusFilter == "ALL" {
		return s.queryOwnerReviews(ctx, `1=1`, nil, pageSize, page*pageSize)
	}
	return s.queryOwnerReviews(ctx, `r.status = ?`, []any{statusFilter}, pageSize, page*pageSize)
}

func (s *Store) queryOwnerReviews(ctx context.Context, where string, args []any, limit, offset int) ([]ReviewOwnerView, int, error) {
	var total int
	if err := s.readDB.QueryRowContext(ctx, `SELECT COUNT(*) FROM reviews r WHERE `+where, args...).Scan(&total); err != nil {
		return nil, 0, err
	}
	qArgs := append(append([]any{}, args...), limit, offset)
	rows, err := s.readDB.QueryContext(ctx,
		`SELECT r.id, r.teacher_id, COALESCE(tc.name, ''), r.course_id, COALESCE(c.name, ''), r.term_id, COALESCE(t.year_term, ''),
		        r.attendance_strictness, r.grading_leniency, r.effort_matters,
		        r.workload_difficulty, r.approachability, r.teaching_quality,
		        r.assessment_mode, r.comment, r.status, r.reject_reason, r.risk_flags_json, r.risk_reason,
		        r.like_count, r.report_count, r.rating_version, r.created_at, r.updated_at, r.reviewed_at, COALESCE(r.reviewed_by, '')
		 FROM reviews r
		 LEFT JOIN teachers tc ON tc.id = r.teacher_id
		 LEFT JOIN courses c ON c.id = r.course_id
		 LEFT JOIN terms t ON t.id = r.term_id
		 WHERE `+where+`
		 ORDER BY r.created_at DESC, r.id DESC
		 LIMIT ? OFFSET ?`,
		qArgs...,
	)
	if err != nil {
		return nil, 0, err
	}
	defer rows.Close()
	out := make([]ReviewOwnerView, 0)
	for rows.Next() {
		var v ReviewOwnerView
		var att, grd, eff, wrk, app, tch float64
		var assessMode, comment sql.NullString
		var status, flagsRaw string
		var revAt sql.NullInt64
		if err := rows.Scan(
			&v.ID, &v.TeacherID, &v.TeacherName, &v.CourseID, &v.CourseName, &v.TermID, &v.YearTerm,
			&att, &grd, &eff, &wrk, &app, &tch,
			&assessMode, &comment, &status, &v.RejectReason, &flagsRaw, &v.RiskReason,
			&v.LikeCount, &v.ReportCount, &v.RatingVersion, &v.CreatedAt, &v.UpdatedAt, &revAt, &v.ReviewedBy,
		); err != nil {
			return nil, 0, err
		}
		v.Dimensions = domain.SixDimensions{
			AttendanceStrictness: nullableFloat(att),
			GradingLeniency:      nullableFloat(grd),
			EffortMatters:        nullableFloat(eff),
			WorkloadDifficulty:   nullableFloat(wrk),
			Approachability:      nullableFloat(app),
			TeachingQuality:      nullableFloat(tch),
		}
		if assessMode.Valid && domain.AssessmentMode(assessMode.String).Valid() {
			m := domain.AssessmentMode(assessMode.String)
			v.AssessmentMode = &m
		}
		if comment.Valid && comment.String != "" {
			txt := comment.String
			v.Comment = &txt
		}
		v.Status = domain.ReviewStatus(status)
		_ = json.Unmarshal([]byte(flagsRaw), &v.RiskFlags)
		if revAt.Valid {
			ts := revAt.Int64
			v.ReviewedAt = &ts
		}
		out = append(out, v)
	}
	return out, total, rows.Err()
}
