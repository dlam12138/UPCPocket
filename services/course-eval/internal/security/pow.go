package security

import (
	"crypto/hmac"
	"crypto/rand"
	"crypto/sha256"
	"crypto/subtle"
	"encoding/base64"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"strconv"
	"sync"
	"time"
)

const (
	MaxTrackedNonces = 50_000
	MinPoWDifficulty = 8
	MaxPoWDifficulty = 26
)

var (
	ErrPoWInvalid = errors.New("pow invalid")
	ErrPoWExpired = errors.New("pow expired")
)

type PoWChallenge struct {
	ChallengeID string `json:"challengeId"`
	Nonce       string `json:"nonce"`
	Difficulty  int    `json:"difficulty"`
	IssuedAt    int64  `json:"issuedAt"`
	ExpiresAt   int64  `json:"expiresAt"`
	Signature   string `json:"signature"`
	Token       string `json:"token"`
}

type powPayload struct {
	ChallengeID string `json:"c"`
	Nonce       string `json:"n"`
	Difficulty  int    `json:"d"`
	IssuedAt    int64  `json:"i"`
	ExpiresAt   int64  `json:"e"`
}

// PoWManager issues signed short-lived challenges and enforces single-use nonce consumption.
type PoWManager struct {
	secret []byte
	ttl    time.Duration
	nowFn  func() time.Time

	mu     sync.Mutex
	used   map[string]int64
	maxCap int
}

// DerivePoWSecret derives a domain-separated HMAC key from a master secret so no extra env var is required.
func DerivePoWSecret(masterSecret string) string {
	mac := hmac.New(sha256.New, []byte(masterSecret))
	mac.Write([]byte("upcpocket-course-eval-pow-key-v1"))
	return hex.EncodeToString(mac.Sum(nil))
}

func NewPoWManager(secret string, ttl time.Duration) *PoWManager {
	if ttl <= 0 {
		ttl = 120 * time.Second
	}
	return &PoWManager{
		secret: []byte(secret),
		ttl:    ttl,
		nowFn:  time.Now,
		used:   make(map[string]int64),
		maxCap: MaxTrackedNonces,
	}
}

func (m *PoWManager) SetClock(nowFn func() time.Time) {
	m.mu.Lock()
	defer m.mu.Unlock()
	if nowFn != nil {
		m.nowFn = nowFn
	}
}

func (m *PoWManager) Issue(difficulty int) PoWChallenge {
	if difficulty < MinPoWDifficulty {
		difficulty = MinPoWDifficulty
	}
	if difficulty > MaxPoWDifficulty {
		difficulty = MaxPoWDifficulty
	}
	m.mu.Lock()
	now := m.nowFn().Unix()
	m.mu.Unlock()
	exp := now + int64(m.ttl.Seconds())
	p := powPayload{
		ChallengeID: NewUUID(),
		Nonce:       randomHex(16),
		Difficulty:  difficulty,
		IssuedAt:    now,
		ExpiresAt:   exp,
	}
	raw, _ := json.Marshal(p)
	encoded := base64.RawURLEncoding.EncodeToString(raw)
	sig := m.sign(encoded)
	return PoWChallenge{
		ChallengeID: p.ChallengeID,
		Nonce:       p.Nonce,
		Difficulty:  p.Difficulty,
		IssuedAt:    p.IssuedAt,
		ExpiresAt:   p.ExpiresAt,
		Signature:   sig,
		Token:       encoded + "." + sig,
	}
}

func (m *PoWManager) VerifyAndConsume(token, solution string, minDifficulty int) error {
	if token == "" || solution == "" || len(token) > 1024 || len(solution) > 64 {
		return ErrPoWInvalid
	}
	encoded, sig, ok := splitTwo(token, '.')
	if !ok {
		return ErrPoWInvalid
	}
	expectedSig := m.sign(encoded)
	if subtle.ConstantTimeCompare([]byte(sig), []byte(expectedSig)) != 1 {
		return ErrPoWInvalid
	}
	raw, err := base64.RawURLEncoding.DecodeString(encoded)
	if err != nil {
		return ErrPoWInvalid
	}
	var p powPayload
	if err := json.Unmarshal(raw, &p); err != nil {
		return ErrPoWInvalid
	}
	if p.ChallengeID == "" || p.Nonce == "" {
		return ErrPoWInvalid
	}

	m.mu.Lock()
	now := m.nowFn().Unix()
	m.mu.Unlock()

	if now > p.ExpiresAt || p.IssuedAt > now+30 {
		return ErrPoWExpired
	}
	if p.Difficulty < minDifficulty || p.Difficulty < MinPoWDifficulty || p.Difficulty > MaxPoWDifficulty {
		return ErrPoWInvalid
	}
	if !VerifyWork(token, solution, p.Difficulty) {
		return ErrPoWInvalid
	}

	m.mu.Lock()
	defer m.mu.Unlock()
	m.evictExpiredLocked(now)
	if _, exists := m.used[p.Nonce]; exists {
		return ErrPoWInvalid
	}
	if len(m.used) >= m.maxCap {
		evict := m.maxCap / 10
		if evict < 1 {
			evict = 1
		}
		for k := range m.used {
			delete(m.used, k)
			evict--
			if evict == 0 {
				break
			}
		}
	}
	m.used[p.Nonce] = p.ExpiresAt
	return nil
}

func (m *PoWManager) evictExpiredLocked(now int64) {
	if len(m.used) < 1000 {
		return
	}
	for k, exp := range m.used {
		if exp < now {
			delete(m.used, k)
		}
	}
}

func (m *PoWManager) sign(encoded string) string {
	h := hmac.New(sha256.New, m.secret)
	h.Write([]byte("course-eval-pow-v1:" + encoded))
	return hex.EncodeToString(h.Sum(nil))
}

func randomHex(n int) string {
	b := make([]byte, n)
	if _, err := io.ReadFull(rand.Reader, b); err != nil {
		panic("crypto/rand failed: " + err.Error())
	}
	return hex.EncodeToString(b)
}

func splitTwo(s string, sep byte) (string, string, bool) {
	for i := 0; i < len(s); i++ {
		if s[i] == sep {
			return s[:i], s[i+1:], i > 0 && i+1 < len(s)
		}
	}
	return "", "", false
}

func VerifyWork(token, solution string, difficulty int) bool {
	if difficulty < 0 || difficulty > 256 {
		return false
	}
	sum := sha256.Sum256([]byte(token + ":" + solution))
	return HasLeadingZeroBits(sum[:], difficulty)
}

func HasLeadingZeroBits(b []byte, bits int) bool {
	fullBytes := bits / 8
	remBits := bits % 8
	if fullBytes > len(b) {
		return false
	}
	for i := 0; i < fullBytes; i++ {
		if b[i] != 0 {
			return false
		}
	}
	if remBits > 0 {
		if fullBytes >= len(b) {
			return false
		}
		mask := byte(0xff) << (8 - remBits)
		if b[fullBytes]&mask != 0 {
			return false
		}
	}
	return true
}

func Solve(token string, difficulty int) (string, error) {
	for i := 0; i < 100_000_000; i++ {
		sol := strconv.Itoa(i)
		if VerifyWork(token, sol, difficulty) {
			return sol, nil
		}
	}
	return "", fmt.Errorf("failed to solve pow within search bound")
}
