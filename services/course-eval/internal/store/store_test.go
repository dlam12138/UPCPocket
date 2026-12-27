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
	corrs, err := st.ListDataCorrections(ctx, 10)
	if err != nil || len(corrs) != 2 || corrs[0].RequestID != nil {
		t.Fatalf("expected 2 surviving corrections with null requestId, got %+v err=%v", corrs, err)
	}
}
