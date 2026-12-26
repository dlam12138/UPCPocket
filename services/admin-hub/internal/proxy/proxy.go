package proxy

import (
	"bytes"
	"context"
	"encoding/json"
	"io"
	"net/http"
	"time"

	"github.com/dlam12138/UPCPocket/services/admin-hub/internal/config"
	"github.com/dlam12138/UPCPocket/services/common/hubauth"
	"github.com/dlam12138/UPCPocket/services/common/hubcontract"
)

type Response struct {
	Status  int
	Headers http.Header
	Body    []byte
}

type Client struct {
	httpClient      *http.Client
	summaryClient   *http.Client
	maxBodyBytes    int64
	nowFn           func() time.Time
}

func NewClient(upstreamTimeout, summaryTimeout time.Duration, maxBodyBytes int64) *Client {
	noRedirect := func(_ *http.Request, _ []*http.Request) error {
		return http.ErrUseLastResponse
	}
	return &Client{
		httpClient:    &http.Client{Timeout: upstreamTimeout, CheckRedirect: noRedirect},
		summaryClient: &http.Client{Timeout: summaryTimeout, CheckRedirect: noRedirect},
		maxBodyBytes:  maxBodyBytes,
		nowFn:         time.Now,
	}
}

func (c *Client) SetClock(nowFn func() time.Time) {
	if nowFn != nil {
		c.nowFn = nowFn
	}
}

// Forward signs and sends a request to the loopback downstream service.
func (c *Client) Forward(
	ctx context.Context,
	mod config.ModuleConfig,
	method string,
	upstreamPath string,
	rawQuery string,
	contentType string,
	body []byte,
	claims hubauth.Claims,
) (Response, error) {
	targetURL := mod.BaseURL + upstreamPath
	if rawQuery != "" {
		targetURL += "?" + rawQuery
	}
	var reader io.Reader
	if len(body) > 0 {
		reader = bytes.NewReader(body)
	}
	req, err := http.NewRequestWithContext(ctx, method, targetURL, reader)
	if err != nil {
		return Response{}, err
	}
	if contentType != "" {
		req.Header.Set("Content-Type", contentType)
	}
	if err := hubauth.SignRequest(req, body, mod.Secret, claims, c.nowFn()); err != nil {
		return Response{}, err
	}
	resp, err := c.httpClient.Do(req)
	if err != nil {
		return Response{}, err
	}
	defer func() { _ = resp.Body.Close() }()

	respBody, err := io.ReadAll(io.LimitReader(resp.Body, c.maxBodyBytes+1))
	if err != nil {
		return Response{}, err
	}
	safe := make(http.Header)
	for _, k := range []string{"Content-Type", "Content-Security-Policy", "Cache-Control", "Retry-After"} {
		if v := resp.Header.Get(k); v != "" {
			safe.Set(k, v)
		}
	}
	return Response{
		Status:  resp.StatusCode,
		Headers: safe,
		Body:    respBody,
	}, nil
}

// FetchSummary calls the downstream hub-summary endpoint with an isolated short timeout.
// Errors never propagate; they yield an unhealthy summary card so other modules stay usable.
func (c *Client) FetchSummary(ctx context.Context, mod config.ModuleConfig, claims hubauth.Claims) hubcontract.Summary {
	fallback := hubcontract.Summary{
		ModuleID:    mod.ID,
		Healthy:     false,
		ServiceMode: "UNREACHABLE",
		ServerTime:  c.nowFn().Unix(),
	}
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, mod.BaseURL+mod.SummaryPath, nil)
	if err != nil {
		return fallback
	}
	if err := hubauth.SignRequest(req, nil, mod.Secret, claims, c.nowFn()); err != nil {
		return fallback
	}
	resp, err := c.summaryClient.Do(req)
	if err != nil {
		return fallback
	}
	defer func() { _ = resp.Body.Close() }()
	if resp.StatusCode != http.StatusOK {
		return fallback
	}
	var sum hubcontract.Summary
	if err := json.NewDecoder(io.LimitReader(resp.Body, 256*1024)).Decode(&sum); err != nil {
		return fallback
	}
	sum.ModuleID = mod.ID
	return sum
}
