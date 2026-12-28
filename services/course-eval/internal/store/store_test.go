package store

import (
	"context"
	"errors"
	"math"
	"path/filepath"
	"testing"

	"github.com/dlam12138/UPCPocket/services/course-eval/internal/domain"
)

func strPtr(s string) *string { return &s }
func fPtr(v float64) *float64 { return &v }

func openTestStore(t *testing.T) *Store {
	t.Helper()
	st, err := Open(filepath.Join(t.TempDir(), "eval.db"))
	if err != nil {
		t.Fatalf("open store: %v", err)
	}
	t.Cleanup(func() { _ = st.Close() })
	return st
}

func seedBasic(t *testing.T, st *Store, now int64) {
	t.Helper()
	_, err := st.ImportSeedBundle(context.Background(), SeedBundle{
		Colleges: []SeedCollege{{ID: "col1", Code: "upc-01", Name: "地球科学与技术学院"}},
		Terms:    []SeedTerm{{ID: "t1", Code: "2026-2027-1", YearTerm: "2026-2027-1", IsCurrent: true}},
		Teachers: []SeedTeacher{
			{ID: "upc:t1", SourceID: strPtr("cce-1"), Name: "张老师", Title: strPtr("讲师"), CollegeID: "col1"},
			{ID: "upc:tt-2", SourceID: strPtr("tt-2"), Name: "李老师", Title: nil, CollegeID: "col1"},
		},
		Courses: []SeedCourse{
			{ID: "c1", Code: strPtr("GEO101"), Name: "地质学导论", CollegeID: strPtr("col1")},
			{ID: "c2", Code: nil, Name: "无代码实验课", CollegeID: strPtr("col1")},
		},
		Offerings: []SeedOffering{
			{ID: "o1", TeacherID: "upc:t1", CourseID: "c1", TermID: "t1"},
			{ID: "o2", TeacherID: "upc:tt-2", CourseID: "c2", TermID: "t1"},
		},
	}, "test-seed", now)
	if err != nil {
		t.Fatalf("seed failed: %v", err)
	}
}

func dims(v float64) domain.SixDimensions {
	return domain.SixDimensions{
		AttendanceStrictness: fPtr(v),
		GradingLeniency:      fPtr(v),
		EffortMatters:        fPtr(v),
		WorkloadDifficulty:   fPtr(v),
		Approachability:      fPtr(v),
		TeachingQuality:      fPtr(v),
	}
}

