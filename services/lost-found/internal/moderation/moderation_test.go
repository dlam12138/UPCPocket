package moderation

import (
	"context"
	"net/http"
	"net/http/httptest"
	"net/url"
	"path/filepath"
	"sync/atomic"
	"testing"
	"time"

	"github.com/dlam12138/UPCPocket/services/lost-found/internal/domain"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/store"
)

func TestTextMatcherNormalizationAndHotReload(t *testing.T) {
	m := NewTextMatcher()
	m.Replace([]store.BlockedWord{
		{WordNormalized: "办证", Severity: domain.WordSeverityBlock},
		{WordNormalized: "兼职", Severity: domain.WordSeverityReview},
	})

	if got := m.Check("高薪兼 职日结"); got != TextReview {
		t.Fatalf("expected TextReview for spaced keyword, got %s", got)
	}
	if got := m.Check("代办\u200b·证，联系vx"); got != TextBlock {
		t.Fatalf("expected TextBlock for zero-width/punct obfuscation, got %s", got)
	}
	if got := m.Check("丢了一张校园卡"); got != TextPass {
		t.Fatalf("expected TextPass, got %s", got)
	}

	m.Replace([]store.BlockedWord{
		{WordNormalized: "ＡＢＣ", Severity: domain.WordSeverityBlock},
	})
	if got := m.Check("a-b-c"); got != TextBlock {
		t.Fatalf("expected full-width/lowercase normalization match, got %s", got)
	}
}

func TestBuiltInLexiconAndCampusSafeCorpus(t *testing.T) {
	m, blockCount, reviewCount, err := NewTextMatcherWithBuiltInLexicon()
	if err != nil {
		t.Fatalf("load built-in lexicon failed: %v", err)
	}
	if blockCount < 10000 || reviewCount < 5000 {
		t.Fatalf("unexpected lexicon counts: block=%d review=%d", blockCount, reviewCount)
	}

	// Pick one real word from each embedded dictionary to verify wiring without embedding offensive strings in source.
	blockWords, err := loadGzipWordList("lexicon/block.txt.gz")
	if err != nil || len(blockWords) == 0 {
		t.Fatalf("load block words failed: %v", err)
	}
	reviewWords, err := loadGzipWordList("lexicon/review.txt.gz")
	if err != nil || len(reviewWords) == 0 {
		t.Fatalf("load review words failed: %v", err)
	}
	if got := m.Check("前缀" + blockWords[0] + "后缀"); got != TextBlock {
		t.Fatalf("expected TextBlock for built-in block word, got %s", got)
	}
	if got := m.Check("测试 " + reviewWords[0] + " 内容"); got != TextReview {
		t.Fatalf("expected TextReview for built-in review word, got %s", got)
	}

	// Realistic campus lost-and-found posts must all pass cleanly.
	safePosts := []string{
		"捡到唐岛湾南教 101 校园卡一张，已交至服务台",
		"古镇口惟实楼 C2 丢失黑色蓝牙耳机充电仓，请联系微信 abc_1234",
		"图书馆二楼自习室拾获保温杯一个，请到一楼门卫室领取",
		"食堂门口捡到学生证和门禁卡，失主请加 QQ 123456789 认领",
		"昨天下午在操场丢失一把钥匙串，挂有小熊挂件，有拾到者电话 13800001111",
		"今天上午在教学楼丢失白色雨伞，联系 vx: test_user2026",
		"遗失中国石油大学华东校园卡，卡套透明，麻烦联系我归还谢谢",
		"西门外卖柜旁捡到蓝色书包，内有高等数学教材与水杯，暂放宿管阿姨处",
		"东环宿舍楼下捡到一卡通，已放置快递站前台",
		"丢失身份证与银行卡夹子，急需使用，拾到者请联系本人重谢",
		"北教三楼遗失平板电脑保护套，黑色磁吸款",
		"在卓越楼大厅捡到黑色充电宝，线是白色的，请在失物招领处核对领取",
		"寻物启事：12 月 24 日晚上丢失银色手链",
		"失物招领：捡到一串三把钥匙，上面有红色标签",
		"今天中午在餐厅二楼忘拿灰色外套，麻烦联系我",
		"图书馆西侧座位区捡到眼镜一副，已交给前台老师保管",
		"古镇口公寓 6 号楼大厅捡到蓝牙耳机左耳",
		"唐岛湾风雨操场丢失篮球一个，有字迹标记",
		"昨天晚上在南教阶梯教室落下一本英语词典和笔记本",
		"在西教走廊捡到 U 盘一个，暂存学院办公室",
		"遗失黑框近视眼镜，地点在二食堂门口，微信号 upc_student01",
		"捡到白色帆布袋，里面有饭卡、水卡和雨伞",
		"今天上午 10 点在综合楼电梯口拾获棕色钱包",
		"寻物：黑色运动水杯，贴有贴纸，遗失地点体育馆",
		"招领：在停车场旁捡到电动车钥匙一把，暂放东门门卫",
	}
	for _, s := range safePosts {
		if got := m.Check(s); got != TextPass {
			t.Fatalf("expected TextPass for safe campus post %q, got %s", s, got)
		}
	}
}

