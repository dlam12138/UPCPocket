package com.upcpocket.app.ui.home

import java.time.LocalDate
import java.time.Month
import java.time.temporal.ChronoUnit
import kotlin.random.Random

internal enum class HomeHeroFestival(
    val poems: List<String>,
) {
    NEW_YEAR_DAY(
        listOf(
            "爆竹声中一岁除，春风送暖入屠苏。",
            "律回岁晚冰霜少，春到人间草木知。",
            "历添新岁月，春满旧山河。",
        ),
    ),
    CHUXI(
        listOf(
            "一夜连双岁，五更分二年。",
            "共欢新故岁，迎送一宵中。",
            "儿童强不睡，相守夜欢哗。",
        ),
    ),
    SPRING_FESTIVAL(
        listOf(
            "千门万户曈曈日，总把新桃换旧符。",
            "愿得长如此，年年物候新。",
            "春风得意马蹄疾，一日看尽长安花。",
        ),
    ),
    LANTERN_FESTIVAL(
        listOf(
            "东风夜放花千树，更吹落、星如雨。",
            "火树银花合，星桥铁锁开。",
            "去年元夜时，花市灯如昼。",
        ),
    ),
    QINGMING(
        listOf(
            "清明时节雨纷纷，路上行人欲断魂。",
            "梨花风起正清明，游子寻春半出城。",
            "况是清明好天气，不妨游衍莫忘归。",
        ),
    ),
    LABOR_DAY(
        listOf(
            "昼出耘田夜绩麻，村庄儿女各当家。",
            "采得百花成蜜后，为谁辛苦为谁甜。",
            "纸上得来终觉浅，绝知此事要躬行。",
        ),
    ),
    YOUTH_DAY(
        listOf(
            "恰同学少年，风华正茂。",
            "长风破浪会有时，直挂云帆济沧海。",
            "大鹏一日同风起，扶摇直上九万里。",
        ),
    ),
    DRAGON_BOAT(
        listOf(
            "粽包分两髻，艾束著危冠。",
            "节分端午自谁言，万古传闻为屈原。",
            "彩线轻缠红玉臂，小符斜挂绿云鬟。",
        ),
    ),
    QIXI(
        listOf(
            "两情若是久长时，又岂在朝朝暮暮。",
            "天阶夜色凉如水，卧看牵牛织女星。",
            "金风玉露一相逢，便胜却人间无数。",
        ),
    ),
    TEACHERS_DAY(
        listOf(
            "随风潜入夜，润物细无声。",
            "春蚕到死丝方尽，蜡炬成灰泪始干。",
            "落红不是无情物，化作春泥更护花。",
            "令公桃李满天下，何用堂前更种花。",
        ),
    ),
    MID_AUTUMN(
        listOf(
            "但愿人长久，千里共婵娟。",
            "海上生明月，天涯共此时。",
            "今夜月明人尽望，不知秋思落谁家。",
            "明月几时有，把酒问青天。",
        ),
    ),
    NATIONAL_DAY(
        listOf(
            "江山如此多娇，引无数英雄竞折腰。",
            "喜看稻菽千重浪，遍地英雄下夕烟。",
            "红日初升，其道大光；河出伏流，一泻汪洋。",
        ),
    ),
    DOUBLE_NINTH(
        listOf(
            "遥知兄弟登高处，遍插茱萸少一人。",
            "待到重阳日，还来就菊花。",
            "人生易老天难老，岁岁重阳。",
        ),
    ),
    WINTER_SOLSTICE(
        listOf(
            "天时人事日相催，冬至阳生春又来。",
            "岸容待腊将舒柳，山意冲寒欲放梅。",
            "绿蚁新醅酒，红泥小火炉。",
        ),
    ),
    LABA(
        listOf(
            "腊日常年暖尚遥，今年腊日冻全消。",
            "今朝佛粥更相馈，反觉江村节物新。",
        ),
    ),
}

internal enum class HomeHeroSeason {
    SPRING,
    SUMMER,
    AUTUMN,
    WINTER,
}

private data class HeroPoemEntry(
    val text: String,
    val season: HomeHeroSeason? = null,
)

private const val SEASON_MATCH_WEIGHT = 5
private const val PERIOD_MATCH_WEIGHT = 3
private const val BASE_POEM_WEIGHT = 1

