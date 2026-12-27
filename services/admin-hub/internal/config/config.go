package config

import (
	"encoding/json"
	"errors"
	"fmt"
	"net/netip"
	"net/url"
	"os"
	"regexp"
	"strconv"
	"strings"
	"time"

	"github.com/dlam12138/UPCPocket/services/common/hubcontract"
)

const (
	DefaultListenAddr         = "127.0.0.1:8090"
	DefaultPublicBaseURL      = "https://admin.upcpocket.cn"
	DefaultDataDir            = "./data"
	DefaultTrustedProxyCIDRs  = "127.0.0.1/32,::1/128"
	DefaultSessionIdleTTL     = 2 * time.Hour
	DefaultSessionMaxTTL      = 12 * time.Hour
	DefaultMaxProxyBodyBytes  = int64(20) * 1024 * 1024
	DefaultUpstreamTimeout    = 15 * time.Second
	DefaultSummaryTimeout     = 3 * time.Second
	minSecretLen              = 32
)

var (
	moduleIDPattern = regexp.MustCompile(`^[a-z0-9-]{2,32}$`)
	validMethods    = map[string]bool{
		"GET": true, "POST": true, "PUT": true, "PATCH": true, "DELETE": true, "HEAD": true,
	}
)

// RoutePolicy declares the minimum module scope needed for an upstream route.
type RoutePolicy struct {
	Method     string `json:"method"`
	PathPrefix string `json:"pathPrefix"`
	Exact      bool   `json:"exact,omitempty"`
	Scope      string `json:"scope"`
}

// ModuleConfig describes a downstream isolated Go service managed by admin-hub.
type ModuleConfig struct {
	ID          string        `json:"id"`
	Name        string        `json:"name"`
	Description string        `json:"description"`
	BaseURL     string        `json:"baseUrl"`
	SecretEnv   string        `json:"secretEnv"`
	Secret      string        `json:"-"`
	SummaryPath string        `json:"summaryPath"`
	PanelPath   string        `json:"panelPath"`
	APIPrefix   string        `json:"apiPrefix"`
	Policies    []RoutePolicy `json:"policies"`
}

type Config struct {
	ListenAddr        string
	PublicBaseURL     string
	DataDir           string
	ModulesConfigPath string
	TrustedProxies    []netip.Prefix
	IPHashSecret      string
	TOTPMasterSecret  string
	AdminCookieSecure bool
	SessionIdleTTL    time.Duration
	SessionMaxTTL     time.Duration
	MaxProxyBodyBytes int64
	UpstreamTimeout   time.Duration
	SummaryTimeout    time.Duration
	Modules           []ModuleConfig
}

func Load() (Config, error) {
	return LoadFromLookup(os.LookupEnv)
}

