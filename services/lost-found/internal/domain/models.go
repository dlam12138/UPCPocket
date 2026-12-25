package domain

import (
	"fmt"
	"strings"
	"time"
	"unicode"
	"unicode/utf8"
)

// PostType distinguishes lost-item requests from found-item notices.
type PostType string

const (
	PostTypeLost  PostType = "LOST"
	PostTypeFound PostType = "FOUND"
)

func (t PostType) Valid() bool {
	return t == PostTypeLost || t == PostTypeFound
}

// Campus identifies the UPC campus associated with a post.
type Campus string

const (
	CampusTangdaowan Campus = "TANGDAOWAN"
	CampusGuzhenkou  Campus = "GUZHENKOU"
)

func (c Campus) Valid() bool {
	return c == CampusTangdaowan || c == CampusGuzhenkou
}

// Category classifies the item in a post.
type Category string

const (
	CategoryCampusCard     Category = "CAMPUS_CARD"
	CategoryElectronics    Category = "ELECTRONICS"
	CategoryKeys           Category = "KEYS"
	CategoryBooks          Category = "BOOKS"
	CategoryBottleUmbrella Category = "BOTTLE_UMBRELLA"
	CategoryClothingBag    Category = "CLOTHING_BAG"
	CategoryOther          Category = "OTHER"
)

var AllCategories = []Category{
	CategoryCampusCard,
	CategoryElectronics,
	CategoryKeys,
	CategoryBooks,
	CategoryBottleUmbrella,
	CategoryClothingBag,
	CategoryOther,
}

var AllCampuses = []Campus{
	CampusTangdaowan,
	CampusGuzhenkou,
}

func (c Category) Valid() bool {
	switch c {
	case CategoryCampusCard, CategoryElectronics, CategoryKeys,
		CategoryBooks, CategoryBottleUmbrella, CategoryClothingBag, CategoryOther:
		return true
	default:
		return false
	}
}

// PostStatus represents the moderation and lifecycle state of a post.
type PostStatus string

const (
	StatusPublished       PostStatus = "PUBLISHED"
	StatusPendingReview   PostStatus = "PENDING_REVIEW"
	StatusFoldedByReports PostStatus = "FOLDED_BY_REPORTS"
	StatusRejected        PostStatus = "REJECTED"
	StatusResolved        PostStatus = "RESOLVED"
	StatusRemoved         PostStatus = "REMOVED"
	// StatusExpired is a synthetic state returned by /api/v1/my-posts/status.
	StatusExpired PostStatus = "EXPIRED"
)

// ServiceMode controls global write and moderation behavior at runtime.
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

// ReportReason enumerates fixed report categories.
type ReportReason string

const (
	ReportReasonSpam          ReportReason = "SPAM"
	ReportReasonInappropriate ReportReason = "INAPPROPRIATE"
	ReportReasonScam          ReportReason = "SCAM"
	ReportReasonPrivacy       ReportReason = "PRIVACY"
	ReportReasonOther         ReportReason = "OTHER"
)

func (r ReportReason) Valid() bool {
	switch r {
	case ReportReasonSpam, ReportReasonInappropriate, ReportReasonScam,
		ReportReasonPrivacy, ReportReasonOther:
		return true
	default:
		return false
	}
}

// AdminAction enumerates moderation actions in the admin console.
type AdminAction string

const (
	AdminActionApprove AdminAction = "APPROVE"
	AdminActionReject  AdminAction = "REJECT"
	AdminActionRemove  AdminAction = "REMOVE"
	AdminActionRestore AdminAction = "RESTORE"
)

func (a AdminAction) Valid() bool {
	switch a {
	case AdminActionApprove, AdminActionReject, AdminActionRemove, AdminActionRestore:
		return true
	default:
		return false
	}
}

// WordSeverity determines how a normalized blocked-word match is handled.
type WordSeverity string