internal fun homeHeroSeason(date: LocalDate): HomeHeroSeason =
    when (date.month) {
        Month.MARCH, Month.APRIL, Month.MAY -> HomeHeroSeason.SPRING
        Month.JUNE, Month.JULY, Month.AUGUST -> HomeHeroSeason.SUMMER
        Month.SEPTEMBER, Month.OCTOBER, Month.NOVEMBER -> HomeHeroSeason.AUTUMN
        Month.DECEMBER, Month.JANUARY, Month.FEBRUARY -> HomeHeroSeason.WINTER
    }

private val GENERAL_HERO_POEMS = listOf(
    "海内存知己，天涯若比邻。",
    "山重水复疑无路，柳暗花明又一村。",
    "问渠那得清如许？为有源头活水来。",
    "读书不觉已春深，一寸光阴一寸金。",
    "黑发不知勤学早，白首方悔读书迟。",
    "博观而约取，厚积而薄发。",
    "长风破浪会有时，直挂云帆济沧海。",
    "会当凌绝顶，一览众山小。",
    "仰天大笑出门去，我辈岂是蓬蒿人。",
    "千磨万击还坚劲，任尔东西南北风。",
    "不畏浮云遮望眼，自缘身在最高层。",
    "莫愁前路无知己，天下谁人不识君。",
    "竹杖芒鞋轻胜马，谁怕？一蓑烟雨任平生。",
    "回首向来萧瑟处，归去，也无风雨也无晴。",
    "行到水穷处，坐看云起时。",
    "醉后不知天在水，满船清梦压星河。",
    "山光悦鸟性，潭影空人心。",
    "欲穷千里目，更上一层楼。",
    "沉舟侧畔千帆过，病树前头万木春。",
    "旧书不厌百回读，熟读深思子自知。",
    "少年易老学难成，一寸光阴不可轻。",
    "江流天地外，山色有无中。",
    "清风徐来，水波不兴。",
    "天生我材必有用，千金散尽还复来。",
    "老骥伏枥，志在千里；烈士暮年，壮心不已。",
    "少壮不努力，老大徒伤悲。",
    "盛年不重来，一日难再晨。",
    "及时当勉励，岁月不待人。",
    "青春须早为，岂能长少年。",
    "劝君莫惜金缕衣，劝君惜取少年时。",
    "三更灯火五更鸡，正是男儿读书时。",
    "书山有路勤为径，学海无涯苦作舟。",
    "粗缯大布裹生涯，腹有诗书气自华。",
    "读书破万卷，下笔如有神。",
    "发奋识遍天下字，立志读尽人间书。",
    "立志宜思真品格，读书须尽苦功夫。",
    "天行健，君子以自强不息。",
    "路漫漫其修远兮，吾将上下而求索。",
    "穷且益坚，不坠青云之志。",
    "不积跬步，无以至千里；不积小流，无以成江海。",
    "锲而不舍，金石可镂。",
    "非淡泊无以明志，非宁静无以致远。",
    "业精于勤，荒于嬉；行成于思，毁于随。",
    "海阔凭鱼跃，天高任鸟飞。",
    "乘风好去，长空万里，直下看山河。",
    "九万里风鹏正举。风休住，蓬舟吹取三山去！",
    "须知少日拏云志，曾许人间第一流。",
    "十年磨一剑，霜刃未曾试。",
    "桐花万里丹山路，雏凤清于老凤声。",
    "江山代有才人出，各领风骚数百年。",
    "看似寻常最奇崛，成如容易却艰辛。",
    "追风赶月莫停留，平芜尽处是春山。",
    "咬定青山不放松，立根原在破岩中。",
    "不要人夸好颜色，只留清气满乾坤。",
    "莫听穿林打叶声，何妨吟啸且徐行。",
    "谁道人生无再少？门前流水尚能西！",
    "且将新火试新茶，诗酒趁年华。",
    "宣父犹能畏后生，丈夫未可轻年少。",
    "试玉要烧三日满，辨材须待七年期。",
    "海纳百川，有容乃大；壁立千仞，无欲则刚。",
    "世上无难事，只要肯登攀。",
    "雄关漫道真如铁，而今迈步从头越。",
    "日拱一卒无有尽，功不唐捐终入海。",
    "莫等闲，白了少年头，空悲切。",
    "博学之，审问之，慎思之，明辨之，笃行之。",
    "千淘万漉虽辛苦，吹尽狂沙始到金。",
    "苔花如米小，也学牡丹开。",
    "读书切戒在慌忙，涵泳工夫兴味长。",
    "志之所趋，无远弗届，穷山距海，不能限也。",
    "山高自有客行路，水深自有渡船人。",
    "历尽天华成此景，人间万事出艰辛。",
    "少年心事当拏云，谁念幽寒坐呜咽。",
    "不经一番寒彻骨，怎得梅花扑鼻香。",
)

