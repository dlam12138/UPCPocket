package textnorm

import "testing"

func TestNormalizeAntiAIEvasion(t *testing.T) {
	cases := []struct {
		name string
		in   string
		want string
	}{
		{"math bold and circled", "𝐕𝕏 加 ⓠ群", "vx加q群"},
		{"fullwidth and zero width", "Ｗ\u200bｅ\u200dＣ\u2060ｈ\ufeffａｔ", "wechat"},
		{"combining marks zalgo", "微\u0301\u0327信\u0308联系\u0300", "微信联系"},
		{"traditional to simplified", "代寫作業聯繫電話免費領獎", "代写作业联系电话免费领奖"},
		{"punctuation separators", "a-b_c.d/e*f!g", "abcdefg"},
		{"empty", "   \u200b\u3000 ", ""},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			got := Normalize(tc.in)
			if got != tc.want {
				t.Fatalf("Normalize(%q) = %q, want %q", tc.in, got, tc.want)
			}
		})
	}
}
