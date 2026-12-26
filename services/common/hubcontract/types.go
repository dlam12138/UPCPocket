package hubcontract

const (
	RoleSuperAdmin = "SUPER_ADMIN"
	RoleMember     = "MEMBER"

	ScopeNone        = "NONE"
	ScopeViewer      = "VIEWER"
	ScopeModerator   = "MODERATOR"
	ScopeModuleAdmin = "MODULE_ADMIN"
)

func ValidRole(role string) bool {
	return role == RoleSuperAdmin || role == RoleMember
}

func ValidScope(scope string) bool {
	switch scope {
	case ScopeNone, ScopeViewer, ScopeModerator, ScopeModuleAdmin:
		return true
	default:
		return false
	}
}

func ValidGrantScope(scope string) bool {
	switch scope {
	case ScopeViewer, ScopeModerator, ScopeModuleAdmin:
		return true
	default:
		return false
	}
}

func ScopeRank(scope string) int {
	switch scope {
	case ScopeModuleAdmin:
		return 3
	case ScopeModerator:
		return 2
	case ScopeViewer:
		return 1
	default:
		return 0
	}
}

func ScopeAllows(granted, required string) bool {
	reqRank := ScopeRank(required)
	if reqRank == 0 {
		return false
	}
	return ScopeRank(granted) >= reqRank
}

// MetricItem represents a single display metric on the unified hub overview card.
type MetricItem struct {
	Label string `json:"label"`
	Value string `json:"value"`
}

// Summary is the standard contract served by GET /admin/api/v1/hub-summary on every module.
type Summary struct {
	ModuleID          string       `json:"moduleId"`
	Healthy           bool         `json:"healthy"`
	ServiceMode       string       `json:"serviceMode"`
	PendingCount      int          `json:"pendingCount"`
	ReportedCount     int          `json:"reportedCount"`
	StorageUsedBytes  int64        `json:"storageUsedBytes"`
	StorageQuotaBytes int64        `json:"storageQuotaBytes"`
	Metrics           []MetricItem `json:"metrics"`
	ServerTime        int64        `json:"serverTime"`
}