private val SEASON_HERO_POEMS = mapOf(
    HomeHeroSeason.SPRING to listOf(
        "等闲识得东风面，万紫千红总是春。",
        "好雨知时节，当春乃发生。",
        "人间四月芳菲尽，山寺桃花始盛开。",
        "春风又绿江南岸，明月何时照我还。",
        "天街小雨润如酥，草色遥看近却无。",
        "几处早莺争暖树，谁家新燕啄春泥。",
        "最是一年春好处，绝胜烟柳满皇都。",
        "竹外桃花三两枝，春江水暖鸭先知。",
        "碧玉妆成一树高，万条垂下绿丝绦。",
        "草长莺飞二月天，拂堤杨柳醉春烟。",
        "沾衣欲湿杏花雨，吹面不寒杨柳风。",
        "春色满园关不住，一枝红杏出墙来。",
        "乱花渐欲迷人眼，浅草才能没马蹄。",
        "阳春布德泽，万物生光辉。",
        "渭城朝雨浥轻尘，客舍青青柳色新。",
        "若到江南赶上春，千万和春住。",
        "春风如贵客，一到便繁华。",
        "燕草如碧丝，秦桑低绿枝。",
    ),
    HomeHeroSeason.SUMMER to listOf(
        "小荷才露尖尖角，早有蜻蜓立上头。",
        "接天莲叶无穷碧，映日荷花别样红。",
        "稻花香里说丰年，听取蛙声一片。",
        "泉眼无声惜细流，树阴照水爱晴柔。",
        "明月别枝惊鹊，清风半夜鸣蝉。",
        "黄梅时节家家雨，青草池塘处处蛙。",
        "水晶帘动微风起，满架蔷薇一院香。",
        "连雨不知春去，一晴方觉夏深。",
        "芳菲歇去何须恨，夏木阴阴正可人。",
        "微雨过，小荷翻，榴花开欲燃。",
        "荷风送香气，竹露滴清响。",
        "竹深树密虫鸣处，时有微凉不是风。",
        "更无柳絮因风起，惟有葵花向日倾。",
        "力尽不知热，但惜夏日长。",
        "绿槐高柳咽新蝉，薰风初入弦。",
        "散发乘夕凉，开轩卧闲敞。",
        "过雨荷花满院香，沈李浮瓜冰雪凉。",
        "夏条绿已密，朱萼缀明鲜。",
    ),
    HomeHeroSeason.AUTUMN to listOf(
        "采菊东篱下，悠然见南山。",
        "空山新雨后，天气晚来秋。",
        "明月松间照，清泉石上流。",
        "落霞与孤鹜齐飞，秋水共长天一色。",
        "晴空一鹤排云上，便引诗情到碧霄。",
        "停车坐爱枫林晚，霜叶红于二月花。",
        "自古逢秋悲寂寥，我言秋日胜春朝。",
        "一年好景君须记，最是橙黄橘绿时。",
        "山明水净夜来霜，数树深红出浅黄。",
        "湖光秋月两相和，潭面无风镜未磨。",
        "银烛秋光冷画屏，轻罗小扇扑流萤。",
        "树树皆秋色，山山唯落晖。",
        "长风万里送秋雁，对此可以酣高楼。",
        "不是花中偏爱菊，此花开尽更无花。",
        "秋阴不散霜飞晚，留得枯荷听雨声。",
        "落木千山天远大，澄江一道月分明。",
        "桂子月中落，天香云外飘。",
        "秋水才深四五尺，野航恰受两三人。",
    ),
    HomeHeroSeason.WINTER to listOf(
        "宝剑锋从磨砺出，梅花香自苦寒来。",
        "疏影横斜水清浅，暗香浮动月黄昏。",
        "忽如一夜春风来，千树万树梨花开。",
        "墙角数枝梅，凌寒独自开。",
        "孤舟蓑笠翁，独钓寒江雪。",
        "晚来天欲雪，能饮一杯无？",
        "千山鸟飞绝，万径人踪灭。",
        "梅须逊雪三分白，雪却输梅一段香。",
        "柴门闻犬吠，风雪夜归人。",
        "白雪却嫌春色晚，故穿庭树作飞花。",
        "北风卷地白草折，胡天八月即飞雪。",
        "晨起开门雪满山，雪晴云淡日光寒。",
        "已是悬崖百丈冰，犹有花枝俏。",
        "终南阴岭秀，积雪浮云端。",
        "六出飞花入户时，坐看青竹变琼枝。",
        "冻笔新诗懒写，寒炉美酒时温。",
        "草枯鹰眼疾，雪尽马蹄轻。",
        "数点梅花天地心。",
    ),
)

