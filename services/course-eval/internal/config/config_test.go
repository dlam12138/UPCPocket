package config

import (
	"strings"
	"testing"
)

func baseEnv() map[string]string {
	return map[string]string{
		"IP_HASH_SECRET":        strings.Repeat("a", 32),
		"ADMIN_HUB_SECRET":      strings.Repeat("b", 32),
		"COMMUNITY_AUTH_SECRET": strings.Repeat("c", 32),
		"AUTH_INTROSPECT_URL":   "http://127.0.0.1:8081/internal/auth/v1/introspect",
	}
}

func TestLoadFromLookupDefaultsAndGuards(t *testing.T) {
	env := baseEnv()
	cfg, err := LoadFromLookup(func(k string) string { return env[k] })
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if cfg.ListenAddr != DefaultListenAddr || cfg.PublicBaseURL != DefaultPublicBaseURL {
		t.Fatalf("unexpected defaults: %+v", cfg)
	}

	// Reused hub and community auth secrets must fail.
	env["COMMUNITY_AUTH_SECRET"] = env["ADMIN_HUB_SECRET"]
	if _, err := LoadFromLookup(func(k string) string { return env[k] }); err == nil {
		t.Fatal("expected error for identical secrets")
	}

	// Non-loopback introspect URL must fail.
	env = baseEnv()
	env["AUTH_INTROSPECT_URL"] = "http://192.168.1.5:8081/internal/auth/v1/introspect"
	if _, err := LoadFromLookup(func(k string) string { return env[k] }); err == nil {
		t.Fatal("expected error for non-loopback AUTH_INTROSPECT_URL")
	}

	// Cache TTL > 60s must fail.
	env = baseEnv()
	env["AUTH_CACHE_TTL"] = "2m"
	if _, err := LoadFromLookup(func(k string) string { return env[k] }); err == nil {
		t.Fatal("expected error for excessive AUTH_CACHE_TTL")
	}
}
