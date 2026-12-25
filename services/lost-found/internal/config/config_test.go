package config

import (
	"testing"
)

func TestLoadFromLookupFailsClosed(t *testing.T) {
	empty := func(string) (string, bool) { return "", false }
	if _, err := LoadFromLookup(empty); err == nil {
		t.Fatal("expected error when secrets are missing")
	}

	valid := map[string]string{
		"IP_HASH_SECRET":      "11111111111111111111111111111111",
		"POW_SIGNING_SECRET":  "22222222222222222222222222222222",
		"ADMIN_PASSWORD_HASH": "$argon2id$v=19$m=65536,t=3,p=1$c2FsdHNhbHRzYWx0$aGFzaGhhc2hoYXNoaGFzaGhhc2hoYXNo",
	}
	cfg, err := LoadFromLookup(func(k string) (string, bool) {
		v, ok := valid[k]
		return v, ok
	})
	if err != nil {
		t.Fatalf("expected valid config, got %v", err)
	}
	if cfg.ModerationProvider != "noop" || cfg.RetentionDays != 7 || cfg.MaxImageUploadBytes != 5*1024*1024 {
		t.Fatalf("unexpected defaults: %+v", cfg)
	}

	// Plaintext HTTP webhook rejected by default.
	valid["WEBHOOK_URL"] = "http://example.com/hook"
	if _, err := LoadFromLookup(func(k string) (string, bool) {
		v, ok := valid[k]
		return v, ok
	}); err == nil {
		t.Fatal("expected http webhook to be rejected")
	}
}
