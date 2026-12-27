package catalog

import (
	"context"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"sort"
	"strings"
	"sync/atomic"

	"github.com/dlam12138/UPCPocket/services/course-eval/internal/domain"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/store"
)

type College struct {
	ID      string   `json:"id"`
	Code    string   `json:"code"`
	Name    string   `json:"name"`
	Aliases []string `json:"aliases"`
	Campus  *string  `json:"campus,omitempty"`
}

type Term struct {
	ID        string `json:"id"`
	Code      string `json:"code"`
	YearTerm  string `json:"yearTerm"`
	IsCurrent bool   `json:"isCurrent"`
}

type Offering struct {
	ID                         string               `json:"id"`
	TeacherID                  string               `json:"teacherId"`
	CourseID                   string               `json:"courseId"`
	CourseCode                 *string              `json:"courseCode,omitempty"`
	CourseName                 string               `json:"courseName"`
	TermID                     string               `json:"termId"`
	YearTerm                   string               `json:"yearTerm"`
	IsCurrentTerm              bool                 `json:"isCurrentTerm"`
	ReviewCount                int                  `json:"reviewCount"`
	IndependentReviewerCount   int                  `json:"independentReviewerCount"`
	RatingPublic               bool                 `json:"ratingPublic"`
	OverallScore               *float64             `json:"overallScore"`
	Dimensions                 domain.SixDimensions `json:"dimensions"`
	AssessmentCounts           map[string]int       `json:"assessmentCounts,omitempty"`
}

type Teacher struct {
	ID                       string               `json:"id"`
	SourceID                 *string              `json:"sourceId,omitempty"`
	Name                     string               `json:"name"`
	Title                    *string              `json:"title"`
	CollegeID                string               `json:"collegeId"`
	CollegeName              string               `json:"collegeName"`
	Campus                   *string              `json:"campus"`
	IdentityKind             domain.IdentityKind  `json:"identityKind"`
	Tags                     []string             `json:"tags"`
	ReviewCount              int                  `json:"reviewCount"`
	IndependentReviewerCount int                  `json:"independentReviewerCount"`
	RatingPublic             bool                 `json:"ratingPublic"`
	OverallScore             *float64             `json:"overallScore"`
	Dimensions               domain.SixDimensions `json:"dimensions"`
	RatingVersion            int                  `json:"ratingVersion"`
	Offerings                []Offering           `json:"offerings"`
	HasCurrentTerm           bool                 `json:"hasCurrentTerm"`
}

type MetaPayload struct {
	ServiceMode           domain.ServiceMode `json:"serviceMode"`
	RatingVersion         int                `json:"ratingVersion"`
	MinIndependentReviews int                `json:"minIndependentReviews"`
	CommentsEnabled       bool               `json:"commentsEnabled"`
	PublicCommentsVisible bool               `json:"publicCommentsVisible"`
	AutoApproveScoreOnly  bool               `json:"autoApproveScoreOnly"`
	PowRequired           bool               `json:"powRequired"`
	PowDifficulty         int                `json:"powDifficulty"`
	CommentMaxLength      int                `json:"commentMaxLength"`
	Colleges              []College          `json:"colleges"`
	Terms                 []Term             `json:"terms"`
	CatalogVersion        int64              `json:"catalogVersion"`
}

type TeacherQuery struct {
	Query        string
	CollegeID    string
	OnlyThisTerm bool
	CourseOnly   bool
	Page         int
	PageSize     int
}

type Snapshot struct {
	Version    int64
	ETag       string
	Colleges   []College
	Terms      []Term
	Teachers   []Teacher
	teacherMap map[string]Teacher
	Settings   store.SystemSettings
}

type Loader struct {
	store *store.Store
	snap  atomic.Pointer[Snapshot]
}

func NewLoader(st *store.Store) *Loader {
	return &Loader{store: st}
}

func (l *Loader) Current() *Snapshot {
	return l.snap.Load()
}

