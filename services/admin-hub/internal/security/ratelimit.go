package security

import (
	"crypto/sha256"
	"encoding/hex"
	"sync"
	"time"
)

type loginEntry struct {
	failures    int
	lockedUntil time.Time
	lastSeen    time.Time
}

// LoginGuard throttles repeated failed logins per key (IP hash or username hash).
type LoginGuard struct {
	maxFailures int
	lockDur     time.Duration
	nowFn       func() time.Time
	mu          sync.Mutex
	entries     map[string]*loginEntry
}

func NewLoginGuard(maxFailures int, lockDur time.Duration) *LoginGuard {
	if maxFailures < 1 {
		maxFailures = 5
	}
	if lockDur <= 0 {
		lockDur = 10 * time.Minute
	}
	return &LoginGuard{
		maxFailures: maxFailures,
		lockDur:     lockDur,
		nowFn:       time.Now,
		entries:     make(map[string]*loginEntry),
	}
}

func (g *LoginGuard) SetClock(nowFn func() time.Time) {
	if nowFn == nil {
		return
	}
	g.mu.Lock()
	g.nowFn = nowFn
	g.mu.Unlock()
}

func (g *LoginGuard) Check(key string) (bool, time.Duration) {
	g.mu.Lock()
	defer g.mu.Unlock()
	now := g.nowFn()
	if e, ok := g.entries[key]; ok {
		if now.Before(e.lockedUntil) {
			return false, e.lockedUntil.Sub(now)
		}
		if e.lockedUntil != (time.Time{}) && !now.Before(e.lockedUntil) {
			delete(g.entries, key)
		}
	}
	return true, 0
}

func (g *LoginGuard) RecordFailure(key string) {
	g.mu.Lock()
	defer g.mu.Unlock()
	now := g.nowFn()
	if len(g.entries) > 1024 {
		for k, e := range g.entries {
			if now.Sub(e.lastSeen) > time.Hour && now.After(e.lockedUntil) {
				delete(g.entries, k)
			}
		}
	}
	e, ok := g.entries[key]
	if !ok {
		e = &loginEntry{}
		g.entries[key] = e
	}
	e.failures++
	e.lastSeen = now
	if e.failures >= g.maxFailures {
		e.lockedUntil = now.Add(g.lockDur)
	}
}

func (g *LoginGuard) RecordSuccess(key string) {
	g.mu.Lock()
	delete(g.entries, key)
	g.mu.Unlock()
}

// HashTokenSHA256 returns the lowercase hex SHA-256 digest used to store opaque session tokens.
func HashTokenSHA256(token string) string {
	sum := sha256.Sum256([]byte(token))
	return hex.EncodeToString(sum[:])
}
