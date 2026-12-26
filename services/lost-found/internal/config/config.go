package config

import (
	"fmt"
	"net/netip"
	"net/url"
	"os"
	"strconv"
	"strings"
	"time"
)

const (
	DefaultListenAddr             = "127.0.0.1:8080"
	DefaultPublicBaseURL          = "https://lostfound.upcpocket.cn"
	DefaultDataDir                = "./data"
	DefaultTrustedProxyCIDRs      = "127.0.0.1/32,::1/128"
	DefaultAdminUsername          = "admin"
	DefaultAdminSessionIdleTTL    = 2 * time.Hour
	DefaultAdminSessionMaxTTL     = 12 * time.Hour
	DefaultRetentionDays          = 7
	DefaultMaxImagesPerPost       = 3
	DefaultMaxImageUploadBytes    = 5 * 1024 * 1024
	DefaultMaxRequestBodyBytes    = 18 * 1024 * 1024
	DefaultMaxImageEdgePx         = 6000
	DefaultMaxImagePixels         = 25_000_000
	DefaultFullImageMaxEdgePx     = 1440
	DefaultThumbImageMaxEdgePx    = 360
	DefaultMaxConcurrentDecodes   = 2
	DefaultDiskQuotaBytes         = int64(4) * 1024 * 1024 * 1024
	DefaultCleanupInterval        = 15 * time.Minute
	DefaultModerationProvider     = "noop"
	DefaultImageModDailyCap       = 200
	DefaultImageModMonthlyCap     = 3000
	DefaultWebhookCooldown        = 10 * time.Minute
	DefaultPoWChallengeTTL        = 120 * time.Second
	DefaultDefaultPoWDifficulty   = 16
	DefaultReportFoldThreshold    = 3
	DefaultMaxPostsPerHourGlobal  = 60
	DefaultRejectedRetentionHours = 24
	DefaultAuditRetentionDays     = 30
)

// Config holds runtime settings loaded from environment variables.
type Config struct {
	ListenAddr            string
	PublicBaseURL         string
	DataDir               string
	TrustedProxies        []netip.Prefix
	IPHashSecret          string
	PoWSigningSecret      string
	AdminUsername          string
	AdminPasswordHash      string
	AdminHubSecret         string
	DisableLocalAdminLogin bool
	AdminCookieSecure      bool
	AdminSessionIdleTTL   time.Duration
	AdminSessionMaxTTL    time.Duration
	RetentionDays         int
	MaxImagesPerPost      int
	MaxImageUploadBytes   int64
	MaxRequestBodyBytes   int64
	MaxImageEdgePx        int
	MaxImagePixels        int
	FullImageMaxEdgePx    int
	ThumbImageMaxEdgePx   int
	MaxConcurrentDecodes  int
	DiskQuotaBytes        int64
	CleanupInterval       time.Duration
	ModerationProvider    string
	ImageModDailyCap      int
	ImageModMonthlyCap    int
	TencentSecretID       string
	TencentSecretKey      string
	TencentRegion         string
	TencentIMSEndpoint    string
	TencentIMSBizType     string
	AliyunAccessKeyID     string
	AliyunAccessKeySecret string
	AliyunGreenEndpoint   string
	WebhookURL            string
	WebhookFormat         string
	WebhookCooldown       time.Duration
	AllowInsecureWebhook  bool
}

// Load reads and validates all configuration strictly (fail-closed on missing secrets).
func Load() (Config, error) {
	return LoadFromLookup(os.LookupEnv)
}

