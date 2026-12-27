package edge

import (
	"encoding/json"
	"errors"
	"fmt"
	"net/url"
	"os"
	"strings"
)

type RateRuleConfig struct {
	Name       string   `json:"name"`
	Prefixes   []string `json:"prefixes"`
	Methods    []string `json:"methods,omitempty"`
	PerMinute  int      `json:"perMinute"`
	Burst      int      `json:"burst"`
}

type RouteConfig struct {
	Hosts           []string         `json:"hosts"`
	CertFile        string           `json:"certFile"`
	KeyFile         string           `json:"keyFile"`
	RedirectTo      string           `json:"redirectTo,omitempty"`
	StaticDir       string           `json:"staticDir,omitempty"`
	Upstream        string           `json:"upstream,omitempty"`
	BlockedPrefixes []string         `json:"blockedPrefixes,omitempty"`
	MaxBodyBytes    int64            `json:"maxBodyBytes,omitempty"`
	ReadTimeoutSec  int              `json:"readTimeoutSec,omitempty"`
	FrameDeny       bool             `json:"frameDeny,omitempty"`
	RateRules       []RateRuleConfig `json:"rateRules,omitempty"`
}

type Config struct {
	HTTPAddr           string        `json:"httpAddr"`
	HTTPSAddr          string        `json:"httpsAddr"`
	ACMEWebroot        string        `json:"acmeWebroot"`
	MaxConcurrentPerIP int           `json:"maxConcurrentPerIP"`
	DefaultPerMinute   int           `json:"defaultPerMinute"`
	DefaultBurst       int           `json:"defaultBurst"`
	Routes             []RouteConfig `json:"routes"`
}

func LoadConfig(path string) (Config, error) {
	raw, err := os.ReadFile(path)
	if err != nil {
		return Config{}, fmt.Errorf("read config: %w", err)
	}
	var cfg Config
	if err := json.Unmarshal(raw, &cfg); err != nil {
		return Config{}, fmt.Errorf("parse config: %w", err)
	}
	if cfg.HTTPAddr == "" {
		cfg.HTTPAddr = ":80"
	}
	if cfg.HTTPSAddr == "" {
		cfg.HTTPSAddr = ":443"
	}
	if cfg.MaxConcurrentPerIP <= 0 {
		cfg.MaxConcurrentPerIP = 30
	}
	if cfg.DefaultPerMinute <= 0 {
		cfg.DefaultPerMinute = 120
	}
	if cfg.DefaultBurst <= 0 {
		cfg.DefaultBurst = 40
	}
	if len(cfg.Routes) == 0 {
		return Config{}, errors.New("config must define at least one route")
	}
	seen := make(map[string]bool)
	for i := range cfg.Routes {
		r := &cfg.Routes[i]
		if len(r.Hosts) == 0 {
			return Config{}, fmt.Errorf("route[%d]: hosts required", i)
		}
		for j, h := range r.Hosts {
			norm := normalizeHost(h)
			if norm == "" {
				return Config{}, fmt.Errorf("route[%d]: empty host", i)
			}
			if seen[norm] {
				return Config{}, fmt.Errorf("duplicate host %q", norm)
			}
			seen[norm] = true
			r.Hosts[j] = norm
		}
		if r.CertFile == "" || r.KeyFile == "" {
			return Config{}, fmt.Errorf("route[%d]: certFile and keyFile required", i)
		}
		modes := 0
		if r.RedirectTo != "" {
			modes++
		}
		if r.StaticDir != "" {
			modes++
		}
		if r.Upstream != "" {
			modes++
			u, err := url.Parse(r.Upstream)
			if err != nil || (u.Scheme != "http" && u.Scheme != "https") || u.Host == "" {
				return Config{}, fmt.Errorf("route[%d]: invalid upstream %q", i, r.Upstream)
			}
		}
		if modes != 1 {
			return Config{}, fmt.Errorf("route[%d]: exactly one of redirectTo, staticDir, upstream must be set", i)
		}
		if r.MaxBodyBytes <= 0 {
			r.MaxBodyBytes = 10 << 20
		}
		if r.ReadTimeoutSec <= 0 {
			r.ReadTimeoutSec = 25
		}
	}
	return cfg, nil
}

func normalizeHost(raw string) string {
	h := strings.TrimSpace(strings.ToLower(raw))
	if idx := strings.IndexByte(h, ':'); idx >= 0 && !strings.HasPrefix(h, "[") {
		h = h[:idx]
	}
	h = strings.TrimSuffix(h, ".")
	return h
}
