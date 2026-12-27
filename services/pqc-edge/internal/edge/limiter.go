package edge

import (
	"container/list"
	"math"
	"sync"
	"time"
)

type bucket struct {
	key        string
	tokens     float64
	lastRefill time.Time
	elem       *list.Element
}

// IPLimiter enforces bounded-memory per-IP token-bucket rate limits and concurrency caps.
type IPLimiter struct {
	mu      sync.Mutex
	maxKeys int
	nowFn   func() time.Time

	buckets map[string]*bucket
	order   *list.List

	inflight    map[string]int
	maxInflight int
}

func NewIPLimiter(maxKeys, maxConcurrentPerIP int) *IPLimiter {
	if maxKeys < 256 {
		maxKeys = 256
	}
	if maxConcurrentPerIP <= 0 {
		maxConcurrentPerIP = 30
	}
	return &IPLimiter{
		maxKeys:     maxKeys,
		nowFn:       time.Now,
		buckets:     make(map[string]*bucket),
		order:       list.New(),
		inflight:    make(map[string]int),
		maxInflight: maxConcurrentPerIP,
	}
}

func (l *IPLimiter) SetClock(fn func() time.Time) {
	l.mu.Lock()
	defer l.mu.Unlock()
	if fn != nil {
		l.nowFn = fn
	}
}

func (l *IPLimiter) AcquireInflight(ip string) bool {
	l.mu.Lock()
	defer l.mu.Unlock()
	cur := l.inflight[ip]
	if cur >= l.maxInflight {
		return false
	}
	l.inflight[ip] = cur + 1
	return true
}

func (l *IPLimiter) ReleaseInflight(ip string) {
	l.mu.Lock()
	defer l.mu.Unlock()
	cur := l.inflight[ip]
	if cur <= 1 {
		delete(l.inflight, ip)
	} else {
		l.inflight[ip] = cur - 1
	}
}

func (l *IPLimiter) Allow(ruleName, ip string, perMinute, burst int) (bool, int) {
	if perMinute <= 0 {
		return true, 0
	}
	if burst <= 0 {
		burst = perMinute
	}
	key := ruleName + "\x00" + ip
	ratePerSec := float64(perMinute) / 60.0
	capTokens := float64(burst)

	l.mu.Lock()
	defer l.mu.Unlock()
	now := l.nowFn()
	b, ok := l.buckets[key]
	if !ok {
		if len(l.buckets) >= l.maxKeys {
			if back := l.order.Back(); back != nil {
				oldKey := back.Value.(string)
				l.order.Remove(back)
				delete(l.buckets, oldKey)
			}
		}
		b = &bucket{key: key, tokens: capTokens, lastRefill: now}
		b.elem = l.order.PushFront(key)
		l.buckets[key] = b
	} else {
		l.order.MoveToFront(b.elem)
		if elapsed := now.Sub(b.lastRefill).Seconds(); elapsed > 0 {
			b.tokens += elapsed * ratePerSec
			if b.tokens > capTokens {
				b.tokens = capTokens
			}
			b.lastRefill = now
		}
	}
	if b.tokens >= 1.0 {
		b.tokens -= 1.0
		return true, 0
	}
	wait := int(math.Ceil((1.0 - b.tokens) / ratePerSec))
	if wait < 1 {
		wait = 1
	}
	return false, wait
}
