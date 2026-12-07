package com.upcpocket.app.weizhen

import android.net.Uri

internal class WeizhenCatalogNavigation(startedAt: Long) {
    enum class Page { SIGN_IN, CATALOG, HUB_HOME, HUB_PAGE, OTHER }
    enum class Step { WAIT, SIGN_IN, RETURNING_FROM_SIGN_IN, REOPEN_CATALOG, TIMEOUT }

    enum class Failure(val message: String) {
        INSECURE_RETURN("官网跳转到了未加密页面。可重新同步课程。"),
        UNEXPECTED_DESTINATION("官网跳转到了无法打开的页面。可重新同步课程。"),
        PAGE_LOAD("官网页面加载失败。可重新同步课程。"),
    }

    private var loadingSince = startedAt
    private var signInSince: Long? = null
    private var pageSince = startedAt
    private var lastPage: Page? = null
    private var reopened = false

    fun next(page: Page, now: Long, signingIn: Boolean): Step {
        if (page != lastPage) {
            if (lastPage == Page.SIGN_IN) loadingSince = now
            lastPage = page
            pageSince = now
        }
        if (page == Page.SIGN_IN) {
            val start = signInSince ?: now.also { signInSince = it }
            return if (now - start >= SIGN_IN_TIMEOUT_MS) Step.TIMEOUT else Step.SIGN_IN
        }
        if (now - loadingSince >= DIRECTORY_TIMEOUT_MS) return Step.TIMEOUT

        val returnedToHub = page == Page.HUB_HOME || (page == Page.HUB_PAGE && signingIn)
        if (!reopened && returnedToHub && now - pageSince >= LANDING_GRACE_MS) {
            reopened = true
            loadingSince = now
            return Step.REOPEN_CATALOG
        }
        return if (signingIn) Step.RETURNING_FROM_SIGN_IN else Step.WAIT
    }

    companion object {
        const val HUB = "hub.polymas.com"
        private const val CATALOG_PATH = "/stu-hike/agent-course-hike/ai-course-center"
        const val CATALOG = "https://$HUB$CATALOG_PATH"
        private const val DIRECTORY_TIMEOUT_MS = 30_000L
        private const val LANDING_GRACE_MS = 4_000L
        private const val SIGN_IN_TIMEOUT_MS = 420_000L
        private val signInHosts = setOf("passport.zhihuishu.com", "login.zhihuishu.com", "login.polymas.com", "cas.upc.edu.cn")
        private val allowedHosts = signInHosts + setOf(HUB, "upcwzn.zhihuishu.com", "cloudapi.polymas.com")

        fun allowed(uri: Uri): Boolean = uri.scheme == "https" && uri.encodedAuthority in allowedHosts

        fun blocked(uri: Uri): Failure = if (uri.scheme == "http") Failure.INSECURE_RETURN else Failure.UNEXPECTED_DESTINATION

        fun page(uri: Uri, requiresSignIn: Boolean = false): Page {
            if (!allowed(uri)) return Page.OTHER
            if (uri.encodedAuthority in signInHosts || uri.pathSegments.any { it == "login" || it == "signin" }) return Page.SIGN_IN
            if (uri.encodedAuthority != HUB) return Page.OTHER
            return when (uri.encodedPath.orEmpty().trimEnd('/')) {
                CATALOG_PATH -> if (requiresSignIn) Page.SIGN_IN else Page.CATALOG
                "" -> Page.HUB_HOME
                else -> Page.HUB_PAGE
            }
        }
    }
}