const (
	WordSeverityBlock  WordSeverity = "BLOCK"
	WordSeverityReview WordSeverity = "REVIEW"
)

func (s WordSeverity) Valid() bool {
	return s == WordSeverityBlock || s == WordSeverityReview
}

// Fixed API error codes shared between backend and client.
const (
	ErrInvalidRequest       = "INVALID_REQUEST"
	ErrValidationFailed     = "VALIDATION_FAILED"
	ErrPoWInvalid           = "POW_INVALID"
	ErrPoWExpired           = "POW_EXPIRED"
	ErrRateLimited          = "RATE_LIMITED"
	ErrSourceBanned         = "SOURCE_BANNED"
	ErrContentBlocked       = "CONTENT_BLOCKED"
	ErrImageTooLarge        = "IMAGE_TOO_LARGE"
	ErrImageInvalid         = "IMAGE_INVALID"
	ErrImageLimitExceeded   = "IMAGE_LIMIT_EXCEEDED"
	ErrStorageQuotaExceeded = "STORAGE_QUOTA_EXCEEDED"
	ErrImagesDisabled       = "IMAGES_DISABLED"
	ErrServiceReadOnly      = "SERVICE_READ_ONLY"
	ErrPostNotFound         = "POST_NOT_FOUND"
	ErrPostExpired          = "POST_EXPIRED"
	ErrInvalidManageToken   = "INVALID_MANAGE_TOKEN"
	ErrAlreadyReported      = "ALREADY_REPORTED"
	ErrUnauthorized         = "UNAUTHORIZED"
	ErrForbidden            = "FORBIDDEN"
	ErrInternalError        = "INTERNAL_ERROR"
)

// CreatePostInput holds the validated JSON payload submitted with POST /api/v1/posts.
type CreatePostInput struct {
	Type           PostType `json:"type"`
	Campus         Campus   `json:"campus"`
	Category       Category `json:"category"`
	Title          string   `json:"title"`
	Description    string   `json:"description"`
	Location       string   `json:"location"`
	Contact        string   `json:"contact"`
	PickupLocation string   `json:"pickupLocation"`
	OccurredAt     string   `json:"occurredAt"`
}

// NormalizedCreatePost is returned after validating and cleaning CreatePostInput.
type NormalizedCreatePost struct {
	Type           PostType
	Campus         Campus
	Category       Category
	Title          string
	Description    string
	Location       string
	Contact        string
	PickupLocation string
	OccurredAt     string
}

// ValidationError carries a short user-facing Chinese message.
type ValidationError struct {
	Message string
}

func (e ValidationError) Error() string {
	return e.Message
}

func containsIllegalControl(s string, allowNewline bool) bool {
	for _, r := range s {
		if r == '\n' || r == '\r' || r == '\t' {
			if !allowNewline {
				return true
			}
			continue
		}
		if unicode.IsControl(r) {
			return true
		}
	}
	return false
}

func validateText(raw, field string, minRunes, maxRunes int, allowNewline, required bool) (string, error) {
	cleaned := strings.TrimSpace(raw)
	cleaned = strings.ReplaceAll(cleaned, "\r\n", "\n")
	if cleaned == "" {
		if required {
			return "", ValidationError{Message: fmt.Sprintf("%s不能为空", field)}
		}
		return "", nil
	}
	if containsIllegalControl(cleaned, allowNewline) {
		return "", ValidationError{Message: fmt.Sprintf("%s包含不支持的控制字符", field)}
	}
	n := utf8.RuneCountInString(cleaned)
	if n < minRunes || n > maxRunes {
		return "", ValidationError{Message: fmt.Sprintf("%s长度须在 %d–%d 个字之间", field, minRunes, maxRunes)}
	}
	return cleaned, nil
}