private val PERIOD_EXTRA_POEMS = mapOf(
    HomeDayPeriod.MORNING to listOf(
        HeroPoemEntry("春眠不觉晓，处处闻啼鸟。", season = HomeHeroSeason.SPRING),
        HeroPoemEntry("晨兴理荒秽，带月荷锄归。"),
        HeroPoemEntry("日出江花红胜火，春来江水绿如蓝。", season = HomeHeroSeason.SPRING),
        HeroPoemEntry("朝辞白帝彩云间，千里江陵一日还。"),
        HeroPoemEntry("一日之计在于晨，一年之计在于春。", season = HomeHeroSeason.SPRING),
        HeroPoemEntry("鸡声茅店月，人迹板桥霜。", season = HomeHeroSeason.AUTUMN),
    ),
    HomeDayPeriod.NOON to listOf(
        HeroPoemEntry("绿树阴浓夏日长，楼台倒影入池塘。", season = HomeHeroSeason.SUMMER),
        HeroPoemEntry("晴日暖风生麦气，绿阴幽草胜花时。", season = HomeHeroSeason.SUMMER),
        HeroPoemEntry("水光潋滟晴方好，山色空蒙雨亦奇。"),
        HeroPoemEntry("日午树阴正，独吟池上亭。"),
        HeroPoemEntry("日中万事静，竹影扫阶尘。"),
    ),
    HomeDayPeriod.AFTERNOON to listOf(
        HeroPoemEntry("一道残阳铺水中，半江瑟瑟半江红。", season = HomeHeroSeason.AUTUMN),
        HeroPoemEntry("山气日夕佳，飞鸟相与还。"),
        HeroPoemEntry("大漠孤烟直，长河落日圆。"),
        HeroPoemEntry("莫道桑榆晚，为霞尚满天。"),
        HeroPoemEntry("余霞散成绮，澄江静如练。"),
    ),
    HomeDayPeriod.NIGHT to listOf(
        HeroPoemEntry("海上生明月，天涯共此时。"),
        HeroPoemEntry("星垂平野阔，月涌大江流。"),
        HeroPoemEntry("野旷天低树，江清月近人。"),
        HeroPoemEntry("月出惊山鸟，时鸣春涧中。", season = HomeHeroSeason.SPRING),
        HeroPoemEntry("人闲桂花落，夜静春山空。", season = HomeHeroSeason.SPRING),
        HeroPoemEntry("露从今夜白，月是故乡明。", season = HomeHeroSeason.AUTUMN),
    ),
)

internal fun selectHomeHeroPoem(
    date: LocalDate,
    period: HomeDayPeriod,
    random: Random = Random.Default,
): String {
    val festivals = homeHeroFestivals(date)
    if (festivals.isNotEmpty()) {
        val festivalPool = festivals.flatMap { it.poems }
        return festivalPool[random.nextInt(festivalPool.size)]
    }

    val weightedPool = buildWeightedRegularPoemPool(
        season = homeHeroSeason(date),
        period = period,
    )
    return pickWeightedPoem(weightedPool, random)
}

internal fun seasonHeroPoems(season: HomeHeroSeason): List<String> =
    SEASON_HERO_POEMS[season].orEmpty()

internal fun allRegularHeroPoems(): List<String> =
    GENERAL_HERO_POEMS +
        SEASON_HERO_POEMS.values.flatten() +
        PERIOD_EXTRA_POEMS.values.flatten().map { it.text }

