package hubauth

import (
	"bytes"
	"crypto/hmac"
	"crypto/rand"
	"crypto/sha256"
	"encoding/hex"
	"errors"
	"io"
	"net"
	"net/http"
	"net/netip"
	"regexp"
	"strconv"
	"strings"
	"sync"
	"time"

	"github.com/dlam12138/UPCPocket/services/common/hubcontract"
)

const (
	HeaderActor     = "X-Admin-Hub-Actor"
	HeaderRole      = "X-Admin-Hub-Role"
	HeaderScope     = "X-Admin-Hub-Scope"
	HeaderTimestamp = "X-Admin-Hub-Timestamp"
	HeaderNonce     = "X-Admin-Hub-Nonce"
	HeaderSignature = "X-Admin-Hub-Signature"

	DefaultMaxSkew      = 60 * time.Second
	DefaultMaxBodyBytes = int64(20) * 1024 * 1024
	MinSecretLen        = 32
)

var (
	ErrNotConfigured  = errors.New("hub auth is not configured")
	ErrNonLoopback    = errors.New("hub auth requires loopback remote address")
	ErrInvalidHeaders = errors.New("invalid hub auth headers")
	ErrExpired        = errors.New("hub auth timestamp expired")
	ErrReplay         = errors.New("hub auth nonce replayed")
	ErrBadSignature   = errors.New("hub auth signature mismatch")
	ErrBodyTooLarge   = errors.New("hub auth request body too large")

	actorPattern = regexp.MustCompile(`^[a-zA-Z0-9._-]{2,64}$`)
	hexPattern   = regexp.MustCompile(`^[0-9a-fA-F]{16,64}$`)
)

// Claims represents the verified caller identity forwarded by admin-hub.
type Claims struct {
	Actor string
	Role  string
	Scope string
}

// CanonicalString builds the exact newline-delimited string covered by HMAC-SHA256.
func CanonicalString(method, path, rawQuery, bodySHA256, ts, nonce, actor, role, scope string) string {
	return strings.Join([]string{
		strings.ToUpper(method),
		path,
		rawQuery,
		strings.ToLower(bodySHA256),
		ts,
		nonce,
		actor,
		role,
		scope,
	}, "\n")
}

// HasHubHeaders reports whether the incoming request claims to originate from admin-hub.
func HasHubHeaders(r *http.Request) bool {
	if r == nil {
		return false
	}
	for _, h := range []string{
		HeaderSignature, HeaderActor, HeaderRole, HeaderScope, HeaderTimestamp, HeaderNonce,
	} {
		if r.Header.Get(h) != "" {
			return true
		}
	}
	return false
}

// IsLoopbackRemoteAddr verifies that r.RemoteAddr is strictly 127.0.0.1/::1 (unmapped).
func IsLoopbackRemoteAddr(remoteAddr string) bool {
	host, _, err := net.SplitHostPort(strings.TrimSpace(remoteAddr))
	if err != nil {
		host = strings.TrimSpace(remoteAddr)
	}
	addr, err := netip.ParseAddr(host)
	if err != nil {
		return false
	}
	return addr.Unmap().IsLoopback()
}

// SignRequest computes the SHA-256 body digest and attaches all X-Admin-Hub-* HMAC headers.
func SignRequest(req *http.Request, body []byte, secret string, claims Claims, now time.Time) error {
	if len(secret) < MinSecretLen {
		return ErrNotConfigured
	}
	if !actorPattern.MatchString(claims.Actor) ||
		!hubcontract.ValidRole(claims.Role) ||
		!hubcontract.ValidGrantScope(claims.Scope) {
		return ErrInvalidHeaders
	}
	nonceBytes := make([]byte, 16)
	if _, err := rand.Read(nonceBytes); err != nil {
		return err
	}
	nonce := hex.EncodeToString(nonceBytes)
	ts := strconv.FormatInt(now.Unix(), 10)
	sum := sha256.Sum256(body)
	bodyHash := hex.EncodeToString(sum[:])

	sig := computeHMAC(
		[]byte(secret),
		CanonicalString(
			req.Method,
			req.URL.Path,
			req.URL.RawQuery,
			bodyHash,
			ts,
			nonce,
			claims.Actor,
			claims.Role,
			claims.Scope,
		),
	)
	req.Header.Set(HeaderActor, claims.Actor)
	req.Header.Set(HeaderRole, claims.Role)
	req.Header.Set(HeaderScope, claims.Scope)
	req.Header.Set(HeaderTimestamp, ts)
	req.Header.Set(HeaderNonce, nonce)
	req.Header.Set(HeaderSignature, sig)
	return nil
}