func LoadFromLookup(lookup func(string) (string, bool)) (Config, error) {
	get := func(key, fallback string) string {
		if v, ok := lookup(key); ok {
			if trimmed := strings.TrimSpace(v); trimmed != "" {
				return trimmed
			}
		}
		return fallback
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
	getInt64 := func(key string, fallback, minVal, maxVal int64) (int64, error) {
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

	ipSecret := get("IP_HASH_SECRET", "")
	if len(ipSecret) < minSecretLen {
		return Config{}, fmt.Errorf("IP_HASH_SECRET is required and must be at least %d characters", minSecretLen)
	}
	modulesPath := get("MODULES_CONFIG_PATH", "")
	if modulesPath == "" {
		return Config{}, errors.New("MODULES_CONFIG_PATH is required")
	}
	proxies, err := parseCIDRs(get("TRUSTED_PROXY_CIDRS", DefaultTrustedProxyCIDRs))
	if err != nil {
		return Config{}, fmt.Errorf("invalid TRUSTED_PROXY_CIDRS: %w", err)
	}
	cookieSecure, err := getBool("ADMIN_COOKIE_SECURE", true)
	if err != nil {
		return Config{}, err
	}
	idleTTL, err := getDuration("ADMIN_SESSION_IDLE_TTL", DefaultSessionIdleTTL, time.Minute, 24*time.Hour)
	if err != nil {
		return Config{}, err
	}
	maxTTL, err := getDuration("ADMIN_SESSION_MAX_TTL", DefaultSessionMaxTTL, idleTTL, 72*time.Hour)
	if err != nil {
		return Config{}, err
	}
	maxBody, err := getInt64("MAX_PROXY_BODY_BYTES", DefaultMaxProxyBodyBytes, 64*1024, 32*1024*1024)
	if err != nil {
		return Config{}, err
	}
	upstreamTimeout, err := getDuration("UPSTREAM_TIMEOUT", DefaultUpstreamTimeout, time.Second, 2*time.Minute)
	if err != nil {
		return Config{}, err
	}
	summaryTimeout, err := getDuration("SUMMARY_TIMEOUT", DefaultSummaryTimeout, 500*time.Millisecond, 15*time.Second)
	if err != nil {
		return Config{}, err
	}

	modules, err := LoadModules(modulesPath, lookup)
	if err != nil {
		return Config{}, err
	}

	return Config{
		ListenAddr:        get("LISTEN_ADDR", DefaultListenAddr),
		PublicBaseURL:     strings.TrimRight(get("PUBLIC_BASE_URL", DefaultPublicBaseURL), "/"),
		DataDir:           get("DATA_DIR", DefaultDataDir),
		ModulesConfigPath: modulesPath,
		TrustedProxies:    proxies,
		IPHashSecret:      ipSecret,
		TOTPMasterSecret:  get("ADMIN_HUB_TOTP_KEY", ""),
		AdminCookieSecure: cookieSecure,
		SessionIdleTTL:    idleTTL,
		SessionMaxTTL:     maxTTL,
		MaxProxyBodyBytes: maxBody,
		UpstreamTimeout:   upstreamTimeout,
		SummaryTimeout:    summaryTimeout,
		Modules:           modules,
	}, nil
}

// LoadModules parses and strictly validates modules.json (loopback HTTP only + independent secrets).
func LoadModules(path string, lookup func(string) (string, bool)) ([]ModuleConfig, error) {
	data, err := os.ReadFile(path)
	if err != nil {
		return nil, fmt.Errorf("read modules config: %w", err)
	}
	var env struct {
		Modules []ModuleConfig `json:"modules"`
	}
	if err := json.Unmarshal(data, &env); err != nil {
		return nil, fmt.Errorf("parse modules config: %w", err)
	}
	if len(env.Modules) == 0 {
		return nil, errors.New("modules config must define at least one module")
	}
	seenID := make(map[string]bool)
	seenSecret := make(map[string]string)
	out := make([]ModuleConfig, 0, len(env.Modules))
	for i, m := range env.Modules {
		m.ID = strings.TrimSpace(m.ID)
		m.Name = strings.TrimSpace(m.Name)
		m.Description = strings.TrimSpace(m.Description)
		m.BaseURL = strings.TrimRight(strings.TrimSpace(m.BaseURL), "/")
		m.SecretEnv = strings.TrimSpace(m.SecretEnv)
		if m.APIPrefix == "" {
			m.APIPrefix = "/admin/api/v1"
		}
		if !moduleIDPattern.MatchString(m.ID) {
			return nil, fmt.Errorf("module[%d]: invalid id %q", i, m.ID)
		}
		if seenID[m.ID] {
			return nil, fmt.Errorf("duplicate module id %q", m.ID)
		}
		seenID[m.ID] = true
		if m.Name == "" {
			return nil, fmt.Errorf("module %q: name is required", m.ID)
		}
		if err := validateLoopbackBaseURL(m.BaseURL); err != nil {
			return nil, fmt.Errorf("module %q: %w", m.ID, err)
		}
		if !strings.HasPrefix(m.SummaryPath, "/admin/") || !strings.HasPrefix(m.PanelPath, "/admin/") || !strings.HasPrefix(m.APIPrefix, "/admin/") {
			return nil, fmt.Errorf("module %q: summaryPath, panelPath and apiPrefix must start with /admin/", m.ID)
		}
		if m.SecretEnv == "" {
			return nil, fmt.Errorf("module %q: secretEnv is required", m.ID)
		}
		rawSecret, ok := lookup(m.SecretEnv)
		secret := strings.TrimSpace(rawSecret)
		if !ok || len(secret) < minSecretLen {
			return nil, fmt.Errorf("module %q: env %s must be set and at least %d characters", m.ID, m.SecretEnv, minSecretLen)
		}
		if other, dup := seenSecret[secret]; dup {
			return nil, fmt.Errorf("module %q reuses secret from module %q; each module must use an independent secret", m.ID, other)
		}
		seenSecret[secret] = m.ID
		m.Secret = secret

		if len(m.Policies) == 0 {
			return nil, fmt.Errorf("module %q: at least one route policy is required", m.ID)
		}
		for j, p := range m.Policies {
			method := strings.ToUpper(strings.TrimSpace(p.Method))
			if !validMethods[method] {
				return nil, fmt.Errorf("module %q policy[%d]: invalid method %q", m.ID, j, p.Method)
			}
			if !strings.HasPrefix(p.PathPrefix, "/") || strings.Contains(p.PathPrefix, "..") {
				return nil, fmt.Errorf("module %q policy[%d]: invalid pathPrefix %q", m.ID, j, p.PathPrefix)
			}
			if !hubcontract.ValidGrantScope(p.Scope) {
				return nil, fmt.Errorf("module %q policy[%d]: invalid scope %q", m.ID, j, p.Scope)
			}
			m.Policies[j].Method = method
		}
		out = append(out, m)
	}
	return out, nil
}

func validateLoopbackBaseURL(raw string) error {
	u, err := url.Parse(raw)
	if err != nil {
		return fmt.Errorf("invalid baseUrl: %w", err)
	}
	if u.Scheme != "http" || u.User != nil || u.Path != "" || u.RawQuery != "" || u.Fragment != "" {
		return fmt.Errorf("baseUrl %q must be plain http://127.0.0.1:<port> or http://[::1]:<port>", raw)
	}
	host := u.Hostname()
	portStr := u.Port()
	if portStr == "" {
		return fmt.Errorf("baseUrl %q must specify an explicit port", raw)
	}
	port, err := strconv.Atoi(portStr)
	if err != nil || port < 1 || port > 65535 {
		return fmt.Errorf("baseUrl %q has invalid port", raw)
	}
	addr, err := netip.ParseAddr(host)
	if err != nil || !addr.Unmap().IsLoopback() {
		return fmt.Errorf("baseUrl %q host must be loopback (127.0.0.1 or ::1)", raw)
	}
	return nil
}

func parseCIDRs(raw string) ([]netip.Prefix, error) {
	if strings.TrimSpace(raw) == "" {
		return nil, nil
	}
	parts := strings.Split(raw, ",")
	out := make([]netip.Prefix, 0, len(parts))
	for _, part := range parts {
		p := strings.TrimSpace(part)
		if p == "" {
			continue
		}
		prefix, err := netip.ParsePrefix(p)
		if err != nil {
			return nil, fmt.Errorf("%q: %w", p, err)
		}
		out = append(out, prefix)
	}
	return out, nil
}
