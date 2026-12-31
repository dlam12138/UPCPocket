package domain

import (
	"errors"
	"math"
	"strings"
	"unicode"
	"unicode/utf8"
)

// Fixed API error codes per docs/design/2026-12-26-dining-review-plan.md Section 7.5.
const (
	ErrCodeInvalidRequest        = "INVALID_REQUEST"
	ErrCodeValidationFailed      = "VALIDATION_FAILED"
	ErrCodeEmailDomainNotAllowed = "EMAIL_DOMAIN_NOT_ALLOWED"
	ErrCodeOTPInvalid            = "OTP_INVALID"
	ErrCodeOTPExpired            = "OTP_EXPIRED"
	ErrCodeOTPAttemptsExceeded   = "OTP_ATTEMPTS_EXCEEDED"
	ErrCodeSMTPQuotaExceeded     = "SMTP_QUOTA_EXCEEDED"
	ErrCodeSMTPUnavailable       = "SMTP_UNAVAILABLE"
	ErrCodeAuthRequired          = "AUTH_REQUIRED"
	ErrCodeInvalidCredentials    = "INVALID_CREDENTIALS"
	ErrCodeUserMuted             = "USER_MUTED"
	ErrCodeUserBanned            = "USER_BANNED"
	ErrCodeNicknameBlocked       = "NICKNAME_BLOCKED"
	ErrCodePoWInvalid            = "POW_INVALID"
	ErrCodePoWExpired            = "POW_EXPIRED"
	ErrCodeRateLimited           = "RATE_LIMITED"
	ErrCodeSourceBanned          = "SOURCE_BANNED"
	ErrCodeContentBlocked        = "CONTENT_BLOCKED"
	ErrCodeDuplicateReview       = "DUPLICATE_REVIEW"
	ErrCodeImageTooLarge         = "IMAGE_TOO_LARGE"
	ErrCodeImageInvalid          = "IMAGE_INVALID"
	ErrCodeImageLimitExceeded    = "IMAGE_LIMIT_EXCEEDED"
	ErrCodeStorageQuotaExceeded  = "STORAGE_QUOTA_EXCEEDED"
	ErrCodeImagesDisabled        = "IMAGES_DISABLED"
	ErrCodeServiceReadOnly       = "SERVICE_READ_ONLY"
	ErrCodeStallNotFound         = "STALL_NOT_FOUND"
	ErrCodeReviewNotFound        = "REVIEW_NOT_FOUND"
	ErrCodeForbidden             = "FORBIDDEN"
	ErrCodeAlreadyReported       = "ALREADY_REPORTED"
	ErrCodeDownstreamUnavailable = "DOWNSTREAM_UNAVAILABLE"
	ErrCodeInternalError         = "INTERNAL_ERROR"
)

var (
	ErrValidationFailed      = errors.New("validation failed")
	ErrEmailDomainNotAllowed = errors.New("email domain not allowed")
)

type ServiceMode string

const (
	ServiceModeNormal       ServiceMode = "NORMAL"
	ServiceModePreReviewAll ServiceMode = "PRE_REVIEW_ALL"
	ServiceModeTextOnly     ServiceMode = "TEXT_ONLY"
	ServiceModeReadOnly     ServiceMode = "READ_ONLY"
)

func (m ServiceMode) Valid() bool {
	switch m {
	case ServiceModeNormal, ServiceModePreReviewAll, ServiceModeTextOnly, ServiceModeReadOnly:
		return true
	default:
		return false
	}
}

type OTPPurpose string

const (
	OTPPurposeRegister      OTPPurpose = "REGISTER"
	OTPPurposeResetPassword OTPPurpose = "RESET_PASSWORD"
)

func (p OTPPurpose) Valid() bool {
	return p == OTPPurposeRegister || p == OTPPurposeResetPassword
}

type UserStatus string

const (
	UserStatusActive UserStatus = "ACTIVE"
	UserStatusMuted  UserStatus = "MUTED"
	UserStatusBanned UserStatus = "BANNED"
)

