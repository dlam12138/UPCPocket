package moderation

import (
	"strings"
	"sync"
	"unicode"

	"github.com/dlam12138/UPCPocket/services/lost-found/internal/domain"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/store"
)

// TextOutcome represents the result of normalized blocked-word screening.
type TextOutcome string

const (
	TextPass   TextOutcome = "PASS"
	TextReview TextOutcome = "REVIEW"
	TextBlock  TextOutcome = "BLOCK"
)

// NormalizeText lowercases ASCII, folds full-width ASCII to half-width, and strips whitespace,
// zero-width characters, and common separator punctuation to catch obfuscated terms.
func NormalizeText(raw string) string {
	var b strings.Builder
	b.Grow(len(raw))
	for _, r := range raw {
		// Fold full-width ASCII (U+FF01..U+FF5E) to half-width (U+0021..U+007E).
		if r >= 0xFF01 && r <= 0xFF5E {
			r -= 0xFEE0
		}
		if r == 0x3000 { // ideographic space
			continue
		}
		// Skip whitespace, zero-width / format chars, and punctuation separators.
		if unicode.IsSpace(r) || unicode.Is(unicode.Cf, r) || unicode.IsPunct(r) || unicode.IsSymbol(r) {
			continue
		}
		if r >= 'A' && r <= 'Z' {
			r += 'a' - 'A'
		}
		b.WriteRune(unicode.ToLower(r))
	}
	return b.String()
}

// TextMatcher holds a hot-reloadable snapshot of normalized blocked words.
type TextMatcher struct {
	mu          sync.RWMutex
	blockWords  []string
	reviewWords []string
}

func NewTextMatcher() *TextMatcher {
	return &TextMatcher{}
}

// Replace atomically swaps the in-memory word lists.
func (m *TextMatcher) Replace(words []store.BlockedWord) {
	var blocks, reviews []string
	for _, w := range words {
		norm := NormalizeText(w.WordNormalized)
		if norm == "" {
			continue
		}
		if w.Severity == domain.WordSeverityBlock {
			blocks = append(blocks, norm)
		} else {
			reviews = append(reviews, norm)
		}
	}
	m.mu.Lock()
	m.blockWords = blocks
	m.reviewWords = reviews
	m.mu.Unlock()
}

// Check screens multiple text fields and returns the strictest match outcome.
func (m *TextMatcher) Check(fields ...string) TextOutcome {
	m.mu.RLock()
	blocks := m.blockWords
	reviews := m.reviewWords
	m.mu.RUnlock()
	if len(blocks) == 0 && len(reviews) == 0 {
		return TextPass
	}

	needReview := false
	for _, raw := range fields {
		norm := NormalizeText(raw)
		if norm == "" {
			continue
		}
		for _, w := range blocks {
			if strings.Contains(norm, w) {
				return TextBlock
			}
		}
		if !needReview {
			for _, w := range reviews {
				if strings.Contains(norm, w) {
					needReview = true
					break
				}
			}
		}
	}
	if needReview {
		return TextReview
	}
	return TextPass
}
