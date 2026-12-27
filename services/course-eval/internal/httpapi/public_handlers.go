package httpapi

import (
	"net/http"
	"strconv"
	"strings"
	"time"

	"github.com/dlam12138/UPCPocket/services/course-eval/internal/catalog"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/domain"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/security"
)

var (
	ruleReadIP1m  = security.Rule{Name: "read_ip_1m", Limit: 60, Window: time.Minute}
	ruleReadSub1m = security.Rule{Name: "read_sub_1m", Limit: 300, Window: time.Minute}
	ruleChalIP1m  = security.Rule{Name: "chal_ip_1m", Limit: 12, Window: time.Minute}
	ruleChalSub1m = security.Rule{Name: "chal_sub_1m", Limit: 48, Window: time.Minute}
)

func (s *Server) handleChallenge(w http.ResponseWriter, r *http.Request) {
	_, ipHash, subnetHash := s.callerHashes(r)
	settings, ok := s.checkNotReadOnly(w, r)
	if !ok || !s.checkSourceBanned(w, r, ipHash, subnetHash) {
		return
	}
	if !s.checkRate(w, ruleChalIP1m, ipHash) || !s.checkRate(w, ruleChalSub1m, subnetHash) {
		return
	}
	writeJSON(w, http.StatusOK, s.pow.Issue(settings.PowDifficulty))
}

func (s *Server) handleHealth(w http.ResponseWriter, _ *http.Request) {
	snap := s.catalog.Current()
	loaded := snap != nil
	tCount := 0
	offCount := 0
	if loaded {
		tCount = len(snap.Teachers)
		for _, t := range snap.Teachers {
			offCount += len(t.Offerings)
		}
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"ok":            true,
		"catalogLoaded": loaded,
		"teacherCount":  tCount,
		"offeringCount": offCount,
	})
}

func (s *Server) handleMeta(w http.ResponseWriter, r *http.Request) {
	_, ipHash, subnetHash := s.callerHashes(r)
	if !s.checkRate(w, ruleReadIP1m, ipHash) || !s.checkRate(w, ruleReadSub1m, subnetHash) {
		return
	}
	snap := s.catalog.Current()
	if snap == nil {
		writeError(w, http.StatusServiceUnavailable, domain.ErrCodeInternalError, "目录尚未初始化。")
		return
	}
	w.Header().Set("ETag", snap.ETag)
	w.Header().Set("Cache-Control", "public, max-age=60, must-revalidate")
	if strings.TrimSpace(r.Header.Get("If-None-Match")) == snap.ETag {
		w.WriteHeader(http.StatusNotModified)
		return
	}
	writeJSON(w, http.StatusOK, snap.Meta())
}

func (s *Server) handleListTeachers(w http.ResponseWriter, r *http.Request) {
	_, ipHash, subnetHash := s.callerHashes(r)
	if !s.checkRate(w, ruleReadIP1m, ipHash) || !s.checkRate(w, ruleReadSub1m, subnetHash) {
		return
	}
	snap := s.catalog.Current()
	if snap == nil {
		writeError(w, http.StatusServiceUnavailable, domain.ErrCodeInternalError, "目录尚未初始化。")
		return
	}
	q := r.URL.Query()
	queryText := strings.TrimSpace(q.Get("query"))
	collegeID := strings.TrimSpace(q.Get("collegeId"))
	if len(queryText) > 200 || len(collegeID) > 200 {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "筛选条件过长。")
		return
	}
	page, err := parseBoundedInt(q.Get("page"), 0, 0, 100000)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "分页参数无效。")
		return
	}
	pageSize, err := parseBoundedInt(q.Get("pageSize"), 20, 1, 50)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "每页条数须在 1–50 之间。")
		return
	}
	items, total := snap.QueryTeachers(catalog.TeacherQuery{
		Query:        queryText,
		CollegeID:    collegeID,
		OnlyThisTerm: q.Get("onlyThisTerm") == "true",
		CourseOnly:   q.Get("courseOnly") == "true",
		Page:         page,
		PageSize:     pageSize,
	})
	writeJSON(w, http.StatusOK, map[string]any{"items": items, "total": total})
}

func (s *Server) handleGetTeacher(w http.ResponseWriter, r *http.Request) {
	_, ipHash, subnetHash := s.callerHashes(r)
	if !s.checkRate(w, ruleReadIP1m, ipHash) || !s.checkRate(w, ruleReadSub1m, subnetHash) {
		return
	}
	id := r.PathValue("id")
	if err := domain.ValidateSafeID(id); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "教师 ID 无效。")
		return
	}
	snap := s.catalog.Current()
	if snap == nil {
		writeError(w, http.StatusServiceUnavailable, domain.ErrCodeInternalError, "目录尚未初始化。")
		return
	}
	teacher, ok := snap.GetTeacher(id)
	if !ok {
		writeError(w, http.StatusNotFound, domain.ErrCodeTeacherNotFound, "未找到对应教师。")
		return
	}
	writeJSON(w, http.StatusOK, teacher)
}

func (s *Server) handleListTeacherReviews(w http.ResponseWriter, r *http.Request) {
	_, ipHash, subnetHash := s.callerHashes(r)
	if !s.checkRate(w, ruleReadIP1m, ipHash) || !s.checkRate(w, ruleReadSub1m, subnetHash) {
		return
	}
	teacherID := r.PathValue("id")
	if err := domain.ValidateSafeID(teacherID); err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "教师 ID 无效。")
		return
	}
	q := r.URL.Query()
	courseID := strings.TrimSpace(q.Get("courseId"))
	courseName := strings.TrimSpace(q.Get("courseName"))
	termID := strings.TrimSpace(q.Get("termId"))
	if courseID != "" {
		if err := domain.ValidateSafeID(courseID); err != nil {
			writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "课程 ID 无效。")
			return
		}
	}
	if len(courseName) > 200 {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "课程名称过长。")
		return
	}
	if termID != "" {
		if err := domain.ValidateSafeID(termID); err != nil {
			writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "学期 ID 无效。")
			return
		}
	}
	page, err := parseBoundedInt(q.Get("page"), 0, 0, 100000)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "分页参数无效。")
		return
	}
	pageSize, err := parseBoundedInt(q.Get("pageSize"), 20, 1, 30)
	if err != nil {
		writeError(w, http.StatusBadRequest, domain.ErrCodeInvalidRequest, "每页条数须在 1–30 之间。")
		return
	}
	settings, err := s.store.GetSettings(r.Context())
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "服务暂时不可用。")
		return
	}
	viewerID := ""
	if u, ok := s.optionalUser(r); ok && u.Status != domain.UserStatusBanned {
		viewerID = u.ID
	}
	items, total, err := s.store.ListPublicTeacherReviews(r.Context(), teacherID, courseID, courseName, termID, viewerID, settings.PublicCommentsVisible, page, pageSize)
	if err != nil {
		writeError(w, http.StatusInternalServerError, domain.ErrCodeInternalError, "评价列表读取失败。")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"items": items, "total": total})
}

func parseBoundedInt(raw string, fallback, minVal, maxVal int) (int, error) {
	if strings.TrimSpace(raw) == "" {
		return fallback, nil
	}
	n, err := strconv.Atoi(strings.TrimSpace(raw))
	if err != nil || n < minVal || n > maxVal {
		return 0, domain.ErrValidationFailed
	}
	return n, nil
}
