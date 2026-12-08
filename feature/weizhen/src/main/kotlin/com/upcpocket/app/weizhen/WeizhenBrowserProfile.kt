package com.upcpocket.app.weizhen

import android.annotation.SuppressLint
import android.webkit.ServiceWorkerClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.annotation.MainThread
import androidx.webkit.ProfileStore
import androidx.webkit.WebStorageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.io.ByteArrayInputStream
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** A dedicated official-page session. The default WebView profile is never opened here. */
@MainThread
internal class WeizhenBrowserProfile(noBackupDir: File) {
    private val marker = File(noBackupDir, "weizhen/browser-profile-in-use")
    private var deletion: CompletableDeferred<Unit>? = null

    suspend fun start(): Boolean {
        return try {
            if (!supported() || !discard()) return false
            marker.parentFile?.mkdirs()
            marker.createNewFile()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
    }

    @SuppressLint("RequiresFeature")
    fun configure(view: WebView) {
        check(supported())
        WebViewCompat.setProfile(view, PROFILE)
        val workers = WebViewCompat.getProfile(view).serviceWorkerController
        workers.serviceWorkerWebSettings.allowFileAccess = false
        workers.serviceWorkerWebSettings.allowContentAccess = false
        // Workers belong to the profile, so this callback uses the union of its two browser policies.
        workers.setServiceWorkerClient(object : ServiceWorkerClient() {
            override fun shouldInterceptRequest(request: WebResourceRequest): WebResourceResponse? {
                val url = request.url
                return if (WeizhenCatalogNavigation.allowedResource(url, forCourse = false) ||
                    WeizhenCatalogNavigation.allowedResource(url, forCourse = true)
                ) null else blockedBrowserResource()
            }
        })
    }

    // Clear the profile only after destroying its WebViews. The marker lets a subsequent
    // scan or account cleanup retry deletion if the previous process left while using it.
    @SuppressLint("RequiresFeature")
    suspend fun discard(): Boolean {
        return try {
            if (!marker.exists()) return true
            if (!supported()) return false
            val profile = ProfileStore.getInstance().getProfile(PROFILE)
            if (profile != null) {
                val pending = deletion ?: CompletableDeferred<Unit>().also { done ->
                    WebStorageCompat.deleteBrowsingData(profile.webStorage) { done.complete(Unit) }
                    deletion = done
                }
                if (withTimeoutOrNull(5_000L) { pending.await() } == null) return false
                deletion = null
            }
            marker.delete() || !marker.exists()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
    }

    private fun supported(): Boolean = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) &&
        WebViewFeature.isFeatureSupported(WebViewFeature.DELETE_BROWSING_DATA)

    private companion object {
        const val PROFILE = "upcpocket-weizhen"
    }
}

internal fun blockedBrowserResource() = WebResourceResponse(
    "text/plain", "UTF-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)),
)
