package domain

import (
	"errors"
	"math"
	"strings"
	"time"
	"unicode/utf8"
)

const (
	RatingVersion           = 2
	AnonymousAuthorNickname = "匿名石大学子"
)

// Fixed API error codes per docs/design/2026-12-27-course-eval-plan.md Section 7.5.
const (
	ErrCodeInvalidRequest              = "INVALID_REQUEST"
	ErrCodeValidationFailed            = "VALIDATION_FAILED"
	ErrCodeAuthRequired                = "AUTH_REQUIRED"
	ErrCodeUserMuted                   = "USER_MUTED"
	ErrCodeUserBanned                  = "USER_BANNED"
	ErrCodeStudentAccountRequired      = "STUDENT_ACCOUNT_REQUIRED"
	ErrCodeAccountKindReverifyRequired = "ACCOUNT_KIND_REVERIFY_REQUIRED"
	ErrCodeRatingVersionMismatch       = "RATING_VERSION_MISMATCH"
	ErrCodeCommentsDisabled            = "COMMENTS_DISABLED"
	ErrCodeContentBlocked              = "CONTENT_BLOCKED"
	ErrCodeDuplicateOfferingReview     = "DUPLICATE_OFFERING_REVIEW"
	ErrCodeRateLimited                 = "RATE_LIMITED"
	ErrCodeSourceBanned                = "SOURCE_BANNED"
	ErrCodeServiceReadOnly             = "SERVICE_READ_ONLY"
	ErrCodeTeacherNotFound             = "TEACHER_NOT_FOUND"
	ErrCodeOfferingNotFound            = "OFFERING_NOT_FOUND"
	ErrCodeReviewNotFound              = "REVIEW_NOT_FOUND"
	ErrCodeGovernanceNotFound          = "GOVERNANCE_NOT_FOUND"
	ErrCodeForbidden                   = "FORBIDDEN"
	ErrCodeAlreadyReported             = "ALREADY_REPORTED"
	ErrCodePoWInvalid                  = "POW_INVALID"
	ErrCodePoWExpired                  = "POW_EXPIRED"
	ErrCodeAuthServiceUnavailable      = "AUTH_SERVICE_UNAVAILABLE"
	ErrCodeInternalError               = "INTERNAL_ERROR"
)

var (
	ErrValidationFailed = errors.New("validation failed")
	shanghaiLoc         = time.FixedZone("CST", 8*3600)
)

type ServiceMode string

const (
	ServiceModeNormal   ServiceMode = "NORMAL"
	ServiceModeReadOnly ServiceMode = "READ_ONLY"
)

func (m ServiceMode) Valid() bool {
	return m == ServiceModeNormal || m == ServiceModeReadOnly
}

type AccountKind string

const (
	AccountKindStudent AccountKind = "STUDENT"
	AccountKindStaff   AccountKind = "STAFF"
	AccountKindUnknown AccountKind = "UNKNOWN"
)

func (k AccountKind) Valid() bool {
	return k == AccountKindStudent || k == AccountKindStaff || k == AccountKindUnknown
}

type UserStatus string

const (
	UserStatusActive UserStatus = "ACTIVE"
	UserStatusMuted  UserStatus = "MUTED"
	UserStatusBanned UserStatus = "BANNED"
)

type IdentityKind string

const (
	IdentityKindOfficialProfile     IdentityKind = "official_profile"
	IdentityKindTimetableUnitName   IdentityKind = "timetable_unit_name"
)

func IdentityKindFromSourceID(sourceID string) IdentityKind {
	if strings.HasPrefix(strings.TrimSpace(sourceID), "tt-") {
		return IdentityKindTimetableUnitName
	}
	return IdentityKindOfficialProfile
}

type ReviewStatus string

const (
	ReviewStatusPendingReview   ReviewStatus = "PENDING_REVIEW"
	ReviewStatusApproved        ReviewStatus = "APPROVED"
	ReviewStatusRejected        ReviewStatus = "REJECTED"
	ReviewStatusWithdrawn       ReviewStatus = "WITHDRAWN"
	ReviewStatusFoldedByReports ReviewStatus = "FOLDED_BY_REPORTS"
	ReviewStatusRemoved         ReviewStatus = "REMOVED"
)

func (s ReviewStatus) Valid() bool {
	switch s {
	case ReviewStatusPendingReview, ReviewStatusApproved, ReviewStatusRejected,
		ReviewStatusWithdrawn, ReviewStatusFoldedByReports, ReviewStatusRemoved:
		return true
	default:
		return false
	}
}

type GovernanceRequestType string

const (
	GovernanceTeacherProfileCorrection GovernanceRequestType = "teacher_profile_correction"
	GovernanceCourseOfferingCorrection GovernanceRequestType = "course_offering_correction"
	GovernanceReviewReport             GovernanceRequestType = "review_report"
	GovernanceReviewWithdrawal         GovernanceRequestType = "review_withdrawal"
)

func (t GovernanceRequestType) Valid() bool {
	switch t {
	case GovernanceTeacherProfileCorrection, GovernanceCourseOfferingCorrection,
		GovernanceReviewReport, GovernanceReviewWithdrawal:
		return true
	default:
		return false
	}
}

type GovernanceStatus string

const (
	GovernanceStatusSubmitted GovernanceStatus = "submitted"
	GovernanceStatusTriaged   GovernanceStatus = "triaged"
	GovernanceStatusInReview  GovernanceStatus = "in_review"
	GovernanceStatusAccepted  GovernanceStatus = "accepted"
	GovernanceStatusRejected  GovernanceStatus = "rejected"
	GovernanceStatusWithdrawn GovernanceStatus = "withdrawn"
	GovernanceStatusCompleted GovernanceStatus = "completed"
)