func TestFiveReviewerThresholdBurstAndAuditImmutability(t *testing.T) {
	ctx := context.Background()
	st := openTestStore(t)
	now := int64(1_700_000_000)
	seedBasic(t, st, now)
	settings, _ := st.GetSettings(ctx)
	settings.AutoApproveScoreOnly = false

	// Submit 5 reviews from distinct users: 5th triggers offering_burst flag.
	for i := 0; i < 5; i++ {
		uid := "u" + string(rune('1'+i))
		rid := "r" + string(rune('1'+i))
		score := 4.0 + float64(i)*0.2 // 4.0, 4.2, 4.4, 4.6, 4.8 -> avg 4.4
		rv, _, err := st.CreateReview(ctx, CreateReviewParams{
			ID: rid, TeacherID: "upc:t1", CourseID: "c1", TermID: "t1", UserID: uid,
			Dimensions: dims(score), Settings: settings, Now: now + int64(i*100),
		})
		if err != nil {
			t.Fatalf("create %s: %v", rid, err)
		}
		if i == 4 {
			foundBurst := false
			for _, fl := range rv.RiskFlags {
				if fl == "offering_burst" {
					foundBurst = true
				}
			}
			if !foundBurst {
				t.Fatalf("expected offering_burst on 5th reviewer, got %v", rv.RiskFlags)
			}
		}
	}

	// Duplicate active review from u1 rejected.
	if _, _, err := st.CreateReview(ctx, CreateReviewParams{
		ID: "r-dup", TeacherID: "upc:t1", CourseID: "c1", TermID: "t1", UserID: "u1",
		Dimensions: dims(4.5), Settings: settings, Now: now + 9999,
	}); !errors.Is(err, ErrDuplicateReview) {
		t.Fatalf("expected ErrDuplicateReview, got %v", err)
	}

	// Approve first 4 reviews -> still below 5-reviewer threshold (ratingPublic=false, NULL averages).
	for i := 0; i < 4; i++ {
		rid := "r" + string(rune('1'+i))
		if _, err := st.ModerateReview(ctx, rid, "APPROVE", "", "hub:alice", now+1000+int64(i)); err != nil {
			t.Fatalf("approve %s: %v", rid, err)
		}
	}
	teachers, _ := st.LoadCatalogTeachers(ctx)
	for _, tc := range teachers {
		if tc.ID == "upc:t1" {
			if tc.RatingPublic || tc.OverallScore != nil || tc.IndependentReviewerCount != 4 {
				t.Fatalf("expected hidden rating at 4 reviewers, got %+v", tc)
			}
		}
	}

	// Approve 5th -> rating becomes public with avg 4.4.
	if _, err := st.ModerateReview(ctx, "r5", "APPROVE", "", "hub:alice", now+1005); err != nil {
		t.Fatalf("approve r5: %v", err)
	}
	teachers, _ = st.LoadCatalogTeachers(ctx)
	for _, tc := range teachers {
		if tc.ID == "upc:t1" {
			if !tc.RatingPublic || tc.OverallScore == nil || math.Abs(*tc.OverallScore-4.4) > 1e-6 {
				t.Fatalf("expected public avg 4.4 at 5 reviewers, got %+v", tc)
			}
		}
	}

	// Append-only trigger blocks UPDATE and DELETE on admin_audit_logs.
	if _, err := st.writeDB.ExecContext(ctx, `UPDATE admin_audit_logs SET result = 'tampered'`); err == nil {
		t.Fatal("expected trigger to reject UPDATE on admin_audit_logs")
	}
	if _, err := st.writeDB.ExecContext(ctx, `DELETE FROM admin_audit_logs`); err == nil {
		t.Fatal("expected trigger to reject DELETE on admin_audit_logs")
	}
}

