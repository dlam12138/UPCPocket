package security

import (
	"container/list"
	"math"
	"sync"
	"time"
)

// Rule defines a token-bucket rate limit rule.
type Rule struct {
	Name   string
	Limit  int
	Window time.Duration
}

type bucketEntry struct {
	key        string
	tokens     float64
	lastRefill time.Time
	elem       *list.Element
}

// RateLimiter implements a bounded-memory LRU token-bucket limiter.
type RateLimiter struct {
	mu      sync.Mutex
	maxKeys int
	entries map[string]*bucketEntry
	order   *list.List // front = most recently used
	nowFn   func() time.Time
}

func NewRateLimiter(maxKeys int) *RateLimiter {
	if maxKeys < 128 {
		maxKeys = 128
	}
	return &RateLimiter{
		maxKeys: maxKeys,
		entries: make(map[string]*bucketEntry),
		order:   list.New(),
		nowFn:   time.Now,
	}
}

func (l *RateLimiter) SetClock(nowFn func() time.Time) {
	l.mu.Lock()
	defer l.mu.Unlock()
	l.nowFn = nowFn
}

// Allow consumes one token for (rule, identityKey). When rejected it returns retryAfter > 0.
func (l *RateLimiter) Allow(rule Rule, identityKey string) (bool, time.Duration) {
	if rule.Limit <= 0 || rule.Window <= 0 {
		return true, 0
	}
	key := rule.Name + "\x00" + identityKey
	ratePerSec := float64(rule.Limit) / rule.Window.Seconds()
	capacity := float64(rule.Limit)

	l.mu.Lock()
	defer l.mu.Unlock()
	now := l.nowFn()
	entry, ok := l.entries[key]
	if !ok {
		if len(l.entries) >= l.maxKeys {
			back := l.order.Back()
			if back != nil {
				oldKey := back.Value.(string)
				l.order.Remove(back)
				delete(l.entries, oldKey)
			}
		}
		entry = &bucketEntry{
			key:        key,
			tokens:     capacity,
			lastRefill: now,
		}
		entry.elem = l.order.PushFront(key)
		l.entries[key] = entry
	} else {
		l.order.MoveToFront(entry.elem)
		elapsed := now.Sub(entry.lastRefill).Seconds()
		if elapsed > 0 {
			entry.tokens += elapsed * ratePerSec
			if entry.tokens > capacity {
				entry.tokens = capacity
			}
			entry.lastRefill = now
		}
	}

	if entry.tokens >= 1.0 {
		entry.tokens -= 1.0
		return true, 0
	}
	deficit := 1.0 - entry.tokens
	waitSec := deficit / ratePerSec
	retry := time.Duration(math.Ceil(waitSec)) * time.Second
	if retry < time.Second {
		retry = time.Second
	}
	return false, retry
}

type loginAttempt struct {
	failures    int
	lockedUntil time.Time
	lastSeen    time.Time
}

// LoginGuard throttles repeated failed admin sign-in attempts per hashed source IP.
type LoginGuard struct {
	mu           sync.Mutex
	maxFailures  int
	lockDuration time.Duration
	maxKeys      int
	records      map[string]*loginAttempt
	nowFn        func() time.Time
}

func NewLoginGuard(maxFailures int, lockDuration time.Duration) *LoginGuard {
	if maxFailures < 1 {
		maxFailures = 5
	}
	if lockDuration <= 0 {
		lockDuration = 15 * time.Minute
	}
	return &LoginGuard{
		maxFailures:  maxFailures,
		lockDuration: lockDuration,
		maxKeys:      4096,
		records:      make(map[string]*loginAttempt),
		nowFn:        time.Now,
	}
}

func (g *LoginGuard) SetClock(nowFn func() time.Time) {
	g.mu.Lock()
	defer g.mu.Unlock()
	g.nowFn = nowFn
}

// Check returns true if the source is currently allowed to attempt login.
func (g *LoginGuard) Check(ipHash string) (bool, time.Duration) {
	g.mu.Lock()
	defer g.mu.Unlock()
	rec, ok := g.records[ipHash]
	if !ok {
		return true, 0
	}
	now := g.nowFn()
	if now.Before(rec.lockedUntil) {
		retry := time.Duration(math.Ceil(rec.lockedUntil.Sub(now).Seconds())) * time.Second
		if retry < time.Second {
			retry = time.Second
		}
		return false, retry
	}
	return true, 0
}

// RecordFailure increments failure count and locks the source once maxFailures is reached.
func (g *LoginGuard) RecordFailure(ipHash string) {
	g.mu.Lock()
	defer g.mu.Unlock()
	now := g.nowFn()
	if len(g.records) >= g.maxKeys {
		for k, v := range g.records {
			if now.After(v.lockedUntil) && now.Sub(v.lastSeen) > g.lockDuration {
				delete(g.records, k)
			}
		}
		if len(g.records) >= g.maxKeys {
			for k := range g.records {
				delete(g.records, k)
				break
			}
		}
	}
	rec, ok := g.records[ipHash]
	if !ok || (now.After(rec.lockedUntil) && !rec.lockedUntil.IsZero()) {
		rec = &loginAttempt{}
		g.records[ipHash] = rec
	}
	rec.failures++
	rec.lastSeen = now
	if rec.failures >= g.maxFailures {
		rec.lockedUntil = now.Add(g.lockDuration)
	}
}

// RecordSuccess clears failure state for the source.
func (g *LoginGuard) RecordSuccess(ipHash string) {
	g.mu.Lock()
	defer g.mu.Unlock()
	delete(g.records, ipHash)
}
