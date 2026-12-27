package moderation

import (
	"bufio"
	"compress/gzip"
	"embed"
	"fmt"
	"strings"
	"sync"
	"unicode"

	"github.com/dlam12138/UPCPocket/services/course-eval/internal/domain"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/store"
)

//go:embed lexicon/block.txt.gz lexicon/review.txt.gz
var lexiconFS embed.FS

type TextOutcome string

const (
	TextPass   TextOutcome = "PASS"
	TextReview TextOutcome = "REVIEW"
	TextBlock  TextOutcome = "BLOCK"
)

func NormalizeText(raw string) string {
	var b strings.Builder
	b.Grow(len(raw))
	for _, r := range raw {
		if r >= 0xFF01 && r <= 0xFF5E {
			r -= 0xFEE0
		}
		if r == 0x3000 {
			continue
		}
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

type TextMatcher struct {
	baseAC      *acAutomaton
	mu          sync.RWMutex
	blockWords  []string
	reviewWords []string
}

func NewTextMatcher() *TextMatcher {
	return &TextMatcher{}
}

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
