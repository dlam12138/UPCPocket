package moderation

import (
	"bytes"
	"context"
	"crypto/hmac"
	"crypto/sha256"
	"encoding/base64"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"strings"
	"time"

	"github.com/dlam12138/UPCPocket/services/lost-found/internal/config"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/store"
)

// ImageDecision captures the normalized outcome of an ImageModerator call.
type ImageDecision string

const (
	ImagePass        ImageDecision = "PASS"
	ImageReview      ImageDecision = "REVIEW"
	ImageBlock       ImageDecision = "BLOCK"
	ImageUnavailable ImageDecision = "UNAVAILABLE"
)

// ImageResult is returned by ImageModerator adapters.
type ImageResult struct {
	Decision ImageDecision
	Label    string
	Provider string
}

// ImageModerator abstracts third-party image moderation backends.
type ImageModerator interface {
	Name() string
	Moderate(ctx context.Context, jpegBytes []byte, sha256Hex string) ImageResult
}

// NoopModerator passes all images locally while relying on report folding and admin alerts.
type NoopModerator struct{}

func (NoopModerator) Name() string { return "noop" }

func (NoopModerator) Moderate(_ context.Context, _ []byte, _ string) ImageResult {
	return ImageResult{Decision: ImagePass, Label: "NOOP", Provider: "noop"}
}

// AliyunGreenModerator is a fail-closed placeholder pending official SDK + RAM credential wiring.
type AliyunGreenModerator struct {
	Configured bool
}

func (AliyunGreenModerator) Name() string { return "aliyun_green" }

func (m AliyunGreenModerator) Moderate(_ context.Context, _ []byte, _ string) ImageResult {
	if !m.Configured {
		return ImageResult{Decision: ImageUnavailable, Label: "NOT_CONFIGURED", Provider: "aliyun_green"}
	}
	return ImageResult{Decision: ImageUnavailable, Label: "ADAPTER_PENDING", Provider: "aliyun_green"}
}

// TencentIMSModerator calls Tencent Cloud IMS ImageModeration (2020-12-29) via standard-library TC3 signing.
type TencentIMSModerator struct {
	SecretID  string
	SecretKey string
	Region    string
	Endpoint  string
	Scheme    string
	BizType   string
	Client    *http.Client
}

func (t *TencentIMSModerator) Name() string { return "tencent_ims" }

func (t *TencentIMSModerator) Moderate(ctx context.Context, jpegBytes []byte, _ string) ImageResult {
	if t.SecretID == "" || t.SecretKey == "" {
		return ImageResult{Decision: ImageUnavailable, Label: "NOT_CONFIGURED", Provider: "tencent_ims"}
	}
	endpoint := t.Endpoint
	if endpoint == "" {
		endpoint = "ims.tencentcloudapi.com"
	}
	scheme := t.Scheme
	if scheme == "" {
		scheme = "https"
	}
	region := t.Region
	if region == "" {
		region = "ap-guangzhou"
	}
	client := t.Client
	if client == nil {
		client = &http.Client{Timeout: 8 * time.Second}
	}

	reqBody := map[string]string{
		"FileContent": base64.StdEncoding.EncodeToString(jpegBytes),
	}
	if t.BizType != "" {
		reqBody["BizType"] = t.BizType
	}
	payload, _ := json.Marshal(reqBody)

	ts := time.Now().UTC()
	timestamp := fmt.Sprintf("%d", ts.Unix())
	date := ts.Format("2006-01-02")
	service := "ims"
	action := "ImageModeration"
	version := "2020-12-29"

	canonicalHeaders := fmt.Sprintf("content-type:application/json; charset=utf-8\nhost:%s\nx-tc-action:%s\n",
		endpoint, strings.ToLower(action))
	signedHeaders := "content-type;host;x-tc-action"
	hashedPayload := sha256Hex(payload)
	canonicalRequest := strings.Join([]string{
		http.MethodPost,
		"/",
		"",
		canonicalHeaders,
		signedHeaders,
		hashedPayload,
	}, "\n")

	credentialScope := fmt.Sprintf("%s/%s/tc3_request", date, service)
	stringToSign := strings.Join([]string{
		"TC3-HMAC-SHA256",
		timestamp,
		credentialScope,
		sha256Hex([]byte(canonicalRequest)),
	}, "\n")

	secretDate := hmacSHA256([]byte("TC3"+t.SecretKey), date)
	secretService := hmacSHA256(secretDate, service)
	secretSigning := hmacSHA256(secretService, "tc3_request")
	signature := hex.EncodeToString(hmacSHA256(secretSigning, stringToSign))
	authHeader := fmt.Sprintf("TC3-HMAC-SHA256 Credential=%s/%s, SignedHeaders=%s, Signature=%s",
		t.SecretID, credentialScope, signedHeaders, signature)

	req, err := http.NewRequestWithContext(ctx, http.MethodPost, scheme+"://"+endpoint+"/", bytes.NewReader(payload))
	if err != nil {
		return ImageResult{Decision: ImageUnavailable, Label: "REQUEST_ERROR", Provider: "tencent_ims"}
	}
	req.Host = endpoint
	req.Header.Set("Authorization", authHeader)
	req.Header.Set("Content-Type", "application/json; charset=utf-8")
	req.Header.Set("X-TC-Action", action)
	req.Header.Set("X-TC-Version", version)
	req.Header.Set("X-TC-Timestamp", timestamp)
	req.Header.Set("X-TC-Region", region)

	resp, err := client.Do(req)
	if err != nil {
		return ImageResult{Decision: ImageUnavailable, Label: "UPSTREAM_ERROR", Provider: "tencent_ims"}
	}
	defer resp.Body.Close()
	body, err := io.ReadAll(io.LimitReader(resp.Body, 256*1024))
	if err != nil || resp.StatusCode != http.StatusOK {
		return ImageResult{Decision: ImageUnavailable, Label: "UPSTREAM_STATUS", Provider: "tencent_ims"}
	}

	var parsed struct {
		Response struct {
			Suggestion string `json:"Suggestion"`
			Label      string `json:"Label"`
			Error      *struct {
				Code string `json:"Code"`
			} `json:"Error"`
		} `json:"Response"`
	}
	if err := json.Unmarshal(body, &parsed); err != nil {
		return ImageResult{Decision: ImageUnavailable, Label: "INVALID_RESPONSE", Provider: "tencent_ims"}
	}
	if parsed.Response.Error != nil {
		return ImageResult{Decision: ImageUnavailable, Label: "API_ERROR", Provider: "tencent_ims"}
	}
	switch parsed.Response.Suggestion {
	case "Pass":
		return ImageResult{Decision: ImagePass, Label: parsed.Response.Label, Provider: "tencent_ims"}
	case "Review":
		return ImageResult{Decision: ImageReview, Label: parsed.Response.Label, Provider: "tencent_ims"}
	case "Block":
		return ImageResult{Decision: ImageBlock, Label: parsed.Response.Label, Provider: "tencent_ims"}
	default:
		return ImageResult{Decision: ImageUnavailable, Label: "UNKNOWN_SUGGESTION", Provider: "tencent_ims"}
	}
}

