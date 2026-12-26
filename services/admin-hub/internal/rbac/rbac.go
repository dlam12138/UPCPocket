package rbac

import (
	"strings"

	"github.com/dlam12138/UPCPocket/services/admin-hub/internal/config"
	"github.com/dlam12138/UPCPocket/services/common/hubcontract"
)

// EffectiveScope returns the module permission level for a user.
// SUPER_ADMIN implicitly receives MODULE_ADMIN on every registered module.
func EffectiveScope(globalRole string, grants map[string]string, moduleID string) string {
	if globalRole == hubcontract.RoleSuperAdmin {
		return hubcontract.ScopeModuleAdmin
	}
	scope := grants[moduleID]
	if hubcontract.ValidGrantScope(scope) {
		return scope
	}
	return hubcontract.ScopeNone
}

// ValidateSubpath rejects path traversal, backslashes, null bytes, and double slashes.
func ValidateSubpath(subpath string) (string, bool) {
	if !strings.HasPrefix(subpath, "/") {
		subpath = "/" + subpath
	}
	if strings.Contains(subpath, "\\") ||
		strings.ContainsRune(subpath, 0) ||
		strings.Contains(subpath, "..") ||
		strings.Contains(subpath, "//") {
		return "", false
	}
	return subpath, true
}

// AuthorizeModuleRoute checks the route against the module's declarative policy table.
// Unmatched routes are denied by default (fail-closed).
func AuthorizeModuleRoute(mod config.ModuleConfig, method, subpath, grantedScope string) (requiredScope string, allowed bool) {
	clean, ok := ValidateSubpath(subpath)
	if !ok {
		return "", false
	}
	upperMethod := strings.ToUpper(strings.TrimSpace(method))
	matched := false
	bestLen := -1
	bestExact := false
	for _, p := range mod.Policies {
		if p.Method != upperMethod {
			continue
		}
		if p.Exact {
			if clean == p.PathPrefix {
				if !bestExact || len(p.PathPrefix) > bestLen {
					matched = true
					bestExact = true
					bestLen = len(p.PathPrefix)
					requiredScope = p.Scope
				}
			}
			continue
		}
		if strings.HasPrefix(clean, p.PathPrefix) && !bestExact && len(p.PathPrefix) > bestLen {
			matched = true
			bestLen = len(p.PathPrefix)
			requiredScope = p.Scope
		}
	}
	if !matched {
		return "", false
	}
	return requiredScope, hubcontract.ScopeAllows(grantedScope, requiredScope)
}