func TestGuardedImageModeratorCacheQuotaAndTencentMock(t *testing.T) {
	st, err := store.Open(filepath.Join(t.TempDir(), "test.db"))
	if err != nil {
		t.Fatal(err)
	}
	defer st.Close()

	// noop path never consumes quota or calls upstream.
	noop := NewGuardedImageModerator(NoopModerator{}, st, nil)
	if res := noop.Evaluate(context.Background(), []byte("x"), "sha-noop", 1, 1); res.Decision != ImagePass || res.Provider != "noop" {
		t.Fatalf("unexpected noop result: %+v", res)
	}

	var calls atomic.Int32
	mockServer := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		calls.Add(1)
		if r.Header.Get("X-TC-Action") != "ImageModeration" {
			t.Errorf("unexpected action header: %s", r.Header.Get("X-TC-Action"))
		}
		if r.Header.Get("Authorization") == "" {
			t.Errorf("missing TC3 Authorization header")
		}
		switch r.Header.Get("X-Test-Mode") {
		default:
			_, _ = w.Write([]byte(`{"Response":{"Suggestion":"Pass","Label":"Normal"}}`))
		}
	}))
	defer mockServer.Close()

	parsed, _ := url.Parse(mockServer.URL)
	tencent := &TencentIMSModerator{
		SecretID:  "AKIDtest",
		SecretKey: "SECRETtest",
		Endpoint:  parsed.Host,
		Scheme:    parsed.Scheme,
		Client:    mockServer.Client(),
	}

	alerts := 0
	guarded := NewGuardedImageModerator(tencent, st, func(_, _, _ string) { alerts++ })
	now := time.Date(2026, 12, 25, 12, 0, 0, 0, time.UTC)
	guarded.SetClock(func() time.Time { return now })

	// First call invokes upstream and consumes 1 daily quota.
	r1 := guarded.Evaluate(context.Background(), []byte("img1"), "sha1", 1, 10)
	if r1.Decision != ImagePass || calls.Load() != 1 {
		t.Fatalf("expected Pass with 1 call, got %+v calls=%d", r1, calls.Load())
	}

	// Second call with identical SHA hits cache (no second upstream call, no extra quota).
	r2 := guarded.Evaluate(context.Background(), []byte("img1"), "sha1", 1, 10)
	if r2.Decision != ImagePass || calls.Load() != 1 {
		t.Fatalf("expected cache hit with 1 total call, got %+v calls=%d", r2, calls.Load())
	}

	// Third call with a new image exceeds dailyCap=1 and degrades cleanly to REVIEW + alert.
	r3 := guarded.Evaluate(context.Background(), []byte("img2"), "sha2", 1, 10)
	if r3.Decision != ImageReview || r3.Label != "QUOTA_EXCEEDED" || alerts != 1 || calls.Load() != 1 {
		t.Fatalf("expected quota downgrade to REVIEW, got %+v alerts=%d calls=%d", r3, alerts, calls.Load())
	}

	// Aliyun placeholder fails closed to REVIEW via guarded wrapper.
	aliyun := NewGuardedImageModerator(AliyunGreenModerator{Configured: true}, st, nil)
	r4 := aliyun.Evaluate(context.Background(), []byte("img3"), "sha3", 10, 100)
	if r4.Decision != ImageReview {
		t.Fatalf("expected aliyun placeholder to degrade to REVIEW, got %+v", r4)
	}
}