func (s GovernanceStatus) Valid() bool {
	switch s {
	case GovernanceStatusSubmitted, GovernanceStatusTriaged, GovernanceStatusInReview,
		GovernanceStatusAccepted, GovernanceStatusRejected, GovernanceStatusWithdrawn, GovernanceStatusCompleted:
		return true
	default:
		return false
	}
}

type ReportReason string

const (
	ReportReasonSpam          ReportReason = "SPAM"
	ReportReasonInappropriate ReportReason = "INAPPROPRIATE"
	ReportReasonFalseInfo     ReportReason = "FALSE_INFO"
	ReportReasonPrivacy       ReportReason = "PRIVACY"
	ReportReasonOther         ReportReason = "OTHER"
)

func (r ReportReason) Valid() bool {
	switch r {
	case ReportReasonSpam, ReportReasonInappropriate, ReportReasonFalseInfo, ReportReasonPrivacy, ReportReasonOther:
		return true
	default:
		return false
	}
}

type WordSeverity string

const (
	WordSeverityBlock  WordSeverity = "BLOCK"
	WordSeverityReview WordSeverity = "REVIEW"
)

func (s WordSeverity) Valid() bool {
	return s == WordSeverityBlock || s == WordSeverityReview
}

type BanScope string

const (
	BanScopeIP     BanScope = "IP"
	BanScopeSubnet BanScope = "SUBNET"
)

func (s BanScope) Valid() bool {
	return s == BanScopeIP || s == BanScopeSubnet
}

type AssessmentMode string

const (
	AssessmentModeProcessOnly   AssessmentMode = "PROCESS_ONLY"
	AssessmentModeFinalClosed   AssessmentMode = "FINAL_CLOSED"
	AssessmentModeFinalOpen     AssessmentMode = "FINAL_OPEN"
	AssessmentModeFinalSemiOpen AssessmentMode = "FINAL_SEMI_OPEN"
)

func (m AssessmentMode) Valid() bool {
	switch m {
	case AssessmentModeProcessOnly, AssessmentModeFinalClosed, AssessmentModeFinalOpen, AssessmentModeFinalSemiOpen:
		return true
	default:
		return false
	}
}

// SixDimensions holds all six required rating dimensions for rating_version = 2.
// Pointers ensure missing fields are explicitly rejected rather than defaulting to zero.
type SixDimensions struct {
	AttendanceStrictness *float64 `json:"attendanceStrictness"`
	GradingLeniency      *float64 `json:"gradingLeniency"`
	EffortMatters        *float64 `json:"effortMatters"`
	WorkloadDifficulty   *float64 `json:"workloadDifficulty"`
	Approachability      *float64 `json:"approachability"`
	TeachingQuality      *float64 `json:"teachingQuality"`
}

func (d SixDimensions) Values() [6]*float64 {
	return [6]*float64{
		d.AttendanceStrictness,
		d.GradingLeniency,
		d.EffortMatters,
		d.WorkloadDifficulty,
		d.Approachability,
		d.TeachingQuality,
	}
}

// ValidateSixDimensions strictly enforces all six scores are present, finite,
// in [4.0, 5.0], and exact 0.1-step decimals (e.g. 4.15 is rejected, never rounded).
func ValidateSixDimensions(d SixDimensions) error {
	for _, ptr := range d.Values() {
		if ptr == nil {
			return ErrValidationFailed
		}
		v := *ptr
		if math.IsNaN(v) || math.IsInf(v, 0) {
			return ErrValidationFailed
		}
		if v < 4.0 || v > 5.0 {
			return ErrValidationFailed
		}
		scaled := v * 10.0
		if math.Abs(scaled-math.Round(scaled)) > 1e-9 {
			return ErrValidationFailed
		}
	}
	return nil
}

func (d SixDimensions) Overall() float64 {
	sum := *d.AttendanceStrictness + *d.GradingLeniency + *d.EffortMatters +
		*d.WorkloadDifficulty + *d.Approachability + *d.TeachingQuality
	return math.Round((sum/6.0)*10.0) / 10.0
}

func RoundOneDecimal(v float64) float64 {
	return math.Round(v*10.0) / 10.0
}

func ValidateSafeID(raw string) error {
	if len(raw) < 1 || len(raw) > 200 || raw == "__meta" {
		return ErrValidationFailed
	}
	if strings.Contains(raw, "..") {
		return ErrValidationFailed
	}
	for i := 0; i < len(raw); i++ {
		c := raw[i]
		if c == '/' || c == '\\' || c < 0x20 || c == 0x7f {
			return ErrValidationFailed
		}
	}
	return nil
}

func ValidateComment(raw string, maxLen int) (string, error) {
	if maxLen < 50 {
		maxLen = 50
	}
	if maxLen > 2000 {
		maxLen = 2000
	}
	trimmed := strings.TrimSpace(raw)
	if trimmed == "" {
		return "", nil
	}
	if utf8.RuneCountInString(trimmed) > maxLen {
		return "", ErrValidationFailed
	}
	return trimmed, nil
}

// WeekBucket converts a Unix timestamp to the Monday YYYY-MM-DD of its Asia/Shanghai ISO week.
func WeekBucket(unixSec int64) string {
	t := time.Unix(unixSec, 0).In(shanghaiLoc)
	wd := int(t.Weekday())
	if wd == 0 {
		wd = 7
	}
	monday := t.AddDate(0, 0, -(wd - 1))
	return monday.Format("2006-01-02")
}

// DayBucket returns the Asia/Shanghai YYYY-MM-DD bucket for daily rate limits.
func DayBucket(unixSec int64) string {
	return time.Unix(unixSec, 0).In(shanghaiLoc).Format("2006-01-02")
}