private fun buildWeightedRegularPoemPool(
    season: HomeHeroSeason,
    period: HomeDayPeriod,
): List<Pair<String, Int>> = buildList {
    GENERAL_HERO_POEMS.forEach { poem ->
        add(poem to BASE_POEM_WEIGHT)
    }
    SEASON_HERO_POEMS.forEach { (poemSeason, poems) ->
        val weight = if (poemSeason == season) SEASON_MATCH_WEIGHT else BASE_POEM_WEIGHT
        poems.forEach { poem ->
            add(poem to weight)
        }
    }
    PERIOD_EXTRA_POEMS[period].orEmpty().forEach { entry ->
        val weight = when (entry.season) {
            season -> SEASON_MATCH_WEIGHT + PERIOD_MATCH_WEIGHT - BASE_POEM_WEIGHT
            null -> PERIOD_MATCH_WEIGHT
            else -> BASE_POEM_WEIGHT
        }
        add(entry.text to weight)
    }
}

private fun pickWeightedPoem(
    weightedPool: List<Pair<String, Int>>,
    random: Random,
): String {
    val totalWeight = weightedPool.sumOf { it.second }
    var ticket = random.nextInt(totalWeight)
    for ((poem, weight) in weightedPool) {
        if (ticket < weight) return poem
        ticket -= weight
    }
    return weightedPool.last().first
}

internal fun homeHeroFestivals(date: LocalDate): List<HomeHeroFestival> = buildList {
    val lunarToday = toLunarDate(date)
    val lunarTomorrow = toLunarDate(date.plusDays(1))

    if (lunarTomorrow != null && !lunarTomorrow.isLeap && lunarTomorrow.month == 1 && lunarTomorrow.day == 1) {
        add(HomeHeroFestival.CHUXI)
    }
    if (lunarToday != null && !lunarToday.isLeap) {
        when (lunarToday.month to lunarToday.day) {
            1 to 1 -> add(HomeHeroFestival.SPRING_FESTIVAL)
            1 to 15 -> add(HomeHeroFestival.LANTERN_FESTIVAL)
            5 to 5 -> add(HomeHeroFestival.DRAGON_BOAT)
            7 to 7 -> add(HomeHeroFestival.QIXI)
            8 to 15 -> add(HomeHeroFestival.MID_AUTUMN)
            9 to 9 -> add(HomeHeroFestival.DOUBLE_NINTH)
            12 to 8 -> add(HomeHeroFestival.LABA)
        }
    }

    when (date.month to date.dayOfMonth) {
        Month.JANUARY to 1 -> add(HomeHeroFestival.NEW_YEAR_DAY)
        Month.MAY to 1 -> add(HomeHeroFestival.LABOR_DAY)
        Month.MAY to 4 -> add(HomeHeroFestival.YOUTH_DAY)
        Month.SEPTEMBER to 10 -> add(HomeHeroFestival.TEACHERS_DAY)
        Month.OCTOBER to 1 -> add(HomeHeroFestival.NATIONAL_DAY)
    }

    if (date == qingmingDate(date.year)) {
        add(HomeHeroFestival.QINGMING)
    }
    if (date == winterSolsticeDate(date.year)) {
        add(HomeHeroFestival.WINTER_SOLSTICE)
    }
}

private fun qingmingDate(year: Int): LocalDate? {
    if (year !in 2000..2099) return null
    val y = year % 100
    val day = (y * 0.2422 + 4.81).toInt() - y / 4
    return LocalDate.of(year, Month.APRIL, day)
}

private fun winterSolsticeDate(year: Int): LocalDate? {
    if (year !in 2000..2099) return null
    if (year == 2021) return LocalDate.of(2021, Month.DECEMBER, 21)
    val y = year % 100
    val day = (y * 0.2422 + 21.94).toInt() - y / 4
    return LocalDate.of(year, Month.DECEMBER, day)
}

internal data class LunarDate(
    val year: Int,
    val month: Int,
    val day: Int,
    val isLeap: Boolean,
)

private val LUNAR_BASE_DATE: LocalDate = LocalDate.of(2000, 2, 5)
private const val LUNAR_MIN_YEAR = 2000
private const val LUNAR_MAX_YEAR = 2100

