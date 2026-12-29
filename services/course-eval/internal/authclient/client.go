package authclient

import (
	"bytes"
	"context"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"io"
	"net/http"
	"strings"
	"sync"
	"time"

	"github.com/dlam12138/UPCPocket/services/common/hubauth"
	"github.com/dlam12138/UPCPocket/services/common/hubcontract"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/domain"
)

var ErrAuthUnavailable = errors.New("community auth service unavailable")

// CommunityUser is the minimal redacted identity returned by the auth authority.
type CommunityUser struct {
	ID          string             `json:"id"`
	Nickname    string             `json:"nickname"`
	Status      domain.UserStatus  `json:"status"`
	AccountKind domain.AccountKind `json:"accountKind"`
	MuteUntil   int64              `json:"muteUntil"`
	CreatedAt   int64              `json:"createdAt"`
}

type Verifier interface {
	Introspect(ctx context.Context, token string) (CommunityUser, bool, error)
	InvalidateUser(userID string)
	InvalidateTokenHash(tokenHash string)
}

type cacheEntry struct {
	user      CommunityUser
	expiresAt time.Time
}

// HTTPVerifier calls the loopback HMAC-authenticated introspection endpoint with a short bounded cache.
type HTTPVerifier struct {
	introspectURL string
	secret        string
	cacheTTL      time.Duration
	maxEntries    int
	client        *http.Client
	nowFn         func() time.Time

	mu         sync.Mutex
	cache      map[string]cacheEntry
	epoch      uint64
	floorEpoch uint64
	userEpoch  map[string]uint64
	tokenEpoch map[string]uint64
}

func NewHTTPVerifier(introspectURL, secret string, cacheTTL, timeout time.Duration) *HTTPVerifier {
	if cacheTTL <= 0 || cacheTTL > 60*time.Second {
		cacheTTL = 15 * time.Second
	}
	if timeout <= 0 {
		timeout = 5 * time.Second
	}
	return &HTTPVerifier{
		introspectURL: introspectURL,
		secret:        secret,
		cacheTTL:      cacheTTL,
		maxEntries:    2048,
		client:        &http.Client{Timeout: timeout},
		nowFn:         time.Now,
		cache:         make(map[string]cacheEntry),
		userEpoch:     make(map[string]uint64),
		tokenEpoch:    make(map[string]uint64),
	}
}

func (v *HTTPVerifier) SetClock(nowFn func() time.Time) {
	v.mu.Lock()
	v.nowFn = nowFn
	v.mu.Unlock()
}

func (v *HTTPVerifier) Introspect(ctx context.Context, token string) (CommunityUser, bool, error) {
	if token == "" {
		return CommunityUser{}, false, nil
	}
	sum := sha256.Sum256([]byte(token))
	key := hex.EncodeToString(sum[:])

	v.mu.Lock()
	now := v.nowFn()
	if ent, ok := v.cache[key]; ok {
		if now.Before(ent.expiresAt) {
			v.mu.Unlock()
			return ent.user, true, nil
		}
		delete(v.cache, key)
	}
	startEpoch := v.epoch
	v.mu.Unlock()

	body, _ := json.Marshal(map[string]string{"token": token})
	req, err := http.NewRequestWithContext(ctx, http.MethodPost, v.introspectURL, bytes.NewReader(body))
	if err != nil {
		return CommunityUser{}, false, ErrAuthUnavailable
	}
	req.Header.Set("Content-Type", "application/json")
	claims := hubauth.Claims{
		Actor: "course-eval",
		Role:  hubcontract.RoleSuperAdmin,
		Scope: hubcontract.ScopeModuleAdmin,
	}
	if err := hubauth.SignRequest(req, body, v.secret, claims, now); err != nil {
		return CommunityUser{}, false, ErrAuthUnavailable
	}

	resp, err := v.client.Do(req)
	if err != nil {
		return CommunityUser{}, false, ErrAuthUnavailable
	}
	defer func() { _ = resp.Body.Close() }()
	if resp.StatusCode != http.StatusOK {
		_, _ = io.Copy(io.Discard, io.LimitReader(resp.Body, 4096))
		return CommunityUser{}, false, ErrAuthUnavailable
	}

	var out struct {
		Active bool          `json:"active"`
		User   CommunityUser `json:"user"`
	}
	if err := json.NewDecoder(io.LimitReader(resp.Body, 16*1024)).Decode(&out); err != nil {
		return CommunityUser{}, false, ErrAuthUnavailable
	}
	if !out.Active || out.User.ID == "" {
		return CommunityUser{}, false, nil
	}
	if !out.User.AccountKind.Valid() {
		out.User.AccountKind = domain.AccountKindUnknown
	}

	// Re-check revocation epoch so in-flight introspects cannot resurrect or cache revoked sessions.
	v.mu.Lock()
	if v.tokenEpoch[key] > startEpoch || v.userEpoch[out.User.ID] > startEpoch {
		v.mu.Unlock()
		return CommunityUser{}, false, nil
	}
	if v.floorEpoch > startEpoch {
		v.mu.Unlock()
		return out.User, true, nil
	}
	if len(v.cache) >= v.maxEntries {
		for k, e := range v.cache {
			if !now.Before(e.expiresAt) {
				delete(v.cache, k)
			}
		}
		if len(v.cache) >= v.maxEntries {
			for k := range v.cache {
				delete(v.cache, k)
				break
			}
		}
	}
	v.cache[key] = cacheEntry{user: out.User, expiresAt: now.Add(v.cacheTTL)}
	v.mu.Unlock()

	return out.User, true, nil
}

func (v *HTTPVerifier) InvalidateUser(userID string) {
	if userID == "" {
		return
	}
	v.mu.Lock()
	v.epoch++
	if len(v.userEpoch) >= v.maxEntries*2 {
		v.floorEpoch = v.epoch
		clear(v.userEpoch)
	}
	v.userEpoch[userID] = v.epoch
	for k, e := range v.cache {
		if e.user.ID == userID {
			delete(v.cache, k)
		}
	}
	v.mu.Unlock()
}

func (v *HTTPVerifier) InvalidateTokenHash(tokenHash string) {
	hash := strings.ToLower(strings.TrimSpace(tokenHash))
	if hash == "" {
		return
	}
	v.mu.Lock()
	v.epoch++
	if len(v.tokenEpoch) >= v.maxEntries*2 {
		v.floorEpoch = v.epoch
		clear(v.tokenEpoch)
	}
	v.tokenEpoch[hash] = v.epoch
	delete(v.cache, hash)
	v.mu.Unlock()
}
