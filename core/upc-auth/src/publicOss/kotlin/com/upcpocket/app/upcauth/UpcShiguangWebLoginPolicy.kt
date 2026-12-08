package com.upcpocket.app.upcauth

/** 石光 WebView 策略已于 2026-12-08 闭源，公开版固定拦截所有导航。 */
object UpcShiguangWebLoginPolicy {
    val entryUrl: String = UpcShiguangAuthEndpoints.LOGIN_URL

    fun inspect(
        @Suppress("UNUSED_PARAMETER") url: String,
        @Suppress("UNUSED_PARAMETER") method: String,
        @Suppress("UNUSED_PARAMETER") isMainFrame: Boolean,
        @Suppress("UNUSED_PARAMETER") kind: ShiguangWebRequestKind,
    ): UpcShiguangWebNavigation = UpcShiguangWebNavigation.Block
}
