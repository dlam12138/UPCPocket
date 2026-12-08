package com.upcpocket.app.timetable

import org.junit.Assert.assertFalse
import org.junit.Test

class TimetableLoginPolicyTest {
    @Test fun publicBuildDoesNotAllowSchoolLoginNavigation() {
        assertFalse(TimetableLoginPolicy.isAllowed("https://closed-source.invalid"))
        assertFalse(TimetableLoginPolicy.isAllowedEntry("https://closed-source.invalid"))
        assertFalse(TimetableLoginPolicy.isSubmissionPage("https://closed-source.invalid"))
        assertFalse(TimetableLoginPolicy.canDisplayCasErrorPage("https://closed-source.invalid", 403))
    }
}
