package moderation

import (
	"context"
	"path/filepath"
	"testing"

	"github.com/dlam12138/UPCPocket/services/dining/internal/domain"
	"github.com/dlam12138/UPCPocket/services/dining/internal/store"
)

func TestTextMatcherBuiltInAndHotWords(t *testing.T) {
	m, blockCnt, reviewCnt, err := NewTextMatcherWithBuiltInLexicon()
	if err != nil {
		t.Fatalf("load built-in lexicon: %v", err)
	}
	if blockCnt == 0 || reviewCnt == 0 {
		t.Fatalf("expected non-empty lexicon, got block=%d review=%d", blockCnt, reviewCnt)
	}
	if got := m.Check("珠山餐厅二楼骨汤面很香，出餐挺快的。"); got != TextPass {
		t.Fatalf("expected normal dining review to pass, got %v", got)
	}
	m.Replace([]store.BlockedWord{
		{WordNormalized: "测试违禁词", Severity: domain.WordSeverityBlock},
		{WordNormalized: "人工复核词", Severity: domain.WordSeverityReview},
	})
	if got := m.Check("测 试・违禁词"); got != TextBlock {
		t.Fatalf("expected obfuscated hot block word rejected, got %v", got)
	}
	if got := m.Check("人工复核词很奇怪"); got != TextReview {
		t.Fatalf("expected hot review word queued, got %v", got)
	}
}

func TestGuardedImageModeratorFallback(t *testing.T) {
	st, err := store.Open(filepath.Join(t.TempDir(), "dining.db"))
	if err != nil {
		t.Fatalf("open store: %v", err)
	}
	defer func() { _ = st.Close() }()

	gNoop := NewGuardedImageModerator(NoopModerator{}, st, nil)
	if res := gNoop.Evaluate(context.Background(), []byte("x"), "sha1", 10, 100); res.Decision != ImagePass {
		t.Fatalf("noop should pass, got %+v", res)
	}

	gAli := NewGuardedImageModerator(AliyunGreenModerator{Configured: false}, st, nil)
	if res := gAli.Evaluate(context.Background(), []byte("x"), "sha2", 10, 100); res.Decision != ImageReview {
		t.Fatalf("unconfigured aliyun_green must fail-closed to REVIEW, got %+v", res)
	}
}
