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
	DefaultListenAddr              = "127.0.0.1:8081"
	DefaultPublicBaseURL           = "https://dining.upcpocket.cn"
	DefaultDataDir                 = "./data"
	DefaultMaxImagesPerReview      = 3
	DefaultMaxImageUploadBytes     = 5 * 1024 * 1024
	DefaultMaxRequestBodyBytes     = 18 * 1024 * 1024
	DefaultMaxImageEdgePx          = 6000
	DefaultMaxImagePixels          = 25_000_000
	DefaultFullImageMaxEdgePx      = 1440
	DefaultThumbImageMaxEdgePx     = 360
	DefaultMaxConcurrentDecodes    = 2
	DefaultCatalogDiskQuotaBytes   = 256 * 1024 * 1024
	DefaultReviewDiskQuotaBytes    = 4 * 1024 * 1024 * 1024
	DefaultCleanupInterval         = 15 * time.Minute
	DefaultPoWDifficulty           = 16
	DefaultReportFoldThreshold     = 3
	DefaultSMTPDailyCap            = 300
	DefaultSMTPTimeout             = 15 * time.Second
	DefaultOTPTTL                  = 10 * time.Minute
	DefaultOTPMaxAttempts          = 5
	DefaultUserSessionTTL          = 720 * time.Hour // 30 days
	DefaultUserMaxSessions         = 5
	DefaultImageModDailyCap        = 200
	DefaultImageModMonthlyCap      = 3000
	DefaultAdminSessionIdleTTL     = 2 * time.Hour
	DefaultAdminSessionMaxTTL      = 12 * time.Hour
	DefaultWebhookCooldown         = 10 * time.Minute
	minSecretLen                   = 32
)

// Config holds all validated runtime settings loaded strictly from environment variables.
type Config struct {
	AppEnv            string
	ListenAddr        string
	PublicBaseURL     string
	DataDir           string
	TrustedProxyCIDRs []netip.Prefix

	IPHashSecret     string
	EmailHashSecret  string
	OTPHashSecret    string
	PoWSigningSecret string

	AdminUsername          string
	AdminPasswordHash      string
	AdminHubSecret         string
	DisableLocalAdminLogin bool
	CommunityAuthSecret    string
	CommunityPurgeURLs     []string
	CommunityRevokeURLs    []string
	AdminCookieSecure      bool
	AdminSessionIdleTTL time.Duration
	AdminSessionMaxTTL  time.Duration

	AllowedEmailDomains []string
	OTPTTL              time.Duration
	OTPMaxAttempts      int
	UserSessionTTL      time.Duration
	UserMaxSessions     int

	MailerProvider string // noop | smtp
	SMTPHost       string
	SMTPPort       int
	SMTPTLSMode    string // implicit | starttls
	SMTPUsername   string
	SMTPPassword   string
	SMTPFrom       string
	SMTPDailyCap   int
	SMTPTimeout    time.Duration

	MaxImagesPerReview   int
	MaxImageUploadBytes  int64
	MaxRequestBodyBytes  int64
	MaxImageEdgePx       int
	MaxImagePixels       int
	FullImageMaxEdgePx   int
	ThumbImageMaxEdgePx  int
	MaxConcurrentDecodes int
	CatalogDiskQuota     int64
	ReviewDiskQuota      int64
	CleanupInterval      time.Duration

	ModerationProvider  string // noop | tencent_ims | aliyun_green
	ImageModDailyCap    int
	ImageModMonthlyCap  int
	TencentSecretID     string
	TencentSecretKey    string
	TencentRegion       string
	TencentIMSEndpoint  string
	TencentIMSBizType   string
	AliyunAccessKeyID   string
	AliyunAccessKeySec  string
	AliyunGreenEndpoint string

	WebhookURL      string
	WebhookFormat   string
	WebhookCooldown time.Duration
}

// LoadFromEnv parses and validates configuration using os.Getenv.
func LoadFromEnv() (Config, error) {
	return LoadFromLookup(os.Getenv)
}