// Verifier validates loopback HMAC-signed requests from admin-hub with nonce replay protection.
type Verifier struct {
	secret       []byte
	maxSkew      time.Duration
	maxBodyBytes int64
	nowFn        func() time.Time

	mu         sync.Mutex
	seenNonces map[string]int64
}

func NewVerifier(secret string, maxBodyBytes int64) *Verifier {
	if len(secret) < MinSecretLen {
		return nil
	}
	if maxBodyBytes <= 0 {
		maxBodyBytes = DefaultMaxBodyBytes
	}
	return &Verifier{
		secret:       []byte(secret),
		maxSkew:      DefaultMaxSkew,
		maxBodyBytes: maxBodyBytes,
		nowFn:        time.Now,
		seenNonces:   make(map[string]int64),
	}
}

func (v *Verifier) SetClock(nowFn func() time.Time) {
	if v == nil || nowFn == nil {
		return
	}
	v.mu.Lock()
	v.nowFn = nowFn
	v.mu.Unlock()
}

func (v *Verifier) VerifyRequest(r *http.Request) (Claims, error) {
	if v == nil || len(v.secret) < MinSecretLen {
		return Claims{}, ErrNotConfigured
	}
	if !IsLoopbackRemoteAddr(r.RemoteAddr) {
		return Claims{}, ErrNonLoopback
	}
	actor := strings.TrimSpace(r.Header.Get(HeaderActor))
	role := strings.TrimSpace(r.Header.Get(HeaderRole))
	scope := strings.TrimSpace(r.Header.Get(HeaderScope))
	tsRaw := strings.TrimSpace(r.Header.Get(HeaderTimestamp))
	nonce := strings.ToLower(strings.TrimSpace(r.Header.Get(HeaderNonce)))
	sigHex := strings.ToLower(strings.TrimSpace(r.Header.Get(HeaderSignature)))

	if !actorPattern.MatchString(actor) ||
		!hubcontract.ValidRole(role) ||
		!hubcontract.ValidGrantScope(scope) ||
		!hexPattern.MatchString(nonce) ||
		len(sigHex) != 64 {
		return Claims{}, ErrInvalidHeaders
	}
	sigBytes, err := hex.DecodeString(sigHex)
	if err != nil {
		return Claims{}, ErrInvalidHeaders
	}
	ts, err := strconv.ParseInt(tsRaw, 10, 64)
	if err != nil {
		return Claims{}, ErrInvalidHeaders
	}

	v.mu.Lock()
	now := v.nowFn()
	v.mu.Unlock()

	skewSec := int64(v.maxSkew.Seconds())
	nowSec := now.Unix()
	diff := nowSec - ts
	if diff < 0 {
		diff = -diff
	}
	if diff > skewSec {
		return Claims{}, ErrExpired
	}

	var body []byte
	if r.Body != nil {
		raw, readErr := io.ReadAll(io.LimitReader(r.Body, v.maxBodyBytes+1))
		_ = r.Body.Close()
		if readErr != nil {
			return Claims{}, ErrInvalidHeaders
		}
		if int64(len(raw)) > v.maxBodyBytes {
			return Claims{}, ErrBodyTooLarge
		}
		body = raw
	}
	r.Body = io.NopCloser(bytes.NewReader(body))

	sum := sha256.Sum256(body)
	bodyHash := hex.EncodeToString(sum[:])

	expectedHex := computeHMAC(
		v.secret,
		CanonicalString(
			r.Method,
			r.URL.Path,
			r.URL.RawQuery,
			bodyHash,
			tsRaw,
			nonce,
			actor,
			role,
			scope,
		),
	)
	expectedBytes, _ := hex.DecodeString(expectedHex)
	if !hmac.Equal(sigBytes, expectedBytes) {
		return Claims{}, ErrBadSignature
	}

	v.mu.Lock()
	defer v.mu.Unlock()
	if exp, exists := v.seenNonces[nonce]; exists && exp > nowSec {
		return Claims{}, ErrReplay
	}
	if len(v.seenNonces) > 512 {
		for k, exp := range v.seenNonces {
			if exp <= nowSec {
				delete(v.seenNonces, k)
			}
		}
	}
	v.seenNonces[nonce] = nowSec + skewSec*2

	return Claims{Actor: actor, Role: role, Scope: scope}, nil
}

func computeHMAC(secret []byte, canonical string) string {
	mac := hmac.New(sha256.New, secret)
	mac.Write([]byte(canonical))
	return hex.EncodeToString(mac.Sum(nil))
}
