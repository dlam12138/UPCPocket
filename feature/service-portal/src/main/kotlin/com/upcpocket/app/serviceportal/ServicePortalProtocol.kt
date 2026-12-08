package com.upcpocket.app.serviceportal

import java.util.Locale



/** 校内在线实现已闭源；调用明确失败，不解析响应或发起网络请求。 */
@Suppress("UNUSED_PARAMETER")
internal object ServicePortalProtocol {
    private const val DEFAULT_PAGE_SIZE = 20
    fun normalizeSearchKeyword(raw: String): String = normalizeKeyword(raw)

    fun catalog(body: String, scope: ServicePortalScope): ServicePortalCatalog { throw ServicePortalException(ServicePortalFailure.ACCESS_DENIED) }

    fun search(
        catalog: ServicePortalCatalog,
        rawKeyword: String,
        page: Int,
        pageSize: Int = DEFAULT_PAGE_SIZE,
    ): ServicePortalSearchPage {
        validatePage(page, pageSize)
        val keyword = normalizeKeyword(rawKeyword)
        val terms = splitUnicodeWhitespace(keyword).map(::caseFold)
        val matched = catalog.items.filter { item ->
            val searchable = caseFold("${item.name} ${item.department.orEmpty()}")
            terms.all(searchable::contains)
        }
        val total = matched.size
        val pagesTotal = pageCount(total, pageSize)
        val pageInRange = page <= pagesTotal
        val offset = (page - 1) * pageSize
        val items = if (pageInRange) matched.drop(offset).take(pageSize) else emptyList()
        val expected = minOf(pageSize, (total - offset).coerceAtLeast(0))
        val completeForPage = pageInRange && items.size == expected
        val hasMore = offset + items.size < total
        return ServicePortalSearchPage(
            total = total,
            page = page,
            pageSize = pageSize,
            items = items,
            hasMore = hasMore,
            completeForPage = completeForPage,
            completeForScope = true,
            pageInRange = pageInRange,
            scope = catalog.source,
        )
    }


    fun guide(
        body: String,
        item: ServicePortalItem,
        scope: ServicePortalScope,
    ): ServicePortalGuide { throw ServicePortalException(ServicePortalFailure.ACCESS_DENIED) }

    fun todos(body: String, page: Int, pageSize: Int = DEFAULT_PAGE_SIZE): ServicePortalDataPage<ServicePortalTodo> { throw ServicePortalException(ServicePortalFailure.ACCESS_DENIED) }

    fun applications(
        body: String,
        page: Int,
        pageSize: Int = DEFAULT_PAGE_SIZE,
    ): ServicePortalDataPage<ServicePortalApplication> { throw ServicePortalException(ServicePortalFailure.ACCESS_DENIED) }

    private fun normalizeKeyword(raw: String): String {
        val value = raw.trimUnicodeWhitespace()
        if (value.codePointCount(0, value.length) > 40) {
            throw ServicePortalException(ServicePortalFailure.INVALID_INPUT)
        }
        return value
    }

    private fun caseFold(value: String): String = value.uppercase(Locale.ROOT).lowercase(Locale.ROOT)

    private fun splitUnicodeWhitespace(value: String): List<String> {
        val terms = mutableListOf<String>()
        var start = -1
        var offset = 0
        while (offset < value.length) {
            val codePoint = value.codePointAt(offset)
            val nextOffset = offset + Character.charCount(codePoint)
            if (codePoint.isUnicodeWhitespace()) {
                if (start >= 0) {
                    terms += value.substring(start, offset)
                    start = -1
                }
            } else if (start < 0) {
                start = offset
            }
            offset = nextOffset
        }
        if (start >= 0) terms += value.substring(start)
        return terms
    }

    private fun Int.isUnicodeWhitespace(): Boolean =
        this in 0x0009..0x000D ||
            this == 0x0020 ||
            this == 0x0085 ||
            this == 0x00A0 ||
            this == 0x1680 ||
            this in 0x2000..0x200A ||
            this in 0x2028..0x2029 ||
            this == 0x202F ||
            this == 0x205F ||
            this == 0x3000

    private fun String.trimUnicodeWhitespace(): String {
        var start = 0
        var end = length
        while (start < end) {
            val cp = codePointAt(start)
            if (!cp.isUnicodeWhitespace()) break
            start += Character.charCount(cp)
        }
        while (end > start) {
            val cp = codePointBefore(end)
            if (!cp.isUnicodeWhitespace()) break
            end -= Character.charCount(cp)
        }
        return substring(start, end)
    }

    private fun validatePage(page: Int, pageSize: Int) {
        if (page !in 1..5000 || pageSize !in 1..50) throw ServicePortalException(ServicePortalFailure.INVALID_INPUT)
    }
    private fun pageCount(total: Int, size: Int): Int = maxOf(1, (total + size - 1) / size)
}
