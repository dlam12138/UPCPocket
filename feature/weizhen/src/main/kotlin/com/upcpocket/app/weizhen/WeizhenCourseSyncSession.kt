package com.upcpocket.app.weizhen

import android.content.Context
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout

internal sealed interface WeizhenSyncPhase {
    val showsBrowser: Boolean get() = this == Login || this == SignInLanding || this == ConfirmAccount

    data object OpeningDirectory : WeizhenSyncPhase
    data object Login : WeizhenSyncPhase
    data object SignInLanding : WeizhenSyncPhase
    data object ReturningToDirectory : WeizhenSyncPhase
    data object ConfirmAccount : WeizhenSyncPhase
    data class Reading(val processed: Int, val total: Int, val read: Int) : WeizhenSyncPhase
    data object Saving : WeizhenSyncPhase
    data object ClosingBrowser : WeizhenSyncPhase
    data class Finished(val message: String) : WeizhenSyncPhase
}

/** Keep the measured WebViews attached while blocking interaction with the hidden browser. */
internal class WeizhenBrowserFrame(context: Context) : FrameLayout(context) {
    private var loginVisible = false

    init {
        alpha = 0f
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        descendantFocusability = FOCUS_BLOCK_DESCENDANTS
    }

    fun showLogin(show: Boolean) {
        if (loginVisible == show) return
        val focused = if (show) null else findFocus()
        loginVisible = show
        alpha = if (show) 1f else 0f
        importantForAccessibility = if (show) IMPORTANT_FOR_ACCESSIBILITY_AUTO else IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        descendantFocusability = if (show) FOCUS_AFTER_DESCENDANTS else FOCUS_BLOCK_DESCENDANTS
        if (focused != null) {
            focused.clearFocus()
            focused.windowToken?.let { token ->
                context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(token, 0)
            }
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean = loginVisible && super.dispatchTouchEvent(event)
    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean = loginVisible && super.dispatchGenericMotionEvent(event)
    override fun dispatchKeyEvent(event: KeyEvent): Boolean = loginVisible && super.dispatchKeyEvent(event)
}