func TestCorrectionPinsSurviveReimportAndPurgePreservesLedger(t *testing.T) {
	ctx := context.Background()
	st := openTestStore(t)
	now := int64(1_700_000_000)
	seedBasic(t, st, now)

	req, err := st.CreateGovernanceRequest(ctx, CreateGovernanceParams{
		ID: "g1", RequestType: domain.GovernanceTeacherProfileCorrection,
		RequesterUserID: "u-staff", RequesterKind: "STAFF",
		TargetTeacherID: strPtr("upc:t1"),
		Statement:       "教师职称应更正为教授",
		EvidenceSummary: "学院官网师资页面更新",
		Now:             now + 10,
	})
	if err != nil {
		t.Fatalf("create governance: %v", err)
	}
	err = st.ApplyGovernanceCorrection(ctx, ApplyCorrectionParams{
		RequestID: req.ID, TargetType: "teacher", TargetID: "upc:t1",
		Action: "update", FieldName: "title", NewValue: "教授",
		SourceBasis: "中国石油大学官方学院公开师资主页核实",
		Actor:       "hub:alice", Now: now + 20,
	})
	if err != nil {
		t.Fatalf("apply correction: %v", err)
	}

	// Remove offering o2 via governance correction pin.
	req2, _ := st.CreateGovernanceRequest(ctx, CreateGovernanceParams{
		ID: "g2", RequestType: domain.GovernanceCourseOfferingCorrection,
		RequesterUserID: "u-staff", RequesterKind: "STAFF",
		TargetOfferingID: strPtr("o2"),
		Statement:        "该开课记录本学期已取消",
		Now:              now + 25,
	})
	if err := st.ApplyGovernanceCorrection(ctx, ApplyCorrectionParams{
		RequestID: req2.ID, TargetType: "offering", TargetID: "o2",
		Action: "remove", SourceBasis: "教务处公开课表已移除该门课程关系",
		Actor: "hub:alice", Now: now + 30,
	}); err != nil {
		t.Fatalf("remove offering: %v", err)
	}

	// Re-import old seed (with "讲师" and offering o2): pins must protect both!
	sum, err := st.ImportSeedBundle(ctx, SeedBundle{
		Colleges:  []SeedCollege{{ID: "col1", Code: "upc-01", Name: "地球科学与技术学院"}},
		Terms:     []SeedTerm{{ID: "t1", Code: "2026-2027-1", YearTerm: "2026-2027-1", IsCurrent: true}},
		Teachers:  []SeedTeacher{{ID: "upc:t1", SourceID: strPtr("cce-1"), Name: "张老师", Title: strPtr("讲师"), CollegeID: "col1"}},
		Courses:   []SeedCourse{{ID: "c2", Code: nil, Name: "无代码实验课", CollegeID: strPtr("col1")}},
		Offerings: []SeedOffering{{ID: "o2", TeacherID: "upc:tt-2", CourseID: "c2", TermID: "t1"}},
	}, "reimport", now+40)
	if err != nil {
		t.Fatalf("reimport: %v", err)
	}
	if sum.PinnedSkipped == 0 || sum.RemovedSkipped != 1 {
		t.Fatalf("expected pinnedSkipped>0 and removedSkipped=1, got %+v", sum)
	}
	teachers, _ := st.LoadCatalogTeachers(ctx)
	for _, tc := range teachers {
		if tc.ID == "upc:t1" && (tc.Title == nil || *tc.Title != "教授") {
			t.Fatalf("reimport overwrote pinned title: %+v", tc.Title)
		}
	}
	offs, _ := st.LoadCatalogOfferings(ctx)
	for _, o := range offs {
		if o.ID == "o2" {
			t.Fatal("reimport resurrected removed offering o2")
		}
	}

	// Purging requester preserves data_corrections with request_id nulled.
	if err := st.PurgeUser(ctx, "u-staff", "internal:dining-auth", now+50); err != nil {
		t.Fatalf("purge: %v", err)
	}
	if err := st.PurgeUser(ctx, "u-staff", "internal:dining-auth", now+51); err != nil {
		t.Fatalf("retry purge: %v", err)
	}
	if _, err := st.writeDB.ExecContext(ctx, `INSERT INTO review_rate_limits
		(user_id, window_started_at, day_bucket, last_submitted_at) VALUES (?, ?, ?, ?)`, "u-staff", now, "day", now); err == nil {
		t.Fatal("late request recreated a purged user's rate limit")
	}
	corrs, err := st.ListDataCorrections(ctx, 10)
	if err != nil || len(corrs) != 2 || corrs[0].RequestID != nil {
		t.Fatalf("expected 2 surviving corrections with null requestId, got %+v err=%v", corrs, err)
	}
}

