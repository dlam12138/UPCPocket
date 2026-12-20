package com.upcpocket.app.shiguang

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShiguangDetailFormatterTest {
    @Test fun stripsBrokenCountdownTemplateAndExtractsQuotaAndReview() {
        val raw = """
            活动报名中
            距报名结束还有天时分秒
            已报名1人，仅余2名额
            活动进行中
            距活动开始还有天时分秒
            活动进行中
            距活动结束还有天时分秒
            活动已结束
            天时分秒
            总名额3人，已报名1人
            报名需审核
        """.trimIndent()

        val result = parseShiguangDetailDescription(raw)

        assertEquals(
            ShiguangQuotaInfo(total = 3, signedUp = 1, remaining = 2, reviewNote = "报名需审核"),
            result.quota,
        )
        assertNull(result.body)
    }

    @Test fun preservesRealDescriptionBodyWhenMixedWithTemplateAndQuotaLines() {
        val raw = """
            活动报名中
            距报名结束还有天时分秒
            总名额20人，已报名12人
            无需审核

            请提前十分钟到场签到。
            如需请假请提前联系组织方。
        """.trimIndent()

        val result = parseShiguangDetailDescription(raw)

        assertEquals(
            ShiguangQuotaInfo(total = 20, signedUp = 12, remaining = 8, reviewNote = "无需审核"),
            result.quota,
        )
        assertEquals("请提前十分钟到场签到。\n如需请假请提前联系组织方。", result.body)
    }

    @Test fun doesNotStripNormalProseMentioningQuotaNumbers() {
        val raw = "本场讲座总名额50人，先到先得，欢迎同学积极参与。\n单行状态保留：\n活动报名中"

        val result = parseShiguangDetailDescription(raw)

        assertNull(result.quota)
        assertEquals(raw, result.body)
    }

    @Test fun mergesListFieldsWhenDetailIsEmptyAndDeduplicatesAliases() {
        val selected = ShiguangActivity(
            id = "101",
            kind = ShiguangKind.ACTIVITY,
            title = "合成活动",
            fields = linkedMapOf(
                "活动时间" to "2026-12-25 14:00 至 16:00",
                "地点" to "合成楼101",
                "分类" to "志愿服务",
                "学时" to "2",
            ),
        )
        val emptyDetail = ShiguangDetail(title = "合成活动", description = null, fields = emptyMap())
        assertEquals(selected.fields, mergeShiguangDetailFields(selected, emptyDetail))

        val partialDetail = ShiguangDetail(
            title = "合成活动",
            description = null,
            fields = linkedMapOf(
                "活动地点" to "合成礼堂",
                "活动分类" to "创新创业",
                "学时" to " ",
                "归属组织" to "合成社团",
            ),
        )
        assertEquals(
            linkedMapOf(
                "活动时间" to "2026-12-25 14:00 至 16:00",
                "学时" to "2",
                "活动地点" to "合成礼堂",
                "活动分类" to "创新创业",
                "归属组织" to "合成社团",
            ),
            mergeShiguangDetailFields(selected, partialDetail),
        )
    }

    @Test fun detailAliasOverridesExistingCanonicalField() {
        val selected = ShiguangActivity(
            id = "102",
            kind = ShiguangKind.ACTIVITY,
            title = "合成活动",
            fields = linkedMapOf("活动地点" to "旧场地"),
        )
        val detail = ShiguangDetail(
            title = "合成活动",
            description = null,
            fields = linkedMapOf("地点" to "新场地"),
        )
        assertEquals(mapOf("活动地点" to "新场地"), mergeShiguangDetailFields(selected, detail))
    }
}
