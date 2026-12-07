package com.upcpocket.app.weizhen

import android.net.Uri
import com.upcpocket.app.weizhen.WeizhenCatalogNavigation.Companion.CATALOG
import com.upcpocket.app.weizhen.WeizhenCatalogNavigation.Failure
import com.upcpocket.app.weizhen.WeizhenCatalogNavigation.Page
import com.upcpocket.app.weizhen.WeizhenCatalogNavigation.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class WeizhenCatalogNavigationTest {
    @Test fun classifiesTheOfficialSignInAndCanonicalCatalogue() {
        assertEquals(Page.CATALOG, WeizhenCatalogNavigation.page(Uri.parse(CATALOG)))
        assertEquals(Page.SIGN_IN, WeizhenCatalogNavigation.page(Uri.parse("https://login.zhihuishu.com/")))
        assertEquals(Page.HUB_HOME, WeizhenCatalogNavigation.page(Uri.parse("https://hub.polymas.com/")))
        assertEquals(Page.OTHER, WeizhenCatalogNavigation.page(Uri.parse("https://upcwzn.zhihuishu.com/")))
    }

    @Test fun schoolInstitutionAuthorizationUsesOnlyTheObservedHttpsEndpoint() {
        val authorization = Uri.parse("https://upcsso.zhihuishu.com/authorize?institution=fixture")
        assertTrue(WeizhenCatalogNavigation.allowed(authorization))
        assertEquals(Page.SIGN_IN, WeizhenCatalogNavigation.page(authorization))
        assertEquals(Page.SIGN_IN, WeizhenCatalogNavigation.page(Uri.parse("https://cas.upc.edu.cn/cas/login")))

        val cleartext = Uri.parse("http://upcsso.zhihuishu.com/authorize")
        val unknownPath = Uri.parse("https://upcsso.zhihuishu.com/other")
        assertFalse(WeizhenCatalogNavigation.allowed(cleartext))
        assertFalse(WeizhenCatalogNavigation.allowed(unknownPath))
        assertEquals(Page.OTHER, WeizhenCatalogNavigation.page(unknownPath))
    }

    @Test fun schoolInstitutionGetRedirectsKeepTheEncodedQueryAndReturnToTheCatalogue() {
        val authorization = "upcsso.zhihuishu.com/authorize?state=fixture%2bvalue&locale=zh_CN"
        val service = Uri.encode("http://$authorization")
        val cas = "cas.upc.edu.cn/cas/login?service=$service"
        val returnToAuthorization = "upcsso.zhihuishu.com/authorize;jsessionid=fixture-01.node_1?state=fixture%2bvalue"
        val callback = "oc.zhihuishu.com/oauth/callback/upc?state=fixture%2fvalue"
        val journey = WeizhenCatalogNavigation(0)

        for ((index, destination) in listOf(authorization, cas, returnToAuthorization, callback).withIndex()) {
            val cleartext = Uri.parse("http://$destination")
            val upgraded = requireNotNull(WeizhenCatalogNavigation.upgradeSchoolSignInGet(cleartext, "GET"))
            assertEquals("https://$destination", upgraded.toString())
            assertFalse(WeizhenCatalogNavigation.allowed(cleartext))
            val page = WeizhenCatalogNavigation.page(upgraded)
            assertEquals(Page.SIGN_IN, page)
            assertEquals(Step.SIGN_IN, journey.next(page, 2_000L + index * 1_000L, signingIn = true))
        }

        val user = WeizhenCatalogNavigation.page(Uri.parse("https://user.zhihuishu.com/"))
        assertEquals(Page.SIGN_IN, user)
        assertEquals(Step.SIGN_IN, journey.next(user, 6_000, signingIn = true))
        val hub = WeizhenCatalogNavigation.page(Uri.parse("https://hub.polymas.com/"))
        assertEquals(Step.RETURNING_FROM_SIGN_IN, journey.next(hub, 7_000, signingIn = true))
        assertEquals(Step.REOPEN_CATALOG, journey.next(hub, 11_000, signingIn = true))
        assertEquals(Page.CATALOG, WeizhenCatalogNavigation.page(Uri.parse(CATALOG)))
    }

    @Test fun schoolInstitutionUpgradeRejectsPostAndUnobservedAddresses() {
        val authorization = Uri.parse("http://upcsso.zhihuishu.com/authorize")
        val service = Uri.encode(authorization.toString())
        val cas = Uri.parse("http://cas.upc.edu.cn/cas/login?service=$service")
        assertNull(WeizhenCatalogNavigation.upgradeSchoolSignInGet(authorization, "POST"))
        assertNull(WeizhenCatalogNavigation.upgradeSchoolSignInGet(cas, "POST"))
        val returnToAuthorization = Uri.parse("http://upcsso.zhihuishu.com/authorize;jsessionid=fixture")
        val callback = Uri.parse("http://oc.zhihuishu.com/oauth/callback/upc")
        assertNull(WeizhenCatalogNavigation.upgradeSchoolSignInGet(returnToAuthorization, "POST"))
        assertNull(WeizhenCatalogNavigation.upgradeSchoolSignInGet(callback, "POST"))

        val otherAddresses = listOf(
            "https://upcsso.zhihuishu.com/authorize",
            "http://upcsso.zhihuishu.com:80/authorize",
            "http://upcsso.zhihuishu.com.example/authorize",
            "http://upcsso.zhihuishu.com/other",
            "http://cas.upc.edu.cn/cas/cas/login-normal.html",
        )
        for (address in otherAddresses) {
            assertNull(address, WeizhenCatalogNavigation.upgradeSchoolSignInGet(Uri.parse(address), "GET"))
        }
    }

    @Test fun schoolSignInReturnUsesOnlyTheObservedPathsAndAuthorities() {
        val cleartextUser = Uri.parse("http://user.zhihuishu.com/login")
        assertFalse(WeizhenCatalogNavigation.allowed(cleartextUser))
        assertNull(WeizhenCatalogNavigation.upgradeSchoolSignInGet(cleartextUser, "GET"))

        val otherDestinations = listOf(
            "upcsso.zhihuishu.com/authorize;other=fixture",
            "upcsso.zhihuishu.com/authorize;jsessionid=fixture;other=value",
            "upcsso.zhihuishu.com/authorize;jsessionid=${"a".repeat(129)}",
            "oc.zhihuishu.com/oauth/callback/other",
            "oc.zhihuishu.com/oauth/callback/upc#fragment",
            "user.zhihuishu.com:443/login",
            "user.zhihuishu.com/login#fragment",
        )
        for (destination in otherDestinations) {
            assertFalse(destination, WeizhenCatalogNavigation.allowed(Uri.parse("https://$destination")))
            assertNull(destination, WeizhenCatalogNavigation.upgradeSchoolSignInGet(Uri.parse("http://$destination"), "GET"))
        }
    }

    @Test fun schoolCasUpgradeRequiresASingleOfficialService() {
        val form = "cas.upc.edu.cn/cas/login"
        val officialHttp = Uri.encode("http://upcsso.zhihuishu.com/authorize")
        val officialHttps = Uri.encode("https://upcsso.zhihuishu.com/authorize?state=fixture")
        val otherHost = Uri.encode("https://unrelated.example/authorize")
        val otherPath = Uri.encode("https://upcsso.zhihuishu.com/other")
        val pathWithSession = Uri.encode("https://upcsso.zhihuishu.com/authorize;jsessionid=fixture")

        assertTrue(WeizhenCatalogNavigation.allowed(Uri.parse("https://$form")))
        val httpsService = "$form?service=$officialHttps"
        assertEquals(
            "https://$httpsService",
            WeizhenCatalogNavigation.upgradeSchoolSignInGet(Uri.parse("http://$httpsService"), "GET").toString(),
        )
        assertNull(WeizhenCatalogNavigation.upgradeSchoolSignInGet(Uri.parse("http://$form"), "GET"))
        val invalidQueries = listOf(
            "service=$otherHost", "service=$otherPath", "service=$pathWithSession", "service=$officialHttp&%73ervice=$otherHost",
        )
        for (query in invalidQueries) {
            assertNull(WeizhenCatalogNavigation.upgradeSchoolSignInGet(Uri.parse("http://$form?$query"), "GET"))
        }
    }

    @Test fun blockedFirstSignInRedirectHasAnExplicitFailure() {
        val unencrypted = Uri.parse("http://upcsso.zhihuishu.com/")
        assertFalse(WeizhenCatalogNavigation.allowed(unencrypted))
        assertEquals(Failure.INSECURE_RETURN, WeizhenCatalogNavigation.blocked(unencrypted))
        val unknown = Uri.parse("https://unrelated.example/")
        assertFalse(WeizhenCatalogNavigation.allowed(unknown))
        assertEquals(Failure.UNEXPECTED_DESTINATION, WeizhenCatalogNavigation.blocked(unknown))
        assertTrue(WeizhenCatalogNavigation.allowed(Uri.parse(CATALOG)))
    }

    @Test fun firstSignInCanReturnToAHubPageAndRecoverTheCatalogueOnlyOnce() {
        val journey = WeizhenCatalogNavigation(0)
        assertEquals(Step.WAIT, journey.next(Page.CATALOG, 0, signingIn = false))
        assertEquals(Step.SIGN_IN, journey.next(Page.SIGN_IN, 2_000, signingIn = true))
        assertEquals(Step.SIGN_IN, journey.next(Page.SIGN_IN, 122_000, signingIn = true))
        assertEquals(Step.RETURNING_FROM_SIGN_IN, journey.next(Page.HUB_PAGE, 123_000, signingIn = true))
        assertEquals(Step.REOPEN_CATALOG, journey.next(Page.HUB_PAGE, 127_000, signingIn = true))
        assertEquals(Step.RETURNING_FROM_SIGN_IN, journey.next(Page.CATALOG, 128_000, signingIn = true))
        assertEquals(Step.RETURNING_FROM_SIGN_IN, journey.next(Page.HUB_PAGE, 132_000, signingIn = true))
        assertEquals(Step.RETURNING_FROM_SIGN_IN, journey.next(Page.HUB_PAGE, 136_000, signingIn = true))
    }

    @Test fun catalogueSignInPromptOffersContinuationEvenWithoutAnAddressChange() {
        val journey = WeizhenCatalogNavigation(0)
        val uri = Uri.parse(CATALOG)
        val hinted = WeizhenCatalogNavigation.page(uri, requiresSignIn = true)
        assertEquals(Page.SIGN_IN, hinted)
        assertEquals(Step.SIGN_IN, journey.next(hinted, 2_000, signingIn = true))
        assertEquals(Step.SIGN_IN, journey.next(hinted, 32_000, signingIn = true))

        val otherPage = WeizhenCatalogNavigation.page(Uri.parse("https://upcwzn.zhihuishu.com/"), requiresSignIn = true)
        assertEquals(Page.OTHER, otherPage)
        assertEquals(Step.RETURNING_FROM_SIGN_IN, journey.next(otherPage, 34_000, signingIn = true))
        assertEquals(Step.RETURNING_FROM_SIGN_IN, journey.next(WeizhenCatalogNavigation.page(uri), 39_000, signingIn = true))
    }

    @Test fun unreadyPageAndUserSignInUseSeparateDeadlines() {
        val catalogue = WeizhenCatalogNavigation(0)
        assertEquals(Step.WAIT, catalogue.next(Page.CATALOG, 1_000, signingIn = false))
        assertEquals(Step.TIMEOUT, catalogue.next(Page.CATALOG, 30_000, signingIn = false))

        val signIn = WeizhenCatalogNavigation(0)
        assertEquals(Step.SIGN_IN, signIn.next(Page.SIGN_IN, 1_000, signingIn = true))
        assertEquals(Step.SIGN_IN, signIn.next(Page.SIGN_IN, 419_000, signingIn = true))
        assertEquals(Step.TIMEOUT, signIn.next(Page.SIGN_IN, 421_000, signingIn = true))
    }
}