func TestV11AutoApproveAssessmentCountsAndEditApproved(t *testing.T) {
	ctx := context.Background()
	st := openTestStore(t)
	now := int64(1_700_000_000)
	seedBasic(t, st, now)
	settings, err := st.GetSettings(ctx)
	if err != nil {
		t.Fatalf("get settings: %v", err)
	}
	if !settings.AutoApproveScoreOnly {
		t.Fatal("expected migration v2 default auto_approve_score_only=true")
	}

	modeClosed := domain.AssessmentModeFinalClosed
	modeProcess := domain.AssessmentModeProcessOnly

	// Score-only without risk auto-approves immediately and exposes assessment counts at 1 review while keeping ratingPublic=false.
	rv1, _, err := st.CreateReview(ctx, CreateReviewParams{
		ID: "rv-auto-1", TeacherID: "upc:t1", CourseID: "c1", TermID: "t1", UserID: "u1",
		UserCreatedAt: now - 48*3600,
		Dimensions: dims(4.2), AssessmentMode: &modeClosed, Settings: settings, Now: now + 10,
	})
	if err != nil {
		t.Fatalf("create rv-auto-1: %v", err)
	}
	if rv1.Status != domain.ReviewStatusApproved || rv1.AssessmentMode == nil || *rv1.AssessmentMode != modeClosed {
		t.Fatalf("expected auto-approved FINAL_CLOSED, got %+v", rv1)
	}
	counts, err := st.LoadOfferingAssessmentCounts(ctx)
	if err != nil {
		t.Fatalf("load counts: %v", err)
	}
	cMap := counts[OfferingAssessmentCountKey{TeacherID: "upc:t1", CourseID: "c1", TermID: "t1"}]
	if cMap["FINAL_CLOSED"] != 1 {
		t.Fatalf("expected FINAL_CLOSED=1 even below 5 reviewers, got %+v", cMap)
	}
	teachers, _ := st.LoadCatalogTeachers(ctx)
	for _, tc := range teachers {
		if tc.ID == "upc:t1" && (tc.RatingPublic || tc.ReviewCount != 1) {
			t.Fatalf("expected reviewCount=1 and ratingPublic=false, got %+v", tc)
		}
	}

	// Editing an APPROVED score-only review updates assessment counts immediately.
	rv1Ed, _, err := st.UpdateReview(ctx, UpdateReviewParams{
		ReviewID: "rv-auto-1", UserID: "u1", UserCreatedAt: now - 48*3600,
		Dimensions: dims(4.8), AssessmentMode: &modeProcess,
		Settings: settings, Now: now + 100,
	})
	if err != nil {
		t.Fatalf("update approved review: %v", err)
	}
	if rv1Ed.Status != domain.ReviewStatusApproved {
		t.Fatalf("expected edited score-only review to remain APPROVED, got %s", rv1Ed.Status)
	}
	counts, _ = st.LoadOfferingAssessmentCounts(ctx)
	cMap = counts[OfferingAssessmentCountKey{TeacherID: "upc:t1", CourseID: "c1", TermID: "t1"}]
	if cMap["PROCESS_ONLY"] != 1 || cMap["FINAL_CLOSED"] != 0 {
		t.Fatalf("expected updated PROCESS_ONLY=1, got %+v", cMap)
	}

	// Review with text comment stays PENDING_REVIEW even when autoApproveScoreOnly=true.
	comment := "讲课很细致"
	rvTxt, _, err := st.CreateReview(ctx, CreateReviewParams{
		ID: "rv-txt-1", TeacherID: "upc:t1", CourseID: "c1", TermID: "t1", UserID: "u2",
		Dimensions: dims(4.5), Comment: &comment, Settings: settings, Now: now + 30,
	})
	if err != nil {
		t.Fatalf("create comment review: %v", err)
	}
	if rvTxt.Status != domain.ReviewStatusPendingReview {
		t.Fatalf("expected comment review PENDING_REVIEW, got %s", rvTxt.Status)
	}

	// Burst risk flag sends score-only review to PENDING_REVIEW.
	settingsBurst := settings
	settingsBurst.OfferingBurstUniqueUsers = 2
	rvBurst, _, err := st.CreateReview(ctx, CreateReviewParams{
		ID: "rv-burst-1", TeacherID: "upc:t1", CourseID: "c1", TermID: "t1", UserID: "u3",
		Dimensions: dims(4.6), Settings: settingsBurst, Now: now + 40,
	})
	if err != nil {
		t.Fatalf("create burst review: %v", err)
	}
	if rvBurst.Status != domain.ReviewStatusPendingReview {
		t.Fatalf("expected burst-flagged score-only review PENDING_REVIEW, got %s", rvBurst.Status)
	}

	// Disabling autoApproveScoreOnly sends clean score-only reviews back to PENDING_REVIEW.
	settingsOff := settings
	settingsOff.AutoApproveScoreOnly = false
	rvOff, _, err := st.CreateReview(ctx, CreateReviewParams{
		ID: "rv-off-1", TeacherID: "upc:tt-2", CourseID: "c2", TermID: "t1", UserID: "u4",
		UserCreatedAt: now - 48*3600,
		Dimensions: dims(4.4), Settings: settingsOff, Now: now + 50,
	})
	if err != nil {
		t.Fatalf("create auto-approve-off review: %v", err)
	}
	if rvOff.Status != domain.ReviewStatusPendingReview {
		t.Fatalf("expected PENDING_REVIEW when toggle off, got %s", rvOff.Status)
	}
}

