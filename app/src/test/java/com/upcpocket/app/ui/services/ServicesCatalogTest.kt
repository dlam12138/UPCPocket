package com.upcpocket.app.ui.services

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.upcpocket.app.ui.official.OfficialWebCatalog
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], application = Application::class)
class ServicesCatalogTest {
    @Test fun publicCatalogContainsOnlyGeneralPortalsAndVenueInstructions() {
        assertEquals(setOf("校历", "数字石大", "教务处官网", "学院官网", "体育馆预约", "游泳馆预约"),
            OfficialWebCatalog.all.map { it.title }.toSet())
        assertTrue(OfficialWebCatalog.all.all { it.url.startsWith("https://") })
        assertEquals(setOf("official.calendar", "official.digital_upc", "official.jwc", "official.schools"),
            OfficialWebCatalog.all.mapNotNull { it.serviceId }.toSet())
    }
    @Test fun closedGradesFallbackDoesNotStartBrowser() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        OfficialWebCatalog.open(context, OfficialWebCatalog.academicScores)
        assertNull(shadowOf(context).nextStartedActivity)
        assertThrows(IllegalArgumentException::class.java) {
            OfficialWebCatalog.browserIntent(OfficialWebCatalog.academicScores)
        }
    }
}
