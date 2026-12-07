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
        private const val INSTITUTION_SSO = "upcsso.zhihuishu.com"
        private const val INSTITUTION_AUTHORIZATION_PATH = "/authorize"
        private const val INSTITUTION_CALLBACK = "oc.zhihuishu.com"
        private const val INSTITUTION_USER = "user.zhihuishu.com"
        private const val SCHOOL_CAS = "cas.upc.edu.cn"
        private val institutionSessionPath = Regex("$INSTITUTION_AUTHORIZATION_PATH;jsessionid=[A-Za-z0-9._-]{1,128}")
        private val signInHosts = setOf("passport.zhihuishu.com", "login.zhihuishu.com", "login.polymas.com", SCHOOL_CAS)
        private val catalogHosts = setOf(HUB, "upcwzn.zhihuishu.com", "cloudapi.polymas.com")

        fun allowed(uri: Uri): Boolean = uri.scheme == "https" &&
            (uri.encodedAuthority in catalogHosts || isSignInDestination(uri))

        fun upgradeSchoolSignInGet(uri: Uri, method: String): Uri? {
            if (method != "GET" || uri.scheme != "http" || uri.encodedFragment != null) return null
            val canUpgrade = isInstitutionRedirect(uri) ||
                (isSchoolCasLogin(uri) && hasInstitutionService(uri))
            // Preserve the provider's encoded path and query verbatim.
            return if (canUpgrade) Uri.parse("https:${uri.encodedSchemeSpecificPart}") else null
        }

        private fun isSignInDestination(uri: Uri): Boolean = uri.encodedAuthority in signInHosts ||
            isInstitutionRedirect(uri) || (uri.encodedAuthority == INSTITUTION_USER && uri.encodedFragment == null)

        private fun isInstitutionRedirect(uri: Uri): Boolean {
            if (uri.encodedFragment != null) return false
            val path = uri.encodedPath.orEmpty()
            return when (uri.encodedAuthority) {
                INSTITUTION_SSO -> path == INSTITUTION_AUTHORIZATION_PATH || institutionSessionPath.matches(path)
                INSTITUTION_CALLBACK -> path == "/oauth/callback/upc"
                else -> false
            }
        }

        private fun isSchoolCasLogin(uri: Uri): Boolean =
            uri.encodedAuthority == SCHOOL_CAS && uri.encodedPath == "/cas/login"

        private fun hasInstitutionService(uri: Uri): Boolean {
            val query = uri.encodedQuery ?: return false
            if (';' in query) return false
            val service = query.split('&').singleOrNull { Uri.decode(it.substringBefore('=')) == "service" } ?: return false
            val callback = Uri.parse(Uri.decode(service.substringAfter('=', "")))
            return (callback.scheme == "http" || callback.scheme == "https") &&
                callback.encodedAuthority == INSTITUTION_SSO && callback.encodedPath == INSTITUTION_AUTHORIZATION_PATH &&
                callback.encodedFragment == null
        }

        fun blocked(uri: Uri): Failure = if (uri.scheme == "http") Failure.INSECURE_RETURN else Failure.UNEXPECTED_DESTINATION

        fun page(uri: Uri, requiresSignIn: Boolean = false): Page {
            if (!allowed(uri)) return Page.OTHER
            if (isSignInDestination(uri) || uri.pathSegments.any { it == "login" || it == "signin" }) return Page.SIGN_IN
            if (uri.encodedAuthority != HUB) return Page.OTHER
            return when (uri.encodedPath.orEmpty().trimEnd('/')) {
                CATALOG_PATH -> if (requiresSignIn) Page.SIGN_IN else Page.CATALOG
                "" -> Page.HUB_HOME
                else -> Page.HUB_PAGE
            }
        }
    }
}