func TestAntiBrigadingNewAccountAndSubnetExtremeCluster(t *testing.T) {
	ctx := context.Background()
	st := openTestStore(t)
	now := int64(1_700_000_000)
	seedBasic(t, st, now)
	// Add a second course for teacher upc:t1 to test cross-course extreme score brigading.
	if _, err := st.ImportSeedBundle(ctx, SeedBundle{
		Colleges:  []SeedCollege{{ID: "col1", Code: "upc-01", Name: "地球科学与技术学院"}},
		Terms:     []SeedTerm{{ID: "t1", Code: "2026-2027-1", YearTerm: "2026-2027-1", IsCurrent: true}},
		Teachers:  []SeedTeacher{{ID: "upc:t1", SourceID: strPtr("cce-1"), Name: "张老师", Title: strPtr("讲师"), CollegeID: "col1"}},
		Courses:   []SeedCourse{{ID: "c-extra", Code: strPtr("GEO102"), Name: "构造地质学", CollegeID: strPtr("col1")}},
		Offerings: []SeedOffering{{ID: "o-extra", TeacherID: "upc:t1", CourseID: "c-extra", TermID: "t1"}},
	}, "extra-course", now); err != nil {
		t.Fatalf("seed extra course: %v", err)
	}
	settings, err := st.GetSettings(ctx)
	if err != nil {
		t.Fatalf("get settings: %v", err)
	}
	if !settings.PowRequired || settings.PowDifficulty != 16 || settings.NewAccountReviewHours != 24 {
		t.Fatalf("unexpected v3 default settings: %+v", settings)
	}

	// Fresh account (<24h) is forced to PENDING_REVIEW with new_account_review flag.
	rvNew, _, err := st.CreateReview(ctx, CreateReviewParams{
		ID: "rv-new-acct", TeacherID: "upc:t1", CourseID: "c1", TermID: "t1", UserID: "u-fresh",
		UserCreatedAt: now - 3600, SubnetHash: "sub-a",
		Dimensions: dims(4.5), Settings: settings, Now: now + 10,
	})
	if err != nil {
		t.Fatalf("create fresh account review: %v", err)
	}
	if rvNew.Status != domain.ReviewStatusPendingReview {
		t.Fatalf("expected fresh account review PENDING_REVIEW, got %s", rvNew.Status)
	}
	if !containsFlag(rvNew.RiskFlags, "new_account_review") {
		t.Fatalf("expected new_account_review flag, got %v", rvNew.RiskFlags)
	}

	// 3 distinct mature accounts from same subnet submitting all-4.0 across courses trigger subnet_extreme_cluster.
	courses := []string{"c1", "c-extra", "c1"}
	for i := 0; i < 3; i++ {
		uid := "u-sub-" + string(rune('1'+i))
		rid := "rv-sub-" + string(rune('1'+i))
		rv, _, err := st.CreateReview(ctx, CreateReviewParams{
			ID: rid, TeacherID: "upc:t1", CourseID: courses[i], TermID: "t1", UserID: uid,
			UserCreatedAt: now - 72*3600, SubnetHash: "sub-brigade",
			Dimensions: dims(4.0), Settings: settings, Now: now + 100 + int64(i*60),
		})
		if err != nil {
			t.Fatalf("create %s: %v", rid, err)
		}
		if i < 2 && rv.Status != domain.ReviewStatusApproved {
			t.Fatalf("expected first 2 mature reviews APPROVED, got %s (%v)", rv.Status, rv.RiskFlags)
		}
		if i == 2 {
			if rv.Status != domain.ReviewStatusPendingReview || !containsFlag(rv.RiskFlags, "subnet_extreme_cluster") {
				t.Fatalf("expected 3rd extreme same-subnet review flagged PENDING_REVIEW, got %s (%v)", rv.Status, rv.RiskFlags)
			}
		}
	}
	if err := st.PurgeUser(ctx, "u-fresh", "internal:dining-auth", now+1000); err != nil {
		t.Fatal(err)
	}
	var subnet string
	if err := st.readDB.QueryRowContext(ctx, "SELECT subnet_hash FROM reviews WHERE id = 'rv-new-acct'").Scan(&subnet); err != nil || subnet != "" {
		t.Fatalf("purged review retained subnet or could not be read: %v", err)
	}
}

