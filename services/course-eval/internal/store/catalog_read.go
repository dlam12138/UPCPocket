package store

import (
	"context"
	"database/sql"

	"github.com/dlam12138/UPCPocket/services/course-eval/internal/domain"
)

type CatalogCollegeRow struct {
	ID          string
	Code        string
	Name        string
	AliasesJSON string
	Campus      *string
}

type CatalogTermRow struct {
	ID        string
	Code      string
	YearTerm  string
	IsCurrent bool
}

type CatalogTeacherRow struct {
	ID                       string
	SourceID                 *string
	Name                     string
	Title                    *string
	CollegeID                string
	Campus                   *string
	IdentityKind             string
	TagsJSON                 string
	ReviewCount              int
	IndependentReviewerCount int
	RatingPublic             bool
	OverallScore             *float64
	Dimensions               domain.SixDimensions
}

type CatalogOfferingRow struct {
	ID                       string
	TeacherID                string
	CourseID                 string
	CourseCode               *string
	CourseName               string
	TermID                   string
	ReviewCount              int
	IndependentReviewerCount int
	RatingPublic             bool
	OverallScore             *float64
	Dimensions               domain.SixDimensions
}

func (s *Store) LoadCatalogColleges(ctx context.Context) ([]CatalogCollegeRow, error) {
	rows, err := s.readDB.QueryContext(ctx, `SELECT id, code, name, aliases_json, campus FROM colleges ORDER BY code ASC`)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]CatalogCollegeRow, 0)
	for rows.Next() {
		var r CatalogCollegeRow
		var campus sql.NullString
		if err := rows.Scan(&r.ID, &r.Code, &r.Name, &r.AliasesJSON, &campus); err != nil {
			return nil, err
		}
		if campus.Valid {
			v := campus.String
			r.Campus = &v
		}
		out = append(out, r)
	}
	return out, rows.Err()
}

func (s *Store) LoadCatalogTerms(ctx context.Context) ([]CatalogTermRow, error) {
	rows, err := s.readDB.QueryContext(ctx, `SELECT id, code, year_term, is_current FROM terms ORDER BY code DESC`)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]CatalogTermRow, 0)
	for rows.Next() {
		var r CatalogTermRow
		var cur int
		if err := rows.Scan(&r.ID, &r.Code, &r.YearTerm, &cur); err != nil {
			return nil, err
		}
		r.IsCurrent = cur == 1
		out = append(out, r)
	}
	return out, rows.Err()
}

func (s *Store) LoadCatalogTeachers(ctx context.Context) ([]CatalogTeacherRow, error) {
	rows, err := s.readDB.QueryContext(ctx,
		`SELECT id, source_id, name, title, college_id, campus, identity_kind, tags_json,
		        review_count, independent_reviewer_count, rating_public,
		        overall_score, avg_attendance, avg_grading, avg_effort,
		        avg_workload, avg_approachability, avg_teaching
		 FROM teachers`,
	)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]CatalogTeacherRow, 0)
	for rows.Next() {
		var r CatalogTeacherRow
		var srcID, title, campus sql.NullString
		var pub int
		var ov, att, grd, eff, wrk, app, tch sql.NullFloat64
		if err := rows.Scan(
			&r.ID, &srcID, &r.Name, &title, &r.CollegeID, &campus, &r.IdentityKind, &r.TagsJSON,
			&r.ReviewCount, &r.IndependentReviewerCount, &pub,
			&ov, &att, &grd, &eff, &wrk, &app, &tch,
		); err != nil {
			return nil, err
		}
		if srcID.Valid {
			v := srcID.String
			r.SourceID = &v
		}
		if title.Valid {
			v := title.String
			r.Title = &v
		}
		if campus.Valid {
			v := campus.String
			r.Campus = &v
		}
		r.RatingPublic = pub == 1
		r.OverallScore = nullFloatPtr(ov)
		r.Dimensions = domain.SixDimensions{
			AttendanceStrictness: nullFloatPtr(att),
			GradingLeniency:      nullFloatPtr(grd),
			EffortMatters:        nullFloatPtr(eff),
			WorkloadDifficulty:   nullFloatPtr(wrk),
			Approachability:      nullFloatPtr(app),
			TeachingQuality:      nullFloatPtr(tch),
		}
		out = append(out, r)
	}
	return out, rows.Err()
}

func (s *Store) LoadCatalogOfferings(ctx context.Context) ([]CatalogOfferingRow, error) {
	rows, err := s.readDB.QueryContext(ctx,
		`SELECT o.id, o.teacher_id, o.course_id, c.code, c.name, o.term_id,
		        COALESCE(st.review_count, 0), COALESCE(st.independent_reviewer_count, 0), COALESCE(st.rating_public, 0),
		        st.overall_score, st.avg_attendance, st.avg_grading, st.avg_effort,
		        st.avg_workload, st.avg_approachability, st.avg_teaching
		 FROM course_offerings o
		 JOIN courses c ON c.id = o.course_id
		 LEFT JOIN offering_rating_stats st
		   ON st.teacher_id = o.teacher_id AND st.course_id = o.course_id AND st.term_id = o.term_id
		 ORDER BY o.term_id DESC, c.name ASC`,
	)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]CatalogOfferingRow, 0)
	for rows.Next() {
		var r CatalogOfferingRow
		var code sql.NullString
		var pub int
		var ov, att, grd, eff, wrk, app, tch sql.NullFloat64
		if err := rows.Scan(
			&r.ID, &r.TeacherID, &r.CourseID, &code, &r.CourseName, &r.TermID,
			&r.ReviewCount, &r.IndependentReviewerCount, &pub,
			&ov, &att, &grd, &eff, &wrk, &app, &tch,
		); err != nil {
			return nil, err
		}
		if code.Valid {
			v := code.String
			r.CourseCode = &v
		}
		r.RatingPublic = pub == 1
		r.OverallScore = nullFloatPtr(ov)
		r.Dimensions = domain.SixDimensions{
			AttendanceStrictness: nullFloatPtr(att),
			GradingLeniency:      nullFloatPtr(grd),
			EffortMatters:        nullFloatPtr(eff),
			WorkloadDifficulty:   nullFloatPtr(wrk),
			Approachability:      nullFloatPtr(app),
			TeachingQuality:      nullFloatPtr(tch),
		}
		out = append(out, r)
	}
	return out, rows.Err()
}

func nullFloatPtr(nf sql.NullFloat64) *float64 {
	if !nf.Valid {
		return nil
	}
	v := nf.Float64
	return &v
}
