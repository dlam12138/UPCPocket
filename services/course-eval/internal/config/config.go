package config

import (
	"errors"
	"fmt"
	"net/netip"
	"net/url"
	"os"
	"strconv"
	"strings"
	"time"
)

const (
	DefaultListenAddr             = "127.0.0.1:8082"
	DefaultPublicBaseURL          = "https://eval.upcpocket.cn"
	DefaultDataDir                = "./data"
	DefaultAuthCacheTTL           = 15 * time.Second
	DefaultAuthTimeout            = 5 * time.Second
	DefaultMinIndependentReviews  = 5
	DefaultReportFoldThreshold    = 3
	DefaultCommentMaxLength       = 500
	DefaultReviewRateSeconds      = 60
	DefaultReviewDailyLimit       = 10
	DefaultOfferingBurstWindowMin = 60
	DefaultOfferingBurstUsers     = 5
	DefaultWebhookCooldown        = 10 * time.Minute
	minSecretLen                  = 32
)

type Config struct {
	AppEnv            string
	ListenAddr        string
	PublicBaseURL     string
	DataDir           string
	TrustedProxyCIDRs []netip.Prefix

	IPHashSecret        string
	AdminHubSecret      string
	CommunityAuthSecret string

	AuthIntrospectURL string
	AuthCacheTTL      time.Duration
	AuthTimeout       time.Duration

	WebhookURL      string
	WebhookFormat   string
	WebhookCooldown time.Duration
}

func LoadFromEnv() (Config, error) {
	return LoadFromLookup(os.Getenv)
}

func LoadFromLookup(lookup func(string) string) (Config, error) {
	get := func(key, fallback string) string {
		if v := strings.TrimSpace(lookup(key)); v != "" {
			return v
		}
		return fallback
	}

	appEnv := strings.ToLower(get("APP_ENV", "production"))
	if appEnv != "production" && appEnv != "development" && appEnv != "test" {
		return Config{}, fmt.Errorf("invalid APP_ENV: %s", appEnv)
	}

	cfg := Config{
		AppEnv:              appEnv,
		ListenAddr:          get("LISTEN_ADDR", DefaultListenAddr),
		PublicBaseURL:       strings.TrimRight(get("PUBLIC_BASE_URL", DefaultPublicBaseURL), "/"),
		DataDir:             get("DATA_DIR", DefaultDataDir),
		IPHashSecret:        get("IP_HASH_SECRET", ""),
		AdminHubSecret:      get("ADMIN_HUB_SECRET", ""),
		CommunityAuthSecret: get("COMMUNITY_AUTH_SECRET", ""),
		AuthIntrospectURL:   get("AUTH_INTROSPECT_URL", ""),
		AuthCacheTTL:        DefaultAuthCacheTTL,
		AuthTimeout:         DefaultAuthTimeout,
		WebhookURL:          get("WEBHOOK_URL", ""),
		WebhookFormat:       strings.ToLower(get("WEBHOOK_FORMAT", "generic")),
		WebhookCooldown:     DefaultWebhookCooldown,
	}

	if err := validateSecret("IP_HASH_SECRET", cfg.IPHashSecret); err != nil {
		return Config{}, err
	}
	if err := validateSecret("ADMIN_HUB_SECRET", cfg.AdminHubSecret); err != nil {
		return Config{}, err
	}
	if err := validateSecret("COMMUNITY_AUTH_SECRET", cfg.CommunityAuthSecret); err != nil {
		return Config{}, err
	}
	if cfg.AdminHubSecret == cfg.CommunityAuthSecret {
		return Config{}, errors.New("ADMIN_HUB_SECRET and COMMUNITY_AUTH_SECRET must be distinct")
	}

	u, err := url.Parse(cfg.AuthIntrospectURL)
	if err != nil || u.Scheme != "http" || u.Host == "" {
		return Config{}, errors.New("AUTH_INTROSPECT_URL must be a valid loopback http:// URL")
	}
	addr, err := netip.ParseAddr(u.Hostname())
	if err != nil || !addr.Unmap().IsLoopback() {
		return Config{}, errors.New("AUTH_INTROSPECT_URL must target loopback (127.0.0.1 or ::1)")
	}

	cidrsRaw := get("TRUSTED_PROXY_CIDRS", "127.0.0.1/32,::1/128")
	for _, part := range strings.Split(cidrsRaw, ",") {
		p := strings.TrimSpace(part)
		if p == "" {
			continue
		}
		prefix, err := netip.ParsePrefix(p)
		if err != nil {
			return Config{}, fmt.Errorf("invalid TRUSTED_PROXY_CIDRS entry %q: %w", p, err)
		}
		cfg.TrustedProxyCIDRs = append(cfg.TrustedProxyCIDRs, prefix)
	}

	if cfg.AuthCacheTTL, err = parseDuration(get("AUTH_CACHE_TTL", "15s"), "AUTH_CACHE_TTL"); err != nil {
		return Config{}, err
	}
	if cfg.AuthCacheTTL > 60*time.Second {
		return Config{}, errors.New("AUTH_CACHE_TTL must be <= 60s")
	}
	if cfg.AuthTimeout, err = parseDuration(get("AUTH_TIMEOUT", "5s"), "AUTH_TIMEOUT"); err != nil {
		return Config{}, err
	}

	if cfg.WebhookURL != "" {
		wu, err := url.Parse(cfg.WebhookURL)
		if err != nil || wu.Scheme != "https" || wu.Host == "" {
			return Config{}, errors.New("WEBHOOK_URL must be a valid https:// URL")
		}
	}
	if cfg.WebhookCooldown, err = parseDuration(get("WEBHOOK_COOLDOWN", "10m"), "WEBHOOK_COOLDOWN"); err != nil {
		return Config{}, err
	}
	switch cfg.WebhookFormat {
	case "generic", "feishu", "dingtalk", "bark":
	default:
		return Config{}, fmt.Errorf("unsupported WEBHOOK_FORMAT: %s", cfg.WebhookFormat)
	}

	_ = strconv.Itoa
	return cfg, nil
}

func validateSecret(name, value string) error {
	if len(value) < minSecretLen {
		return fmt.Errorf("%s must be set and at least %d characters", name, minSecretLen)
	}
	return nil
}

func parseDuration(raw, name string) (time.Duration, error) {
	d, err := time.ParseDuration(raw)
	if err != nil || d <= 0 {
		return 0, fmt.Errorf("invalid duration for %s", name)
	}
	return d, nil
}