// 2000-2100 农历编码表（低4位为闰月月序，0x10000为闰月大月，0x8000..0x0010依次为1..12月大小）。
private val LUNAR_INFO_2000_2100 = intArrayOf(
    0x0c960, 0x0d954, 0x0d4a0, 0x0da50, 0x07552, 0x056a0, 0x0abb7, 0x025d0, 0x092d0, 0x0cab5,
    0x0a950, 0x0b4a0, 0x0baa4, 0x0ad50, 0x055d9, 0x04ba0, 0x0a5b0, 0x15176, 0x052b0, 0x0a930,
    0x07954, 0x06aa0, 0x0ad50, 0x05b52, 0x04b60, 0x0a6e6, 0x0a4e0, 0x0d260, 0x0ea65, 0x0d530,
    0x05aa0, 0x076a3, 0x096d0, 0x04afb, 0x04ad0, 0x0a4d0, 0x1d0b6, 0x0d250, 0x0d520, 0x0dd45,
    0x0b5a0, 0x056d0, 0x055b2, 0x049b0, 0x0a577, 0x0a4b0, 0x0aa50, 0x1b255, 0x06d20, 0x0ada0,
    0x14b63, 0x09370, 0x049f8, 0x04970, 0x064b0, 0x168a6, 0x0ea50, 0x06b20, 0x1a6c4, 0x0aae0,
    0x092e0, 0x0d2e3, 0x0c960, 0x0d557, 0x0d4a0, 0x0da50, 0x05d55, 0x056a0, 0x0a6d0, 0x055d4,
    0x052d0, 0x0a9b8, 0x0a950, 0x0b4a0, 0x0b6a6, 0x0ad50, 0x055a0, 0x0aba4, 0x0a5b0, 0x052b0,
    0x0b273, 0x06930, 0x07337, 0x06aa0, 0x0ad50, 0x14b55, 0x04b60, 0x0a570, 0x054e4, 0x0d260,
    0x0e968, 0x0d520, 0x0daa0, 0x16aa6, 0x056d0, 0x04ae0, 0x0a9d4, 0x0a4d0, 0x0d150, 0x0f252,
    0x0d520,
)

internal fun toLunarDate(date: LocalDate): LunarDate? {
    var offset = ChronoUnit.DAYS.between(LUNAR_BASE_DATE, date).toInt()
    if (offset < 0) return null

    var year = LUNAR_MIN_YEAR
    while (year <= LUNAR_MAX_YEAR) {
        val yearDays = lunarYearDays(year)
        if (offset < yearDays) break
        offset -= yearDays
        year++
    }
    if (year > LUNAR_MAX_YEAR) return null

    val leapMonth = lunarLeapMonth(year)
    var isLeap = false
    var month = 1
    while (month <= 12) {
        val monthDays = if (isLeap) {
            lunarLeapMonthDays(year)
        } else {
            lunarMonthDays(year, month)
        }
        if (offset < monthDays) break
        offset -= monthDays
        if (leapMonth > 0 && month == leapMonth && !isLeap) {
            isLeap = true
        } else {
            if (isLeap) isLeap = false
            month++
        }
    }
    return LunarDate(
        year = year,
        month = month,
        day = offset + 1,
        isLeap = isLeap,
    )
}

private fun lunarYearDays(year: Int): Int {
    var sum = 348
    val info = LUNAR_INFO_2000_2100[year - LUNAR_MIN_YEAR]
    var mask = 0x8000
    while (mask > 0x0008) {
        if ((info and mask) != 0) sum += 1
        mask = mask shr 1
    }
    return sum + lunarLeapMonthDays(year)
}

private fun lunarLeapMonth(year: Int): Int =
    LUNAR_INFO_2000_2100[year - LUNAR_MIN_YEAR] and 0x0F

private fun lunarLeapMonthDays(year: Int): Int {
    if (lunarLeapMonth(year) == 0) return 0
    return if ((LUNAR_INFO_2000_2100[year - LUNAR_MIN_YEAR] and 0x10000) != 0) 30 else 29
}

private fun lunarMonthDays(year: Int, month: Int): Int =
    if ((LUNAR_INFO_2000_2100[year - LUNAR_MIN_YEAR] and (0x10000 shr month)) != 0) 30 else 29
