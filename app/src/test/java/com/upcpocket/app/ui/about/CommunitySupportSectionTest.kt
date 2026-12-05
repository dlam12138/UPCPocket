package com.upcpocket.app.ui.about

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], application = Application::class)
class CommunitySupportSectionTest {
    private val application = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun `join hands a view intent to the QQ package`() {
        var started: Intent? = null
        val context = object : ContextWrapper(application) {
            override fun startActivity(intent: Intent) { started = intent }
        }

        joinGroup(context)

        assertEquals(Intent.ACTION_VIEW, started?.action)
        assertEquals("com.tencent.mobileqq", started?.`package`)
        assertEquals("mqqopensdkapi", started?.data?.scheme)
    }

    @Test
    fun `unavailable QQ gives the copy fallback`() {
        val context = object : ContextWrapper(application) {
            override fun startActivity(intent: Intent) { throw ActivityNotFoundException() }
        }

        joinGroup(context)

        assertEquals("无法打开 QQ，请复制群号后在 QQ 中搜索。", ShadowToast.getTextOfLatestToast())
    }
}