func sha256Hex(b []byte) string {
	sum := sha256.Sum256(b)
	return hex.EncodeToString(sum[:])
}

func hmacSHA256(key []byte, msg string) []byte {
	m := hmac.New(sha256.New, key)
	m.Write([]byte(msg))
	return m.Sum(nil)
}

// GuardedImageModerator wraps an ImageModerator with SHA-256 result caching and atomic daily/monthly budget caps.
type GuardedImageModerator struct {
	inner   ImageModerator
	store   *store.Store
	onAlert func(key, title, message string)
	nowFn   func() time.Time
}

func NewGuardedImageModerator(inner ImageModerator, st *store.Store, onAlert func(key, title, message string)) *GuardedImageModerator {
	return &GuardedImageModerator{
		inner:   inner,
		store:   st,
		onAlert: onAlert,
		nowFn:   time.Now,
	}
}

func (g *GuardedImageModerator) SetClock(nowFn func() time.Time) {
	g.nowFn = nowFn
}

func (g *GuardedImageModerator) BackendName() string {
	return g.inner.Name()
}

// BuildModerator constructs the configured ImageModerator adapter.
func BuildModerator(cfg config.Config) ImageModerator {
	switch cfg.ModerationProvider {
	case "tencent_ims":
		return &TencentIMSModerator{
			SecretID:  cfg.TencentSecretID,
			SecretKey: cfg.TencentSecretKey,
			Region:    cfg.TencentRegion,
			Endpoint:  cfg.TencentIMSEndpoint,
			BizType:   cfg.TencentIMSBizType,
		}
	case "aliyun_green":
		return AliyunGreenModerator{
			Configured: cfg.AliyunAccessKeyID != "" && cfg.AliyunAccessKeySecret != "",
		}
	default:
		return NoopModerator{}
	}
}

// Evaluate applies: noop fast-path -> SHA-256 cache -> daily/monthly hard quota -> upstream call -> cache/fallback.
func (g *GuardedImageModerator) Evaluate(ctx context.Context, jpegBytes []byte, sha256Hex string, dailyCap, monthlyCap int) ImageResult {
	if g.inner.Name() == "noop" {
		return g.inner.Moderate(ctx, jpegBytes, sha256Hex)
	}
	now := g.nowFn().Unix()
	if cached, ok, err := g.store.GetCachedImageModeration(ctx, sha256Hex, now); err == nil && ok {
		return ImageResult{
			Decision: ImageDecision(cached.Decision),
			Label:    cached.Label,
			Provider: cached.Provider + ":cache",
		}
	}

	allowed, err := g.store.TryConsumeModerationQuota(ctx, now, dailyCap, monthlyCap)
	if err != nil {
		return ImageResult{Decision: ImageReview, Label: "QUOTA_CHECK_ERROR", Provider: g.inner.Name()}
	}
	if !allowed {
		if g.onAlert != nil {
			g.onAlert("mod_quota_exceeded", "失物招领审图额度已达上限", "已自动降级为人工待审队列，请检查后台配置。")
		}
		return ImageResult{Decision: ImageReview, Label: "QUOTA_EXCEEDED", Provider: g.inner.Name()}
	}

	callCtx, cancel := context.WithTimeout(ctx, 8*time.Second)
	defer cancel()
	res := g.inner.Moderate(callCtx, jpegBytes, sha256Hex)
	if res.Decision == ImageUnavailable {
		if g.onAlert != nil {
			g.onAlert("mod_upstream_unavailable", "失物招领审图接口不可用", "带图投稿已降级为人工待审队列。")
		}
		return ImageResult{Decision: ImageReview, Label: res.Label, Provider: res.Provider}
	}

	_ = g.store.PutCachedImageModeration(ctx, store.CachedImageDecision{
		SHA256:    sha256Hex,
		Decision:  string(res.Decision),
		Label:     res.Label,
		Provider:  res.Provider,
		ExpiresAt: now + 7*24*3600,
	})
	return res
}
