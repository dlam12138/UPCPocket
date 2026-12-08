package com.upcpocket.app.ui.official

internal object EditionWebPolicy {
    const val academicScores = "about:blank"
    const val academicSystem = "about:blank"
    const val cloudClassroom = ""
    const val webVpnHelp = ""
    val additionalLearning = emptyList<OfficialLink>()
    val additionalLife = emptyList<OfficialLink>()
    val learningAliases = emptyList<String>()
    fun allowBrowser(link: OfficialLink): Boolean =
        runCatching { java.net.URI(link.url).scheme == "https" }.getOrDefault(false)
    fun redirectPower(link: OfficialLink): Boolean = false
}