func (s UserStatus) Valid() bool {
	return s == UserStatusActive || s == UserStatusMuted || s == UserStatusBanned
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

func AccountKindFromEmailDomain(dom string) AccountKind {
	switch strings.ToLower(strings.TrimSpace(dom)) {
	case "s.upc.edu.cn":
		return AccountKindStudent
	case "upc.edu.cn":
		return AccountKindStaff
	default:
		return AccountKindUnknown
	}
}

type StallStatus string

const (
	StallStatusOpen   StallStatus = "OPEN"
	StallStatusClosed StallStatus = "CLOSED"
	StallStatusEmpty  StallStatus = "EMPTY"
)

func (s StallStatus) Valid() bool {
	return s == StallStatusOpen || s == StallStatusClosed || s == StallStatusEmpty
}

type ReviewStatus string

const (
	ReviewStatusPublished       ReviewStatus = "PUBLISHED"
	ReviewStatusPendingReview   ReviewStatus = "PENDING_REVIEW"
	ReviewStatusFoldedByReports ReviewStatus = "FOLDED_BY_REPORTS"
	ReviewStatusRejected        ReviewStatus = "REJECTED"
	ReviewStatusRemoved         ReviewStatus = "REMOVED"
)

func (s ReviewStatus) Valid() bool {
	switch s {
	case ReviewStatusPublished, ReviewStatusPendingReview, ReviewStatusFoldedByReports, ReviewStatusRejected, ReviewStatusRemoved:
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

var validCategories = map[string]struct{}{
	"SELF":     {},
	"RICE":     {},
	"NOODLE":   {},
	"DRINK":    {},
	"SNACK":    {},
	"MALATANG": {},
	"HALAL":    {},
	"CLOSED":   {},
	"EMPTY":    {},
	"OTHER":    {},
}

func IsValidCategory(cat string) bool {
	_, ok := validCategories[strings.ToUpper(strings.TrimSpace(cat))]
	return ok
}

func IsValidSpanHint(span string) bool {
	switch strings.ToLower(strings.TrimSpace(span)) {
	case "normal", "mid", "tall":
		return true
	default:
		return false
	}
}

func IsValidTopType(topType string) bool {
	switch strings.ToLower(strings.TrimSpace(topType)) {
	case "self", "row4", "row5", "none":
		return true
	default:
		return false
	}
}

func IsValidSlugID(id string) bool {
	if len(id) < 1 || len(id) > 64 {
		return false
	}
	for i := 0; i < len(id); i++ {
		c := id[i]
		ok := (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '-' || c == '_'
		if !ok {
			return false
		}
	}
	return true
}

// ComputeOverallScore computes the exact arithmetic mean of the 3 rating dimensions.
func ComputeOverallScore(taste, value, speed int) float64 {
	return float64(taste+value+speed) / 3.0
}

// NormalizeAndValidateEmail trims, lowercases, forbids '+' aliases and malformed local parts,
// and enforces exact domain allowlist membership (e.g., s.upc.edu.cn, upc.edu.cn).
func NormalizeAndValidateEmail(raw string, allowedDomains []string) (normalized string, domainPart string, err error) {
	trimmed := strings.ToLower(strings.TrimSpace(raw))
	if trimmed == "" || len(trimmed) > 120 {
		return "", "", ErrValidationFailed
	}
	for i := 0; i < len(trimmed); i++ {
		c := trimmed[i]
		if c <= 0x20 || c >= 0x7f {
			return "", "", ErrValidationFailed
		}
	}
	at := strings.IndexByte(trimmed, '@')
	if at <= 0 || at != strings.LastIndexByte(trimmed, '@') || at == len(trimmed)-1 {
		return "", "", ErrValidationFailed
	}
	local := trimmed[:at]
	dom := trimmed[at+1:]

	if len(local) < 1 || len(local) > 64 {
		return "", "", ErrValidationFailed
	}
	if strings.HasPrefix(local, ".") || strings.HasSuffix(local, ".") || strings.Contains(local, "..") {
		return "", "", ErrValidationFailed
	}
	for i := 0; i < len(local); i++ {
		c := local[i]
		if c == '+' {
			return "", "", ErrValidationFailed
		}
		ok := (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '.' || c == '_' || c == '-'
		if !ok {
			return "", "", ErrValidationFailed
		}
	}
	if strings.HasPrefix(dom, ".") || strings.HasSuffix(dom, ".") || strings.Contains(dom, "..") {
		return "", "", ErrValidationFailed
	}
	for i := 0; i < len(dom); i++ {
		c := dom[i]
		ok := (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '.' || c == '-'
		if !ok {
			return "", "", ErrValidationFailed
		}
	}

	allowed := false
	for _, a := range allowedDomains {
		if dom == strings.ToLower(strings.TrimSpace(a)) {
			allowed = true
			break
		}
	}
	if !allowed {
		return "", "", ErrEmailDomainNotAllowed
	}
	return trimmed, dom, nil
}

// ValidateOTPCode requires strictly 6 ASCII digits.
func ValidateOTPCode(raw string) (string, error) {
	s := strings.TrimSpace(raw)
	if len(s) != 6 {
		return "", ErrValidationFailed
	}
	for i := 0; i < 6; i++ {
		if s[i] < '0' || s[i] > '9' {
			return "", ErrValidationFailed
		}
	}
	return s, nil
}

// ValidateNickname checks 2..16 runes with no control characters or line breaks.
func ValidateNickname(raw string) (string, error) {
	s := strings.TrimSpace(raw)
	n := utf8.RuneCountInString(s)
	if n < 2 || n > 16 {
		return "", ErrValidationFailed
	}
	for _, r := range s {
		if unicode.IsControl(r) || r == '\n' || r == '\r' || r == '\t' {
			return "", ErrValidationFailed
		}
	}
	return s, nil
}

// ValidatePassword enforces 8..72 UTF-8 bytes (safe Argon2id bound) and non-blank content.
func ValidatePassword(raw string) error {
	if len(raw) < 8 || len(raw) > 72 {
		return ErrValidationFailed
	}
	if strings.TrimSpace(raw) == "" {
		return ErrValidationFailed
	}
	return nil
}

// ReviewInput represents validated user input for creating or editing a stall review.
type ReviewInput struct {
	TasteScore      int      `json:"tasteScore"`
	ValueScore      int      `json:"valueScore"`
	SpeedScore      int      `json:"speedScore"`
	Content         string   `json:"content"`
	SpentYuan       *float64 `json:"spentYuan,omitempty"`
	RecommendedDish string   `json:"recommendedDish,omitempty"`
	KeepImageIDs    []string `json:"keepImageIds,omitempty"`
}

func ValidateReviewInput(in *ReviewInput) error {
	if in == nil {
		return ErrValidationFailed
	}
	if in.TasteScore < 1 || in.TasteScore > 5 ||
		in.ValueScore < 1 || in.ValueScore > 5 ||
		in.SpeedScore < 1 || in.SpeedScore > 5 {
		return ErrValidationFailed
	}
	in.Content = strings.TrimSpace(in.Content)
	contentLen := utf8.RuneCountInString(in.Content)
	if contentLen < 5 || contentLen > 500 {
		return ErrValidationFailed
	}
	for _, r := range in.Content {
		if r == 0 || (unicode.IsControl(r) && r != '\n' && r != '\t' && r != '\r') {
			return ErrValidationFailed
		}
	}
	if in.SpentYuan != nil {
		v := *in.SpentYuan
		if math.IsNaN(v) || math.IsInf(v, 0) || v <= 0 || v > 500 {
			return ErrValidationFailed
		}
		rounded := math.Round(v*10) / 10
		in.SpentYuan = &rounded
	}
	in.RecommendedDish = strings.TrimSpace(in.RecommendedDish)
	if utf8.RuneCountInString(in.RecommendedDish) > 40 {
		return ErrValidationFailed
	}
	for _, r := range in.RecommendedDish {
		if unicode.IsControl(r) {
			return ErrValidationFailed
		}
	}
	return nil
}

// ValidateReportInput verifies report reason and optional note.
func ValidateReportInput(reason ReportReason, note string) (string, error) {
	if !reason.Valid() {
		return "", ErrValidationFailed
	}
	trimmed := strings.TrimSpace(note)
	if utf8.RuneCountInString(trimmed) > 200 {
		return "", ErrValidationFailed
	}
	for _, r := range trimmed {
		if r == 0 || (unicode.IsControl(r) && r != '\n' && r != '\r') {
			return "", ErrValidationFailed
		}
	}
	return trimmed, nil
}

// ValidateDeviceLabel sanitizes an optional device label shown in session metadata.
func ValidateDeviceLabel(raw string) string {
	s := strings.TrimSpace(raw)
	var b strings.Builder
	count := 0
	for _, r := range s {
		if unicode.IsControl(r) {
			continue
		}
		b.WriteRune(r)
		count++
		if count >= 48 {
			break
		}
	}
	return b.String()
}
