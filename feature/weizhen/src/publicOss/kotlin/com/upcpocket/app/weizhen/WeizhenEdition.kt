package com.upcpocket.app.weizhen

import android.net.Uri

internal object WeizhenEdition {
    fun allowedHost(host: String) = host != "upc.edu.cn" && !host.endsWith(".upc.edu.cn")
    fun isSchoolSignIn(uri: Uri) = false
    fun canUpgradeSchoolSignIn(uri: Uri) = false
}
