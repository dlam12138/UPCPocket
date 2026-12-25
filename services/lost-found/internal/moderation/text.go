package moderation

import (
	"bufio"
	"compress/gzip"
	"embed"
	"fmt"
	"strings"
	"sync"
	"unicode"

	"github.com/dlam12138/UPCPocket/services/lost-found/internal/domain"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/store"
)

//go:embed lexicon/block.txt.gz lexicon/review.txt.gz
var lexiconFS embed.FS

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

// TextMatcher combines an immutable built-in Aho-Corasick dictionary (Sensitive-lexicon, MIT)
// with a hot-reloadable snapshot of custom admin blocked words from SQLite.
type TextMatcher struct {
	baseAC      *acAutomaton
	mu          sync.RWMutex
	blockWords  []string
	reviewWords []string
}

func NewTextMatcher() *TextMatcher {
	return &TextMatcher{}
}

// NewTextMatcherWithBuiltInLexicon loads embedded gzipped block/review word lists and compiles
// them into a single rune-based Aho-Corasick automaton.
func NewTextMatcherWithBuiltInLexicon() (*TextMatcher, int, int, error) {
	blockWords, err := loadGzipWordList("lexicon/block.txt.gz")
	if err != nil {
		return nil, 0, 0, fmt.Errorf("load block lexicon: %w", err)
	}
	reviewWords, err := loadGzipWordList("lexicon/review.txt.gz")
	if err != nil {
		return nil, 0, 0, fmt.Errorf("load review lexicon: %w", err)
	}
	return &TextMatcher{
		baseAC: buildAC(blockWords, reviewWords),
	}, len(blockWords), len(reviewWords), nil
}

func loadGzipWordList(path string) ([]string, error) {
	f, err := lexiconFS.Open(path)
	if err != nil {
		return nil, err
	}
	defer f.Close()
	gr, err := gzip.NewReader(f)
	if err != nil {
		return nil, err
	}
	defer gr.Close()

	var words []string
	sc := bufio.NewScanner(gr)
	sc.Buffer(make([]byte, 0, 16*1024), 1024*1024)
	for sc.Scan() {
		w := strings.TrimSpace(sc.Text())
		if w != "" {
			words = append(words, w)
		}
	}
	if err := sc.Err(); err != nil {
		return nil, err
	}
	return words, nil
}

// Replace atomically swaps the custom SQLite word lists without rebuilding the base automaton.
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
	if m.baseAC == nil && len(blocks) == 0 && len(reviews) == 0 {
		return TextPass
	}

	needReview := false
	for _, raw := range fields {
		norm := NormalizeText(raw)
		if norm == "" {
			continue
		}
		if m.baseAC != nil {
			switch m.baseAC.match(norm) {
			case TextBlock:
				return TextBlock
			case TextReview:
				needReview = true
			}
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
