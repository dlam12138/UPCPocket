package config

import (
	"strings"
	"testing"
)

func baseEnv() map[string]string {
	return map[string]string{
		"IP_HASH_SECRET":      strings.Repeat("a", 32),
		"EMAIL_HASH_SECRET":   strings.Repeat("b", 32),
		"OTP_HASH_SECRET":     strings.Repeat("c", 32),
		"POW_SIGNING_SECRET":  strings.Repeat("d", 32),
		"ADMIN_PASSWORD_HASH": "$argon2id$v=19$m=65536,t=3,p=1$c2FsdHNhbHRzYWx0$aGFzaGhhc2hoYXNoaGFzaGhhc2hoYXNoaGFzaGhhc2g",
	}
}

func TestLoadFromLookupDefaults(t *testing.T) {
	env := baseEnv()
	cfg, err := LoadFromLookup(func(k string) string { return env[k] })
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if cfg.ListenAddr != DefaultListenAddr {
		t.Fatalf("listen = %q, want %q", cfg.ListenAddr, DefaultListenAddr)
	}
	if cfg.SMTPDailyCap != 300 {
		t.Fatalf("smtp daily cap = %d, want 300", cfg.SMTPDailyCap)
	}
	if cfg.CatalogDiskQuota != 256*1024*1024 {
		t.Fatalf("catalog quota = %d", cfg.CatalogDiskQuota)
	}
	if cfg.ReviewDiskQuota != 4*1024*1024*1024 {
		t.Fatalf("review quota = %d", cfg.ReviewDiskQuota)
	}
}

func TestLoadFromLookupRejectsMissingOrWeakConfig(t *testing.T) {
	for _, secretKey := range []string{"IP_HASH_SECRET", "EMAIL_HASH_SECRET", "OTP_HASH_SECRET", "POW_SIGNING_SECRET"} {
		env := baseEnv()
		env[secretKey] = "too-short"
		if _, err := LoadFromLookup(func(k string) string { return env[k] }); err == nil {
			t.Fatalf("expected error for short %s", secretKey)
		}
	}

	env := baseEnv()
	env["MAILER_PROVIDER"] = "smtp"
	env["SMTP_HOST"] = "smtp.example.com"
	env["SMTP_FROM"] = "noreply@upcpocket.cn"
	env["SMTP_TLS_MODE"] = "none"
	if _, err := LoadFromLookup(func(k string) string { return env[k] }); err == nil {
		t.Fatal("expected error for plaintext SMTP_TLS_MODE=none")
	}

	env["SMTP_TLS_MODE"] = "starttls"
	env["SMTP_PORT"] = "587"
	if _, err := LoadFromLookup(func(k string) string { return env[k] }); err != nil {
		t.Fatalf("expected valid starttls smtp config, got %v", err)
	}

	// Unified community auth validation: purge URL requires secret and loopback http://.
	env = baseEnv()
	env["COMMUNITY_PURGE_URLS"] = "http://127.0.0.1:8082/internal/users/{id}/purge"
	if _, err := LoadFromLookup(func(k string) string { return env[k] }); err == nil {
		t.Fatal("expected error when COMMUNITY_PURGE_URLS set without COMMUNITY_AUTH_SECRET")
	}
	env["COMMUNITY_AUTH_SECRET"] = strings.Repeat("e", 32)
	cfg, err := LoadFromLookup(func(k string) string { return env[k] })
	if err != nil {
		t.Fatalf("expected valid loopback COMMUNITY_PURGE_URLS, got %v", err)
	}
	if len(cfg.CommunityRevokeURLs) != 1 || cfg.CommunityRevokeURLs[0] != "http://127.0.0.1:8082/internal/auth/v1/revoke" {
		t.Fatalf("expected auto-derived CommunityRevokeURLs, got %v", cfg.CommunityRevokeURLs)
	}
	env["COMMUNITY_REVOKE_URLS"] = "http://127.0.0.1:8082/internal/auth/v1/revoke"
	if cfg, err := LoadFromLookup(func(k string) string { return env[k] }); err != nil || len(cfg.CommunityRevokeURLs) != 1 {
		t.Fatalf("expected explicit valid COMMUNITY_REVOKE_URLS, got cfg=%v err=%v", cfg.CommunityRevokeURLs, err)
	}
	for _, invalidRevoke := range []string{
		"http://10.0.0.5:8082/internal/auth/v1/revoke",
		"http://127.0.0.1:8082/internal/wrong",
	} {
		env["COMMUNITY_REVOKE_URLS"] = invalidRevoke
		if _, err := LoadFromLookup(func(k string) string { return env[k] }); err == nil {
			t.Fatalf("accepted invalid COMMUNITY_REVOKE_URLS %q", invalidRevoke)
		}
	}
	delete(env, "COMMUNITY_REVOKE_URLS")
	delete(env, "COMMUNITY_AUTH_SECRET")
	env["COMMUNITY_REVOKE_URLS"] = "http://127.0.0.1:8082/internal/auth/v1/revoke"
	if _, err := LoadFromLookup(func(k string) string { return env[k] }); err == nil {
		t.Fatal("expected error when COMMUNITY_REVOKE_URLS set without COMMUNITY_AUTH_SECRET")
	}
	delete(env, "COMMUNITY_REVOKE_URLS")
	env["COMMUNITY_AUTH_SECRET"] = strings.Repeat("e", 32)
	for _, invalid := range []string{"", "http://127.0.0.1:8082/health", "http://127.0.0.1:8082/internal/users/fixed/purge"} {
		env["COMMUNITY_PURGE_URLS"] = invalid
		if _, err := LoadFromLookup(func(k string) string { return env[k] }); err == nil {
			t.Fatalf("accepted invalid purge template %q", invalid)
		}
	}
	env["COMMUNITY_PURGE_URLS"] = "http://10.0.0.5:8082/internal/users/{id}/purge"
	if _, err := LoadFromLookup(func(k string) string { return env[k] }); err == nil {
		t.Fatal("expected error for non-loopback COMMUNITY_PURGE_URLS")
	}

	env["WEBHOOK_URL"] = "http://insecure.example.com/hook"
	if _, err := LoadFromLookup(func(k string) string { return env[k] }); err == nil {
		t.Fatal("expected error for http webhook URL")
	}
}
