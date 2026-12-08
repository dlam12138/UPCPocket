package com.upcpocket.app.ui.library
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.upcpocket.app.library.LibraryService

@Composable
@Suppress("UNUSED_PARAMETER")
fun LibrarySeatLoginScreen(service: LibraryService, onBack: () -> Unit, onLoggedIn: () -> Unit) {
    Column {
        Text("该接口已按安全要求闭源，公开仓库仅保留接口骨架与本地离线功能。")
        TextButton(onClick = onBack) { Text("返回") }
    }
}

internal object LibrarySeatCookies {
    fun clearSeatCookies() = com.upcpocket.app.library.SchoolWebCookies.clearAllSchoolCookies()
}
