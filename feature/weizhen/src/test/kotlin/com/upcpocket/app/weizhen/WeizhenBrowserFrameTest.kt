package com.upcpocket.app.weizhen

import android.app.Application
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], application = Application::class)
class WeizhenBrowserFrameTest {
    @Test fun hiddenBrowserRetainsItsChildrenAndBlocksInteraction() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val view = WeizhenBrowserFrame(context)
        var touches = 0
        val child = View(context).apply {
            setOnTouchListener { _, _ ->
                touches++
                true
            }
        }
        view.addView(child, FrameLayout.LayoutParams(80, 80))
        val size = View.MeasureSpec.makeMeasureSpec(80, View.MeasureSpec.EXACTLY)
        view.measure(size, size)
        view.layout(0, 0, 80, 80)

        view.showLogin(true)
        assertTrue(touch(view))
        assertEquals(1, touches)
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO, view.importantForAccessibility)

        view.showLogin(false)
        assertFalse(touch(view))
        assertEquals(1, touches)
        assertSame(child, view.getChildAt(0))
        assertEquals(80, child.measuredHeight)
        assertEquals(View.VISIBLE, view.visibility)
        assertEquals(0f, view.alpha, 0f)
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS, view.importantForAccessibility)
        assertEquals(ViewGroup.FOCUS_BLOCK_DESCENDANTS, view.descendantFocusability)
    }

    private fun touch(view: View): Boolean {
        val event = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 10f, 10f, 0)
        return try {
            view.dispatchTouchEvent(event)
        } finally {
            event.recycle()
        }
    }
}
