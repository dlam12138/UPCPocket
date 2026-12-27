package textnorm

import (
	"strings"
	"unicode"

	"golang.org/x/text/unicode/norm"
)

// tradToSimp folds high-frequency Traditional Chinese characters used in
// moderation evasion into their Simplified equivalents.
var tradToSimp = map[rune]rune{
	'罵': '骂', '滾': '滚', '廢': '废', '騙': '骗', '賭': '赌', '槍': '枪', '殺': '杀',
	'黃': '黄', '賣': '卖', '買': '买', '寫': '写', '課': '课', '試': '试', '網': '网',
	'聯': '联', '繫': '系', '電': '电', '話': '话', '號': '号', '錢': '钱', '辦': '办',
	'證': '证', '學': '学', '師': '师', '評': '评', '論': '论', '舉': '举', '報': '报',
	'惡': '恶', '醜': '丑', '賤': '贱', '雞': '鸡', '雜': '杂', '種': '种', '殘': '残',
	'瘋': '疯', '幹': '干', '媽': '妈', '爺': '爷', '孫': '孙', '黨': '党', '國': '国',
	'軍': '军', '獄': '狱', '藥': '药', '煙': '烟', '騷': '骚', '蕩': '荡', '姦': '奸',
	'搶': '抢', '盜': '盗', '詐': '诈', '賄': '贿', '貪': '贪', '幫': '帮', '會': '会',
	'團': '团', '傳': '传', '銷': '销', '貸': '贷', '單': '单', '職': '职', '廣': '广',
	'碼': '码', '掃': '扫', '鏈': '链', '點': '点', '擊': '击', '費': '费', '領': '领',
	'獎': '奖', '賺': '赚', '紅': '红', '轉': '转', '賬': '账', '戶': '户', '個': '个',
	'隱': '隐', '係': '系', '為': '为', '無': '无', '這': '这', '說': '说', '請': '请',
	'發': '发', '現': '现', '給': '给', '過': '过', '門': '门', '開': '开', '關': '关',
	'機': '机', '訊': '讯', '體': '体', '認': '认', '識': '识', '腦': '脑', '書': '书',
	'業': '业', '專': '专', '題': '题', '紙': '纸', '條': '条', '區': '区', '處': '处',
	'員': '员', '價': '价', '萬': '万', '億': '亿', '贏': '赢', '賠': '赔', '銀': '银',
	'匯': '汇', '寶': '宝', '幣': '币', '穩': '稳', '進': '进', '來': '来', '時': '时',
	'間': '间', '長': '长', '動': '动', '實': '实', '產': '产', '與': '与', '經': '经',
	'頭': '头', '還': '还', '讓': '让', '們': '们', '對': '对', '從': '从', '樣': '样',
	'應': '应', '該': '该', '義': '义', '務': '务', '場': '场', '線': '线', '總': '总',
	'結': '结', '圖': '图', '變': '变', '異': '异', '偽': '伪', '擾': '扰', '亂': '乱',
	'鬧': '闹', '誹': '诽', '謗': '谤', '脅': '胁', '毆': '殴', '傷': '伤', '襲': '袭',
	'穢': '秽', '癮': '瘾', '販': '贩', '洩': '泄', '窺': '窥',
}

// Normalize collapses NFKC compatibility variants (math bold, circled chars, fullwidth),
// strips whitespace, format/zero-width chars, combining marks (Zalgo/tone accents),
// punctuation, and symbols, folds common Traditional Chinese variants to Simplified,
// and lowercases the result.
func Normalize(raw string) string {
	if raw == "" {
		return ""
	}
	folded := norm.NFKC.String(raw)
	var b strings.Builder
	b.Grow(len(folded))
	for _, r := range folded {
		if unicode.IsSpace(r) ||
			unicode.Is(unicode.Cf, r) ||
			unicode.Is(unicode.Mn, r) ||
			unicode.Is(unicode.Mc, r) ||
			unicode.Is(unicode.Me, r) ||
			unicode.IsPunct(r) ||
			unicode.IsSymbol(r) {
			continue
		}
		if s, ok := tradToSimp[r]; ok {
			r = s
		}
		if r >= 'A' && r <= 'Z' {
			r += 'a' - 'A'
		}
		b.WriteRune(unicode.ToLower(r))
	}
	return b.String()
}