func containsFlag(flags []string, want string) bool {
	for _, f := range flags {
		if f == want {
			return true
		}
	}
	return false
}

func TestImportSeedSwitchesCurrentTermAndRemapsCourseByCode(t *testing.T) {
	ctx := context.Background()
	st := openTestStore(t)
	now := int64(1_700_000_000)
	seedBasic(t, st, now)

	// Import a second term marked current=true and a course with the same code GEO101 under a NEW id c1-new.
	_, err := st.ImportSeedBundle(ctx, SeedBundle{
		Colleges: []SeedCollege{{ID: "col1", Code: "upc-01", Name: "地球科学与技术学院"}},
		Terms:    []SeedTerm{{ID: "t2", Code: "2026-2027-2", YearTerm: "2026-2027-2", IsCurrent: true}},
		Teachers: []SeedTeacher{{ID: "upc:t1", SourceID: strPtr("cce-1"), Name: "张老师", Title: strPtr("讲师"), CollegeID: "col1"}},
		Courses: []SeedCourse{
			{ID: "c1-new", Code: strPtr("GEO101"), Name: "地质学导论", CollegeID: strPtr("col1")},
			{ID: "c3", Code: strPtr("GEO101-B"), Name: "地质学导论", CollegeID: strPtr("col1")},
		},
		Offerings: []SeedOffering{
			{ID: "o1-t2", TeacherID: "upc:t1", CourseID: "c1-new", TermID: "t2"},
			{ID: "o3-t2", TeacherID: "upc:t1", CourseID: "c3", TermID: "t2"},
		},
	}, "2026-2027-2", now+100)
	if err != nil {
		t.Fatalf("import term2 failed: %v", err)
	}

	terms, err := st.LoadCatalogTerms(ctx)
	if err != nil {
		t.Fatalf("load terms: %v", err)
	}
	curCount := 0
	var curID string
	for _, tm := range terms {
		if tm.IsCurrent {
			curCount++
			curID = tm.ID
		}
	}
	if curCount != 1 || curID != "t2" {
		t.Fatalf("expected exactly one current term t2, got count=%d id=%s terms=%+v", curCount, curID, terms)
	}

	offs, err := st.LoadCatalogOfferings(ctx)
	if err != nil {
		t.Fatalf("load offerings: %v", err)
	}
	foundRemapped := false
	for _, o := range offs {
		if o.ID == "o1-t2" && o.CourseID == "c1" {
			foundRemapped = true
		}
	}
	if !foundRemapped {
		t.Fatalf("expected offering o1-t2 remapped to existing course c1, got %+v", offs)
	}

	// Verify normalized courseName filtering returns reviews across both c1 and c3 (same course name, different code).
	settings, _ := st.GetSettings(ctx)
	if _, _, err := st.CreateReview(ctx, CreateReviewParams{
		ID: "rc1", TeacherID: "upc:t1", CourseID: "c1", TermID: "t1", UserID: "u1",
		Dimensions: dims(4.2), Settings: settings, Now: now + 110,
	}); err != nil {
		t.Fatalf("create rc1: %v", err)
	}
	if _, _, err := st.CreateReview(ctx, CreateReviewParams{
		ID: "rc3", TeacherID: "upc:t1", CourseID: "c3", TermID: "t2", UserID: "u1",
		Dimensions: dims(4.8), Settings: settings, Now: now + 200,
	}); err != nil {
		t.Fatalf("create rc3: %v", err)
	}
	items, total, err := st.ListPublicTeacherReviews(ctx, "upc:t1", "", "地质学导论", "", "", false, 0, 20)
	if err != nil || total != 2 || len(items) != 2 {
		t.Fatalf("expected 2 reviews across renamed/recoded course, got total=%d len=%d err=%v", total, len(items), err)
	}
}