func (l *Loader) Reload(ctx context.Context) (*Snapshot, error) {
	settings, err := l.store.GetSettings(ctx)
	if err != nil {
		return nil, err
	}
	colRows, err := l.store.LoadCatalogColleges(ctx)
	if err != nil {
		return nil, err
	}
	termRows, err := l.store.LoadCatalogTerms(ctx)
	if err != nil {
		return nil, err
	}
	tRows, err := l.store.LoadCatalogTeachers(ctx)
	if err != nil {
		return nil, err
	}
	offRows, err := l.store.LoadCatalogOfferings(ctx)
	if err != nil {
		return nil, err
	}
	assessCounts, err := l.store.LoadOfferingAssessmentCounts(ctx)
	if err != nil {
		return nil, err
	}

	colleges := make([]College, len(colRows))
	collegeNames := make(map[string]string, len(colRows))
	for i, c := range colRows {
		aliases := []string{}
		_ = json.Unmarshal([]byte(c.AliasesJSON), &aliases)
		colleges[i] = College{ID: c.ID, Code: c.Code, Name: c.Name, Aliases: aliases, Campus: c.Campus}
		collegeNames[c.ID] = c.Name
	}

	terms := make([]Term, len(termRows))
	termMap := make(map[string]Term, len(termRows))
	for i, tm := range termRows {
		t := Term{ID: tm.ID, Code: tm.Code, YearTerm: tm.YearTerm, IsCurrent: tm.IsCurrent}
		terms[i] = t
		termMap[t.ID] = t
	}

	offByTeacher := make(map[string][]Offering)
	for _, o := range offRows {
		tm := termMap[o.TermID]
		off := Offering{
			ID:                       o.ID,
			TeacherID:                o.TeacherID,
			CourseID:                 o.CourseID,
			CourseCode:               o.CourseCode,
			CourseName:               o.CourseName,
			TermID:                   o.TermID,
			YearTerm:                 tm.YearTerm,
			IsCurrentTerm:            tm.IsCurrent,
			ReviewCount:              o.ReviewCount,
			IndependentReviewerCount: o.IndependentReviewerCount,
			RatingPublic:             o.RatingPublic,
			OverallScore:             o.OverallScore,
			Dimensions:               o.Dimensions,
			AssessmentCounts: assessCounts[store.OfferingAssessmentCountKey{
				TeacherID: o.TeacherID,
				CourseID:  o.CourseID,
				TermID:    o.TermID,
			}],
		}
		offByTeacher[o.TeacherID] = append(offByTeacher[o.TeacherID], off)
	}

	teachers := make([]Teacher, len(tRows))
	tMap := make(map[string]Teacher, len(tRows))
	for i, tr := range tRows {
		tags := []string{}
		_ = json.Unmarshal([]byte(tr.TagsJSON), &tags)
		offs := offByTeacher[tr.ID]
		if offs == nil {
			offs = []Offering{}
		}
		hasCur := false
		for _, o := range offs {
			if o.IsCurrentTerm {
				hasCur = true
				break
			}
		}
		t := Teacher{
			ID:                       tr.ID,
			SourceID:                 tr.SourceID,
			Name:                     tr.Name,
			Title:                    tr.Title,
			CollegeID:                tr.CollegeID,
			CollegeName:              collegeNames[tr.CollegeID],
			Campus:                   tr.Campus,
			IdentityKind:             domain.IdentityKind(tr.IdentityKind),
			Tags:                     tags,
			ReviewCount:              tr.ReviewCount,
			IndependentReviewerCount: tr.IndependentReviewerCount,
			RatingPublic:             tr.RatingPublic,
			OverallScore:             tr.OverallScore,
			Dimensions:               tr.Dimensions,
			RatingVersion:            domain.RatingVersion,
			Offerings:                offs,
			HasCurrentTerm:           hasCur,
		}
		teachers[i] = t
	}

	// Strictly anti-ranking: only name + unique ID determines public teacher ordering.
	sort.Slice(teachers, func(i, j int) bool {
		if teachers[i].Name != teachers[j].Name {
			return teachers[i].Name < teachers[j].Name
		}
		return teachers[i].ID < teachers[j].ID
	})
	for _, t := range teachers {
		tMap[t.ID] = t
	}

	h := sha256.Sum256([]byte(fmt.Sprintf("v=%d;t=%d;o=%d;c=%v;p=%v;a=%v;pr=%v;pd=%d",
		settings.CatalogVersion, len(teachers), len(offRows), settings.CommentsEnabled, settings.PublicCommentsVisible, settings.AutoApproveScoreOnly, settings.PowRequired, settings.PowDifficulty)))
	etag := `"` + hex.EncodeToString(h[:8]) + `"`

	snap := &Snapshot{
		Version:    settings.CatalogVersion,
		ETag:       etag,
		Colleges:   colleges,
		Terms:      terms,
		Teachers:   teachers,
		teacherMap: tMap,
		Settings:   settings,
	}
	l.snap.Store(snap)
	return snap, nil
}

func (s *Snapshot) Meta() MetaPayload {
	return MetaPayload{
		ServiceMode:           s.Settings.ServiceMode,
		RatingVersion:         domain.RatingVersion,
		MinIndependentReviews: s.Settings.MinIndependentReviews,
		CommentsEnabled:       s.Settings.CommentsEnabled,
		PublicCommentsVisible: s.Settings.PublicCommentsVisible,
		AutoApproveScoreOnly:  s.Settings.AutoApproveScoreOnly,
		PowRequired:           s.Settings.PowRequired,
		PowDifficulty:         s.Settings.PowDifficulty,
		CommentMaxLength:      s.Settings.CommentMaxLength,
		Colleges:              s.Colleges,
		Terms:                 s.Terms,
		CatalogVersion:        s.Version,
	}
}

func (s *Snapshot) GetTeacher(id string) (Teacher, bool) {
	t, ok := s.teacherMap[id]
	return t, ok
}

func (s *Snapshot) QueryTeachers(q TeacherQuery) ([]Teacher, int) {
	if q.Page < 0 {
		q.Page = 0
	}
	if q.PageSize <= 0 || q.PageSize > 50 {
		q.PageSize = 20
	}
	needle := strings.ToLower(strings.TrimSpace(q.Query))
	matched := make([]Teacher, 0)
	for _, t := range s.Teachers {
		if q.CollegeID != "" && q.CollegeID != "all" && t.CollegeID != q.CollegeID {
			continue
		}
		if q.OnlyThisTerm && !t.HasCurrentTerm {
			continue
		}
		if needle != "" {
			courseMatch := false
			for _, o := range t.Offerings {
				if strings.Contains(strings.ToLower(o.CourseName), needle) ||
					(o.CourseCode != nil && strings.Contains(strings.ToLower(*o.CourseCode), needle)) {
					courseMatch = true
					break
				}
			}
			if q.CourseOnly {
				if !courseMatch {
					continue
				}
			} else {
				nameMatch := strings.Contains(strings.ToLower(t.Name), needle)
				tagMatch := false
				for _, tag := range t.Tags {
					if strings.Contains(strings.ToLower(tag), needle) {
						tagMatch = true
						break
					}
				}
				if !courseMatch && !nameMatch && !tagMatch {
					continue
				}
			}
		}
		matched = append(matched, t)
	}
	total := len(matched)
	start := q.Page * q.PageSize
	if start >= total {
		return []Teacher{}, total
	}
	end := start + q.PageSize
	if end > total {
		end = total
	}
	return matched[start:end], total
}