// LoadFromLookup is exported for deterministic unit testing.
func LoadFromLookup(lookup func(string) (string, bool)) (Config, error) {
	get := func(key, fallback string) string {
		if v, ok := lookup(key); ok {
			trimmed := strings.TrimSpace(v)
			if trimmed != "" {
				return trimmed
			}
		}
		return fallback
	}

	getInt := func(key string, fallback int, minVal, maxVal int) (int, error) {
		raw := get(key, "")
		if raw == "" {
			return fallback, nil
		}
		n, err := strconv.Atoi(raw)
		if err != nil || n < minVal || n > maxVal {
			return 0, fmt.Errorf("invalid %s: must be integer in [%d, %d]", key, minVal, maxVal)
		}
		return n, nil
	}

	getInt64 := func(key string, fallback int64, minVal, maxVal int64) (int64, error) {
		raw := get(key, "")
		if raw == "" {
			return fallback, nil
		}
		n, err := strconv.ParseInt(raw, 10, 64)
		if err != nil || n < minVal || n > maxVal {
			return 0, fmt.Errorf("invalid %s: must be integer in [%d, %d]", key, minVal, maxVal)
		}
		return n, nil
	}

	getBool := func(key string, fallback bool) (bool, error) {
		raw := get(key, "")
		if raw == "" {
			return fallback, nil
		}
		b, err := strconv.ParseBool(raw)
		if err != nil {
			return false, fmt.Errorf("invalid %s: must be boolean", key)
		}
		return b, nil
	}

	getDuration := func(key string, fallback, minVal, maxVal time.Duration) (time.Duration, error) {
		raw := get(key, "")
		if raw == "" {
			return fallback, nil
		}
		d, err := time.ParseDuration(raw)
		if err != nil || d < minVal || d > maxVal {
			return 0, fmt.Errorf("invalid %s: must be duration in [%s, %s]", key, minVal, maxVal)
		}
		return d, nil
	}

	ipSecret := get("IP_HASH_SECRET", "")
	if len(ipSecret) < 32 {
		return Config{}, fmt.Errorf("IP_HASH_SECRET is required and must be at least 32 characters")
	}
	powSecret := get("POW_SIGNING_SECRET", "")
	if len(powSecret) < 32 {
		return Config{}, fmt.Errorf("POW_SIGNING_SECRET is required and must be at least 32 characters")
	}
	adminLocalLoginEnabled, err := getBool("ADMIN_LOCAL_LOGIN_ENABLED", true)
	if err != nil {
		return Config{}, err
	}
	adminHubSecret := get("ADMIN_HUB_SECRET", "")
	if adminHubSecret != "" && len(adminHubSecret) < 32 {
		return Config{}, fmt.Errorf("ADMIN_HUB_SECRET must be at least 32 characters when set")
	}
	if !adminLocalLoginEnabled && len(adminHubSecret) < 32 {
		return Config{}, fmt.Errorf("ADMIN_HUB_SECRET (>=32 chars) is required when ADMIN_LOCAL_LOGIN_ENABLED=false")
	}
	adminHash := get("ADMIN_PASSWORD_HASH", "")
	if adminLocalLoginEnabled && !strings.HasPrefix(adminHash, "$argon2id$") {
		return Config{}, fmt.Errorf("ADMIN_PASSWORD_HASH is required and must use $argon2id$ PHC format")
	}
	if !adminLocalLoginEnabled && adminHash != "" && !strings.HasPrefix(adminHash, "$argon2id$") {
		return Config{}, fmt.Errorf("ADMIN_PASSWORD_HASH must use $argon2id$ PHC format when set")
	}

	trustedRaw := get("TRUSTED_PROXY_CIDRS", DefaultTrustedProxyCIDRs)
	proxies, err := parseCIDRs(trustedRaw)
	if err != nil {
		return Config{}, fmt.Errorf("invalid TRUSTED_PROXY_CIDRS: %w", err)
	}

	adminCookieSecure, err := getBool("ADMIN_COOKIE_SECURE", true)
	if err != nil {
		return Config{}, err
	}
	idleTTL, err := getDuration("ADMIN_SESSION_IDLE_TTL", DefaultAdminSessionIdleTTL, time.Minute, 24*time.Hour)
	if err != nil {
		return Config{}, err
	}
	maxTTL, err := getDuration("ADMIN_SESSION_MAX_TTL", DefaultAdminSessionMaxTTL, idleTTL, 72*time.Hour)
	if err != nil {
		return Config{}, err
	}
	retentionDays, err := getInt("RETENTION_DAYS", DefaultRetentionDays, 1, 30)
	if err != nil {
		return Config{}, err
	}
	maxImages, err := getInt("MAX_IMAGES_PER_POST", DefaultMaxImagesPerPost, 0, 6)
	if err != nil {
		return Config{}, err
	}
	maxImgBytes, err := getInt64("MAX_IMAGE_UPLOAD_BYTES", DefaultMaxImageUploadBytes, 64*1024, 15*1024*1024)
	if err != nil {
		return Config{}, err
	}
	maxReqBytes, err := getInt64("MAX_REQUEST_BODY_BYTES", DefaultMaxRequestBodyBytes, 1024*1024, 32*1024*1024)
	if err != nil {
		return Config{}, err
	}
	maxEdgePx, err := getInt("MAX_IMAGE_EDGE_PX", DefaultMaxImageEdgePx, 512, 12000)
	if err != nil {
		return Config{}, err
	}
	maxPixels, err := getInt("MAX_IMAGE_PIXELS", DefaultMaxImagePixels, 250_000, 64_000_000)
	if err != nil {
		return Config{}, err
	}
	fullEdge, err := getInt("FULL_IMAGE_MAX_EDGE_PX", DefaultFullImageMaxEdgePx, 320, 2560)
	if err != nil {
		return Config{}, err
	}
	thumbEdge, err := getInt("THUMB_IMAGE_MAX_EDGE_PX", DefaultThumbImageMaxEdgePx, 120, 1024)
	if err != nil {
		return Config{}, err
	}
	maxDecodes, err := getInt("MAX_CONCURRENT_IMAGE_DECODES", DefaultMaxConcurrentDecodes, 1, 8)
	if err != nil {
		return Config{}, err
	}
	diskQuota, err := getInt64("DISK_QUOTA_BYTES", DefaultDiskQuotaBytes, 10*1024*1024, 100*1024*1024*1024)
	if err != nil {
		return Config{}, err
	}
	cleanupInterval, err := getDuration("CLEANUP_INTERVAL", DefaultCleanupInterval, time.Minute, 24*time.Hour)
	if err != nil {
		return Config{}, err
	}
	dailyCap, err := getInt("IMAGE_MOD_DAILY_CAP", DefaultImageModDailyCap, 0, 100_000)
	if err != nil {
		return Config{}, err
	}
	monthlyCap, err := getInt("IMAGE_MOD_MONTHLY_CAP", DefaultImageModMonthlyCap, 0, 1_000_000)
	if err != nil {
		return Config{}, err
	}
	webhookCooldown, err := getDuration("WEBHOOK_COOLDOWN", DefaultWebhookCooldown, 0, 6*time.Hour)
	if err != nil {
		return Config{}, err
	}
	allowInsecureWebhook, err := getBool("ALLOW_INSECURE_WEBHOOK", false)
	if err != nil {
		return Config{}, err
	}

	provider := strings.ToLower(get("IMAGE_MODERATION_PROVIDER", DefaultModerationProvider))
	switch provider {
	case "noop", "aliyun_green", "tencent_ims":
	default:
		return Config{}, fmt.Errorf("invalid IMAGE_MODERATION_PROVIDER: %s (expected noop, aliyun_green, or tencent_ims)", provider)
	}

	webhookURL := get("WEBHOOK_URL", "")
	if webhookURL != "" {
		parsed, err := url.Parse(webhookURL)
		if err != nil || parsed.Host == "" {
			return Config{}, fmt.Errorf("invalid WEBHOOK_URL")
		}
		if parsed.Scheme != "https" && !(allowInsecureWebhook && parsed.Scheme == "http") {
			return Config{}, fmt.Errorf("WEBHOOK_URL must use https://")
		}
	}

	webhookFormat := strings.ToLower(get("WEBHOOK_FORMAT", "generic"))
	switch webhookFormat {
	case "generic", "feishu", "dingtalk", "bark":
	default:
		return Config{}, fmt.Errorf("invalid WEBHOOK_FORMAT: %s", webhookFormat)
	}

	publicBase := strings.TrimRight(get("PUBLIC_BASE_URL", DefaultPublicBaseURL), "/")

	return Config{
		ListenAddr:            get("LISTEN_ADDR", DefaultListenAddr),
		PublicBaseURL:         publicBase,
		DataDir:               get("DATA_DIR", DefaultDataDir),
		TrustedProxies:        proxies,
		IPHashSecret:          ipSecret,
		PoWSigningSecret:      powSecret,
		AdminUsername:          get("ADMIN_USERNAME", DefaultAdminUsername),
		AdminPasswordHash:      adminHash,
		AdminHubSecret:         adminHubSecret,
		DisableLocalAdminLogin: !adminLocalLoginEnabled,
		AdminCookieSecure:      adminCookieSecure,
		AdminSessionIdleTTL:   idleTTL,
		AdminSessionMaxTTL:    maxTTL,
		RetentionDays:         retentionDays,
		MaxImagesPerPost:      maxImages,
		MaxImageUploadBytes:   maxImgBytes,
		MaxRequestBodyBytes:   maxReqBytes,
		MaxImageEdgePx:        maxEdgePx,
		MaxImagePixels:        maxPixels,
		FullImageMaxEdgePx:    fullEdge,
		ThumbImageMaxEdgePx:   thumbEdge,
		MaxConcurrentDecodes:  maxDecodes,
		DiskQuotaBytes:        diskQuota,
		CleanupInterval:       cleanupInterval,
		ModerationProvider:    provider,
		ImageModDailyCap:      dailyCap,
		ImageModMonthlyCap:    monthlyCap,
		TencentSecretID:       get("TENCENT_SECRET_ID", ""),
		TencentSecretKey:      get("TENCENT_SECRET_KEY", ""),
		TencentRegion:         get("TENCENT_REGION", "ap-guangzhou"),
		TencentIMSEndpoint:    get("TENCENT_IMS_ENDPOINT", "ims.tencentcloudapi.com"),
		TencentIMSBizType:     get("TENCENT_IMS_BIZ_TYPE", ""),
		AliyunAccessKeyID:     get("ALIYUN_ACCESS_KEY_ID", ""),
		AliyunAccessKeySecret: get("ALIYUN_ACCESS_KEY_SECRET", ""),
		AliyunGreenEndpoint:   get("ALIYUN_GREEN_ENDPOINT", "green-cip.cn-shanghai.aliyuncs.com"),
		WebhookURL:            webhookURL,
		WebhookFormat:         webhookFormat,
		WebhookCooldown:       webhookCooldown,
		AllowInsecureWebhook:  allowInsecureWebhook,
	}, nil
}

func parseCIDRs(raw string) ([]netip.Prefix, error) {
	if strings.TrimSpace(raw) == "" {
		return nil, nil
	}
	parts := strings.Split(raw, ",")
	out := make([]netip.Prefix, 0, len(parts))
	for _, p := range parts {
		trimmed := strings.TrimSpace(p)
		if trimmed == "" {
			continue
		}
		prefix, err := netip.ParsePrefix(trimmed)
		if err != nil {
			return nil, fmt.Errorf("%q: %w", trimmed, err)
		}
		out = append(out, prefix)
	}
	return out, nil
}