// LoadFromLookup parses and validates configuration using an injected lookup function (used in tests).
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
		AppEnv:               appEnv,
		ListenAddr:           get("LISTEN_ADDR", DefaultListenAddr),
		PublicBaseURL:        strings.TrimRight(get("PUBLIC_BASE_URL", DefaultPublicBaseURL), "/"),
		DataDir:              get("DATA_DIR", DefaultDataDir),
		IPHashSecret:         get("IP_HASH_SECRET", ""),
		EmailHashSecret:      get("EMAIL_HASH_SECRET", ""),
		OTPHashSecret:        get("OTP_HASH_SECRET", ""),
		PoWSigningSecret:     get("POW_SIGNING_SECRET", ""),
		AdminUsername:        get("ADMIN_USERNAME", "admin"),
		AdminPasswordHash:    get("ADMIN_PASSWORD_HASH", ""),
		AdminHubSecret:       get("ADMIN_HUB_SECRET", ""),
		CommunityAuthSecret:  get("COMMUNITY_AUTH_SECRET", ""),
		AdminCookieSecure:    true,
		AdminSessionIdleTTL:  DefaultAdminSessionIdleTTL,
		AdminSessionMaxTTL:   DefaultAdminSessionMaxTTL,
		OTPTTL:               DefaultOTPTTL,
		OTPMaxAttempts:       DefaultOTPMaxAttempts,
		UserSessionTTL:       DefaultUserSessionTTL,
		UserMaxSessions:      DefaultUserMaxSessions,
		MailerProvider:       strings.ToLower(get("MAILER_PROVIDER", "noop")),
		SMTPHost:             get("SMTP_HOST", ""),
		SMTPPort:             465,
		SMTPTLSMode:          strings.ToLower(get("SMTP_TLS_MODE", "implicit")),
		SMTPUsername:         get("SMTP_USERNAME", ""),
		SMTPPassword:         lookup("SMTP_PASSWORD"),
		SMTPFrom:             get("SMTP_FROM", ""),
		SMTPDailyCap:         DefaultSMTPDailyCap,
		SMTPTimeout:          DefaultSMTPTimeout,
		MaxImagesPerReview:   DefaultMaxImagesPerReview,
		MaxImageUploadBytes:  DefaultMaxImageUploadBytes,
		MaxRequestBodyBytes:  DefaultMaxRequestBodyBytes,
		MaxImageEdgePx:       DefaultMaxImageEdgePx,
		MaxImagePixels:       DefaultMaxImagePixels,
		FullImageMaxEdgePx:   DefaultFullImageMaxEdgePx,
		ThumbImageMaxEdgePx:  DefaultThumbImageMaxEdgePx,
		MaxConcurrentDecodes: DefaultMaxConcurrentDecodes,
		CatalogDiskQuota:     DefaultCatalogDiskQuotaBytes,
		ReviewDiskQuota:      DefaultReviewDiskQuotaBytes,
		CleanupInterval:      DefaultCleanupInterval,
		ModerationProvider:   strings.ToLower(get("IMAGE_MODERATION_PROVIDER", "noop")),
		ImageModDailyCap:     DefaultImageModDailyCap,
		ImageModMonthlyCap:   DefaultImageModMonthlyCap,
		TencentSecretID:      get("TENCENT_SECRET_ID", ""),
		TencentSecretKey:     get("TENCENT_SECRET_KEY", ""),
		TencentRegion:        get("TENCENT_REGION", "ap-guangzhou"),
		TencentIMSEndpoint:   get("TENCENT_IMS_ENDPOINT", "ims.tencentcloudapi.com"),
		TencentIMSBizType:    get("TENCENT_IMS_BIZ_TYPE", ""),
		AliyunAccessKeyID:    get("ALIYUN_ACCESS_KEY_ID", ""),
		AliyunAccessKeySec:   get("ALIYUN_ACCESS_KEY_SECRET", ""),
		AliyunGreenEndpoint:  get("ALIYUN_GREEN_ENDPOINT", "green-cip.cn-shanghai.aliyuncs.com"),
		WebhookURL:           get("WEBHOOK_URL", ""),
		WebhookFormat:        strings.ToLower(get("WEBHOOK_FORMAT", "generic")),
		WebhookCooldown:      DefaultWebhookCooldown,
	}

	if err := validateSecret("IP_HASH_SECRET", cfg.IPHashSecret); err != nil {
		return Config{}, err
	}
	if err := validateSecret("EMAIL_HASH_SECRET", cfg.EmailHashSecret); err != nil {
		return Config{}, err
	}
	if err := validateSecret("OTP_HASH_SECRET", cfg.OTPHashSecret); err != nil {
		return Config{}, err
	}
	if err := validateSecret("POW_SIGNING_SECRET", cfg.PoWSigningSecret); err != nil {
		return Config{}, err
	}
	adminLocalLoginEnabled, err := parseBool(get("ADMIN_LOCAL_LOGIN_ENABLED", "true"), "ADMIN_LOCAL_LOGIN_ENABLED")
	if err != nil {
		return Config{}, err
	}
	cfg.DisableLocalAdminLogin = !adminLocalLoginEnabled
	if cfg.AdminHubSecret != "" {
		if err := validateSecret("ADMIN_HUB_SECRET", cfg.AdminHubSecret); err != nil {
			return Config{}, err
		}
	}
	if cfg.CommunityAuthSecret != "" {
		if err := validateSecret("COMMUNITY_AUTH_SECRET", cfg.CommunityAuthSecret); err != nil {
			return Config{}, err
		}
	}
	purgeRaw := get("COMMUNITY_PURGE_URLS", "")
	if purgeRaw != "" {
		for _, part := range strings.Split(purgeRaw, ",") {
			rawURL := strings.TrimSpace(part)
			if rawURL == "" {
				continue
			}
			u, parseErr := url.Parse(strings.ReplaceAll(rawURL, "{id}", "user-id"))
			if parseErr != nil || u.Scheme != "http" || u.Host == "" ||
				rawURL != "http://"+u.Host+"/internal/users/{id}/purge" || strings.Count(rawURL, "{id}") != 1 {
				return Config{}, fmt.Errorf("COMMUNITY_PURGE_URLS entry %q must be a loopback http:// URL", rawURL)
			}
			hostAddr, parseAddrErr := netip.ParseAddr(u.Hostname())
			if parseAddrErr != nil || !hostAddr.Unmap().IsLoopback() {
				return Config{}, fmt.Errorf("COMMUNITY_PURGE_URLS entry %q must target loopback (127.0.0.1 or ::1)", rawURL)
			}
			cfg.CommunityPurgeURLs = append(cfg.CommunityPurgeURLs, rawURL)
		}
		if len(cfg.CommunityPurgeURLs) > 0 && len(cfg.CommunityAuthSecret) < minSecretLen {
			return Config{}, errors.New("COMMUNITY_AUTH_SECRET (>=32 chars) is required when COMMUNITY_PURGE_URLS is set")
		}
	}
	if cfg.CommunityAuthSecret != "" && len(cfg.CommunityPurgeURLs) == 0 {
		return Config{}, errors.New("COMMUNITY_PURGE_URLS is required when COMMUNITY_AUTH_SECRET is set")
	}
	revokeRaw := get("COMMUNITY_REVOKE_URLS", "")
	if revokeRaw != "" {
		for _, part := range strings.Split(revokeRaw, ",") {
			rawURL := strings.TrimSpace(part)
			if rawURL == "" {
				continue
			}
			u, parseErr := url.Parse(rawURL)
			if parseErr != nil || u.Scheme != "http" || u.Host == "" ||
				rawURL != "http://"+u.Host+"/internal/auth/v1/revoke" {
				return Config{}, fmt.Errorf("COMMUNITY_REVOKE_URLS entry %q must be a loopback http:// URL ending with /internal/auth/v1/revoke", rawURL)
			}
			hostAddr, parseAddrErr := netip.ParseAddr(u.Hostname())
			if parseAddrErr != nil || !hostAddr.Unmap().IsLoopback() {
				return Config{}, fmt.Errorf("COMMUNITY_REVOKE_URLS entry %q must target loopback (127.0.0.1 or ::1)", rawURL)
			}
			cfg.CommunityRevokeURLs = append(cfg.CommunityRevokeURLs, rawURL)
		}
		if len(cfg.CommunityRevokeURLs) > 0 && len(cfg.CommunityAuthSecret) < minSecretLen {
			return Config{}, errors.New("COMMUNITY_AUTH_SECRET (>=32 chars) is required when COMMUNITY_REVOKE_URLS is set")
		}
	} else if len(cfg.CommunityPurgeURLs) > 0 {
		seen := make(map[string]struct{}, len(cfg.CommunityPurgeURLs))
		for _, purgeURL := range cfg.CommunityPurgeURLs {
			u, parseErr := url.Parse(strings.ReplaceAll(purgeURL, "{id}", "user-id"))
			if parseErr != nil || u.Host == "" {
				continue
			}
			derived := "http://" + u.Host + "/internal/auth/v1/revoke"
			if _, ok := seen[derived]; ok {
				continue
			}
			seen[derived] = struct{}{}
			cfg.CommunityRevokeURLs = append(cfg.CommunityRevokeURLs, derived)
		}
	}
	if cfg.DisableLocalAdminLogin && len(cfg.AdminHubSecret) < minSecretLen {
		return Config{}, errors.New("ADMIN_HUB_SECRET (>=32 chars) is required when ADMIN_LOCAL_LOGIN_ENABLED=false")
	}
	if !cfg.DisableLocalAdminLogin {
		if len(cfg.AdminUsername) < 3 || len(cfg.AdminUsername) > 64 {
			return Config{}, errors.New("ADMIN_USERNAME length must be 3..64")
		}
		if !strings.HasPrefix(cfg.AdminPasswordHash, "$argon2id$v=19$") {
			return Config{}, errors.New("ADMIN_PASSWORD_HASH must be a valid Argon2id PHC string")
		}
	} else if cfg.AdminPasswordHash != "" && !strings.HasPrefix(cfg.AdminPasswordHash, "$argon2id$v=19$") {
		return Config{}, errors.New("ADMIN_PASSWORD_HASH must be a valid Argon2id PHC string when set")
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

	domainsRaw := get("ALLOWED_EMAIL_DOMAINS", "s.upc.edu.cn,upc.edu.cn")
	for _, part := range strings.Split(domainsRaw, ",") {
		d := strings.ToLower(strings.TrimSpace(part))
		if d != "" {
			cfg.AllowedEmailDomains = append(cfg.AllowedEmailDomains, d)
		}
	}
	if len(cfg.AllowedEmailDomains) == 0 {
		return Config{}, errors.New("ALLOWED_EMAIL_DOMAINS must not be empty")
	}

	if cfg.AdminCookieSecure, err = parseBool(get("ADMIN_COOKIE_SECURE", "true"), "ADMIN_COOKIE_SECURE"); err != nil {
		return Config{}, err
	}
	if cfg.AdminSessionIdleTTL, err = parseDuration(get("ADMIN_SESSION_IDLE_TTL", "2h"), "ADMIN_SESSION_IDLE_TTL"); err != nil {
		return Config{}, err
	}
	if cfg.AdminSessionMaxTTL, err = parseDuration(get("ADMIN_SESSION_MAX_TTL", "12h"), "ADMIN_SESSION_MAX_TTL"); err != nil {
		return Config{}, err
	}
	if cfg.OTPTTL, err = parseDuration(get("OTP_TTL", "10m"), "OTP_TTL"); err != nil {
		return Config{}, err
	}
	if cfg.OTPMaxAttempts, err = parseIntRange(get("OTP_MAX_ATTEMPTS", "5"), 1, 10, "OTP_MAX_ATTEMPTS"); err != nil {
		return Config{}, err
	}
	if cfg.UserSessionTTL, err = parseDuration(get("USER_SESSION_TTL", "720h"), "USER_SESSION_TTL"); err != nil {
		return Config{}, err
	}
	if cfg.UserMaxSessions, err = parseIntRange(get("USER_MAX_SESSIONS", "5"), 1, 20, "USER_MAX_SESSIONS"); err != nil {
		return Config{}, err
	}

	switch cfg.MailerProvider {
	case "noop":
	case "smtp":
		if cfg.SMTPHost == "" || cfg.SMTPFrom == "" {
			return Config{}, errors.New("SMTP_HOST and SMTP_FROM are required when MAILER_PROVIDER=smtp")
		}
		if cfg.SMTPPort, err = parseIntRange(get("SMTP_PORT", "465"), 1, 65535, "SMTP_PORT"); err != nil {
			return Config{}, err
		}
		if cfg.SMTPTLSMode != "implicit" && cfg.SMTPTLSMode != "starttls" {
			return Config{}, fmt.Errorf("SMTP_TLS_MODE must be implicit or starttls, got %q", cfg.SMTPTLSMode)
		}
	default:
		return Config{}, fmt.Errorf("unsupported MAILER_PROVIDER: %s", cfg.MailerProvider)
	}
	if cfg.SMTPDailyCap, err = parseIntRange(get("SMTP_DAILY_CAP", strconv.Itoa(DefaultSMTPDailyCap)), 0, 100000, "SMTP_DAILY_CAP"); err != nil {
		return Config{}, err
	}
	if cfg.SMTPTimeout, err = parseDuration(get("SMTP_TIMEOUT", "15s"), "SMTP_TIMEOUT"); err != nil {
		return Config{}, err
	}

	if cfg.MaxImagesPerReview, err = parseIntRange(get("MAX_IMAGES_PER_REVIEW", "3"), 0, 9, "MAX_IMAGES_PER_REVIEW"); err != nil {
		return Config{}, err
	}
	if cfg.MaxImageUploadBytes, err = parseInt64Min(get("MAX_IMAGE_UPLOAD_BYTES", strconv.FormatInt(DefaultMaxImageUploadBytes, 10)), 1024, "MAX_IMAGE_UPLOAD_BYTES"); err != nil {
		return Config{}, err
	}
	if cfg.MaxRequestBodyBytes, err = parseInt64Min(get("MAX_REQUEST_BODY_BYTES", strconv.FormatInt(DefaultMaxRequestBodyBytes, 10)), 64*1024, "MAX_REQUEST_BODY_BYTES"); err != nil {
		return Config{}, err
	}
	if cfg.MaxImageEdgePx, err = parseIntRange(get("MAX_IMAGE_EDGE_PX", "6000"), 128, 16000, "MAX_IMAGE_EDGE_PX"); err != nil {
		return Config{}, err
	}
	if cfg.MaxImagePixels, err = parseIntRange(get("MAX_IMAGE_PIXELS", "25000000"), 10000, 100000000, "MAX_IMAGE_PIXELS"); err != nil {
		return Config{}, err
	}
	if cfg.FullImageMaxEdgePx, err = parseIntRange(get("FULL_IMAGE_MAX_EDGE_PX", "1440"), 128, 4096, "FULL_IMAGE_MAX_EDGE_PX"); err != nil {
		return Config{}, err
	}
	if cfg.ThumbImageMaxEdgePx, err = parseIntRange(get("THUMB_IMAGE_MAX_EDGE_PX", "360"), 64, 1024, "THUMB_IMAGE_MAX_EDGE_PX"); err != nil {
		return Config{}, err
	}
	if cfg.MaxConcurrentDecodes, err = parseIntRange(get("MAX_CONCURRENT_IMAGE_DECODES", "2"), 1, 8, "MAX_CONCURRENT_IMAGE_DECODES"); err != nil {
		return Config{}, err
	}
	if cfg.CatalogDiskQuota, err = parseInt64Min(get("CATALOG_DISK_QUOTA_BYTES", strconv.FormatInt(DefaultCatalogDiskQuotaBytes, 10)), 1024*1024, "CATALOG_DISK_QUOTA_BYTES"); err != nil {
		return Config{}, err
	}
	if cfg.ReviewDiskQuota, err = parseInt64Min(get("REVIEW_DISK_QUOTA_BYTES", strconv.FormatInt(DefaultReviewDiskQuotaBytes, 10)), 1024*1024, "REVIEW_DISK_QUOTA_BYTES"); err != nil {
		return Config{}, err
	}
	if cfg.CleanupInterval, err = parseDuration(get("CLEANUP_INTERVAL", "15m"), "CLEANUP_INTERVAL"); err != nil {
		return Config{}, err
	}

	switch cfg.ModerationProvider {
	case "noop", "tencent_ims", "aliyun_green":
	default:
		return Config{}, fmt.Errorf("unsupported IMAGE_MODERATION_PROVIDER: %s", cfg.ModerationProvider)
	}
	if cfg.ImageModDailyCap, err = parseIntRange(get("IMAGE_MOD_DAILY_CAP", strconv.Itoa(DefaultImageModDailyCap)), 0, 100000, "IMAGE_MOD_DAILY_CAP"); err != nil {
		return Config{}, err
	}
	if cfg.ImageModMonthlyCap, err = parseIntRange(get("IMAGE_MOD_MONTHLY_CAP", strconv.Itoa(DefaultImageModMonthlyCap)), 0, 1000000, "IMAGE_MOD_MONTHLY_CAP"); err != nil {
		return Config{}, err
	}

	if cfg.WebhookURL != "" {
		u, err := url.Parse(cfg.WebhookURL)
		if err != nil || u.Scheme != "https" || u.Host == "" {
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
	return cfg, nil
}

func validateSecret(name, value string) error {
	if len(value) < minSecretLen {
		return fmt.Errorf("%s must be set and at least %d characters", name, minSecretLen)
	}
	return nil
}

func parseBool(raw, name string) (bool, error) {
	switch strings.ToLower(strings.TrimSpace(raw)) {
	case "true", "1", "yes":
		return true, nil
	case "false", "0", "no":
		return false, nil
	default:
		return false, fmt.Errorf("invalid boolean for %s", name)
	}
}

func parseDuration(raw, name string) (time.Duration, error) {
	d, err := time.ParseDuration(raw)
	if err != nil || d <= 0 {
		return 0, fmt.Errorf("invalid duration for %s", name)
	}
	return d, nil
}

func parseIntRange(raw string, min, max int, name string) (int, error) {
	v, err := strconv.Atoi(raw)
	if err != nil || v < min || v > max {
		return 0, fmt.Errorf("%s must be an integer in [%d, %d]", name, min, max)
	}
	return v, nil
}

func parseInt64Min(raw string, min int64, name string) (int64, error) {
	v, err := strconv.ParseInt(raw, 10, 64)
	if err != nil || v < min {
		return 0, fmt.Errorf("%s must be >= %d", name, min)
	}
	return v, nil
}
