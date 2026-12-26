package rbac

import (
	"testing"

	"github.com/dlam12138/UPCPocket/services/admin-hub/internal/config"
	"github.com/dlam12138/UPCPocket/services/common/hubcontract"
)

func TestAuthorizeModuleRouteDefaultDenyAndPrecedence(t *testing.T) {
	mod := config.ModuleConfig{
		ID: "dining",
		Policies: []config.RoutePolicy{
			{Method: "GET", PathPrefix: "/reviews", Exact: true, Scope: hubcontract.ScopeViewer},
			{Method: "POST", PathPrefix: "/reviews/", Exact: false, Scope: hubcontract.ScopeModerator},
			{Method: "PUT", PathPrefix: "/settings", Exact: true, Scope: hubcontract.ScopeModuleAdmin},
		},
	}

	if req, ok := AuthorizeModuleRoute(mod, "GET", "/reviews", hubcontract.ScopeViewer); !ok || req != hubcontract.ScopeViewer {
		t.Fatalf("expected VIEWER allowed on GET /reviews, got req=%q ok=%v", req, ok)
	}
	if req, ok := AuthorizeModuleRoute(mod, "POST", "/reviews/123/action", hubcontract.ScopeViewer); ok || req != hubcontract.ScopeModerator {
		t.Fatalf("expected VIEWER denied on POST /reviews/123/action, got req=%q ok=%v", req, ok)
	}
	if _, ok := AuthorizeModuleRoute(mod, "POST", "/reviews/123/action", hubcontract.ScopeModerator); !ok {
		t.Fatal("expected MODERATOR allowed on POST /reviews/123/action")
	}
	if _, ok := AuthorizeModuleRoute(mod, "PUT", "/settings", hubcontract.ScopeModerator); ok {
		t.Fatal("expected MODERATOR denied on PUT /settings")
	}
	if _, ok := AuthorizeModuleRoute(mod, "PUT", "/settings", hubcontract.ScopeModuleAdmin); !ok {
		t.Fatal("expected MODULE_ADMIN allowed on PUT /settings")
	}
	// Default deny unmatched route
	if _, ok := AuthorizeModuleRoute(mod, "DELETE", "/reviews/123", hubcontract.ScopeModuleAdmin); ok {
		t.Fatal("expected unmatched route to be denied by default")
	}
	// Traversal rejected
	if _, ok := AuthorizeModuleRoute(mod, "GET", "/reviews/../settings", hubcontract.ScopeModuleAdmin); ok {
		t.Fatal("expected path traversal to be rejected")
	}
}

func TestEffectiveScope(t *testing.T) {
	grants := map[string]string{"dining": hubcontract.ScopeModerator}
	if got := EffectiveScope(hubcontract.RoleSuperAdmin, nil, "lost-found"); got != hubcontract.ScopeModuleAdmin {
		t.Fatalf("super admin must get MODULE_ADMIN, got %q", got)
	}
	if got := EffectiveScope(hubcontract.RoleMember, grants, "dining"); got != hubcontract.ScopeModerator {
		t.Fatalf("expected MODERATOR, got %q", got)
	}
	if got := EffectiveScope(hubcontract.RoleMember, grants, "lost-found"); got != hubcontract.ScopeNone {
		t.Fatalf("expected NONE on ungranted module, got %q", got)
	}
}
