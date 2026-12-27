package config

import (
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func TestLoadModulesValidatesLoopbackAndIndependentSecrets(t *testing.T) {
	dir := t.TempDir()
	path := filepath.Join(dir, "modules.json")
	raw := `{
		"modules": [
			{
				"id": "lost-found",
				"name": "失物招领",
				"description": "失物招领审核",
				"baseUrl": "http://127.0.0.1:8080",
				"secretEnv": "HUB_SECRET_LF",
				"summaryPath": "/admin/api/v1/hub-summary",
				"panelPath": "/admin/hub-panel.js",
				"policies": [{"method": "GET", "pathPrefix": "/overview", "exact": true, "scope": "VIEWER"}]
			},
			{
				"id": "dining",
				"name": "食堂评价",
				"description": "食堂评价与目录",
				"baseUrl": "http://[::1]:8081",
				"secretEnv": "HUB_SECRET_DINING",
				"summaryPath": "/admin/api/v1/hub-summary",
				"panelPath": "/admin/hub-panel.js",
				"policies": [{"method": "GET", "pathPrefix": "/overview", "exact": true, "scope": "VIEWER"}]
			}
		]
	}`
	if err := os.WriteFile(path, []byte(raw), 0o600); err != nil {
		t.Fatal(err)
	}
	env := map[string]string{
		"HUB_SECRET_LF":     strings.Repeat("a", 32),
		"HUB_SECRET_DINING": strings.Repeat("b", 32),
	}
	mods, err := LoadModules(path, func(k string) (string, bool) { v, ok := env[k]; return v, ok })
	if err != nil {
		t.Fatalf("expected valid modules, got %v", err)
	}
	if len(mods) != 2 || mods[0].APIPrefix != "/admin/api/v1" {
		t.Fatalf("unexpected modules: %+v", mods)
	}

	// Reusing identical secret must fail closed
	env["HUB_SECRET_DINING"] = env["HUB_SECRET_LF"]
	if _, err := LoadModules(path, func(k string) (string, bool) { v, ok := env[k]; return v, ok }); err == nil {
		t.Fatal("expected error for reused secret")
	}

	// Non-loopback baseUrl must fail closed
	badPath := filepath.Join(dir, "bad.json")
	bad := strings.ReplaceAll(raw, "127.0.0.1:8080", "10.0.0.5:8080")
	_ = os.WriteFile(badPath, []byte(bad), 0o600)
	env["HUB_SECRET_DINING"] = strings.Repeat("b", 32)
	if _, err := LoadModules(badPath, func(k string) (string, bool) { v, ok := env[k]; return v, ok }); err == nil {
		t.Fatal("expected error for non-loopback upstream")
	}
}

func TestExampleModulesJSONIncludesCourseEvalRBAC(t *testing.T) {
	examplePath := filepath.Join("..", "..", "deploy", "modules.json.example")
	env := map[string]string{
		"HUB_SECRET_LOST_FOUND":  strings.Repeat("1", 32),
		"HUB_SECRET_DINING":      strings.Repeat("2", 32),
		"HUB_SECRET_COURSE_EVAL": strings.Repeat("3", 32),
	}
	mods, err := LoadModules(examplePath, func(k string) (string, bool) { v, ok := env[k]; return v, ok })
	if err != nil {
		t.Fatalf("load modules.json.example failed: %v", err)
	}
	var ce *ModuleConfig
	for i := range mods {
		if mods[i].ID == "course-eval" {
			ce = &mods[i]
			break
		}
	}
	if ce == nil {
		t.Fatalf("course-eval missing from modules.json.example")
	}
	want := map[string]string{
		"GET /overview":       "VIEWER",
		"GET /reviews":        "VIEWER",
		"GET /governance":     "VIEWER",
		"GET /corrections":    "VIEWER",
		"GET /import-batches": "VIEWER",
		"GET /blocked-words":  "VIEWER",
		"GET /bans":           "VIEWER",
		"GET /settings":       "VIEWER",
		"GET /audit-logs":     "VIEWER",
		"POST /reviews/":      "MODERATOR",
		"POST /governance/":   "MODERATOR",
		"POST /blocked-words": "MODERATOR",
		"DELETE /blocked-words/": "MODERATOR",
		"POST /bans":          "MODERATOR",
		"DELETE /bans/":       "MODERATOR",
		"PUT /settings":       "MODULE_ADMIN",
	}
	got := make(map[string]string, len(ce.Policies))
	for _, p := range ce.Policies {
		got[p.Method+" "+p.PathPrefix] = p.Scope
	}
	for k, scope := range want {
		if got[k] != scope {
			t.Fatalf("policy %s = %q, want %q", k, got[k], scope)
		}
	}
}