// ValidateCreatePostInput validates all create-post fields against domain constraints.
func ValidateCreatePostInput(in CreatePostInput, now time.Time) (NormalizedCreatePost, error) {
	if !in.Type.Valid() {
		return NormalizedCreatePost{}, ValidationError{Message: "请选择寻物或招领类型"}
	}
	if !in.Campus.Valid() {
		return NormalizedCreatePost{}, ValidationError{Message: "请选择所属校区"}
	}
	if !in.Category.Valid() {
		return NormalizedCreatePost{}, ValidationError{Message: "请选择物品分类"}
	}

	title, err := validateText(in.Title, "标题", 2, 60, false, true)
	if err != nil {
		return NormalizedCreatePost{}, err
	}
	description, err := validateText(in.Description, "详细说明", 0, 400, true, false)
	if err != nil {
		return NormalizedCreatePost{}, err
	}
	locLabel := "遗失地点"
	if in.Type == PostTypeFound {
		locLabel = "拾获地点"
	}
	location, err := validateText(in.Location, locLabel, 2, 80, false, true)
	if err != nil {
		return NormalizedCreatePost{}, err
	}

	contact, err := validateText(in.Contact, "联系方式", 4, 80, false, false)
	if err != nil {
		return NormalizedCreatePost{}, err
	}

	var pickup string
	if in.Type == PostTypeFound {
		pickup, err = validateText(in.PickupLocation, "暂存/领取地点", 2, 80, false, false)
		if err != nil {
			return NormalizedCreatePost{}, err
		}
		if contact == "" && pickup == "" {
			return NormalizedCreatePost{}, ValidationError{Message: "招领时联系方式与暂存/领取地点至少填写一项"}
		}
	} else {
		if contact == "" {
			return NormalizedCreatePost{}, ValidationError{Message: "寻物时联系方式为必填项"}
		}
		pickup = ""
	}

	occurred := strings.TrimSpace(in.OccurredAt)
	if occurred != "" {
		if containsIllegalControl(occurred, false) || utf8.RuneCountInString(occurred) > 40 {
			return NormalizedCreatePost{}, ValidationError{Message: "时间格式无效"}
		}
		parsed, ok := parseOccurredAt(occurred)
		if !ok {
			return NormalizedCreatePost{}, ValidationError{Message: "时间格式无效，请使用 ISO 8601 或 YYYY-MM-DD"}
		}
		if parsed.After(now.Add(time.Hour)) {
			return NormalizedCreatePost{}, ValidationError{Message: "遗失或拾获时间不能晚于当前时间"}
		}
		if parsed.Before(now.Add(-30 * 24 * time.Hour)) {
			return NormalizedCreatePost{}, ValidationError{Message: "遗失或拾获时间不能早于 30 天前"}
		}
	}

	return NormalizedCreatePost{
		Type:           in.Type,
		Campus:         in.Campus,
		Category:       in.Category,
		Title:          title,
		Description:    description,
		Location:       location,
		Contact:        contact,
		PickupLocation: pickup,
		OccurredAt:     occurred,
	}, nil
}

func parseOccurredAt(raw string) (time.Time, bool) {
	layouts := []string{
		time.RFC3339,
		"2006-01-02T15:04:05",
		"2006-01-02T15:04",
		"2006-01-02 15:04",
		"2006-01-02",
	}
	shanghai := time.FixedZone("CST", 8*3600)
	for _, layout := range layouts {
		if layout == time.RFC3339 {
			if t, err := time.Parse(layout, raw); err == nil {
				return t, true
			}
			continue
		}
		if t, err := time.ParseInLocation(layout, raw, shanghai); err == nil {
			return t, true
		}
	}
	return time.Time{}, false
}

// ValidateReportInput validates a report submission.
func ValidateReportInput(reason ReportReason, note string) (string, error) {
	if !reason.Valid() {
		return "", ValidationError{Message: "请选择有效的举报原因"}
	}
	cleaned, err := validateText(note, "补充说明", 0, 120, true, false)
	if err != nil {
		return "", err
	}
	return cleaned, nil
}
