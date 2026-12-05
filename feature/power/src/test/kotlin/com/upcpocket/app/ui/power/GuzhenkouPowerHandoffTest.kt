package com.upcpocket.app.ui.power

import android.app.Activity
import android.widget.EditText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
class GuzhenkouPowerHandoffTest {
    @Test
    fun `closing the handoff dismisses the dialog and clears the input`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val handoff = GuzhenkouPowerHandoff(activity)
        handoff.enabled = true
        handoff.open()
        val dialog = ShadowAlertDialog.getLatestAlertDialog()
        val input = shadowOf(dialog).view as EditText
        input.setText("12345678")
        assertTrue(dialog.isShowing)
        handoff.close()
        assertFalse(dialog.isShowing)
        assertEquals("", input.text.toString())
    }
}
