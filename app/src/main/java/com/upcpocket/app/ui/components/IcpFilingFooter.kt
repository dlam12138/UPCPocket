package com.upcpocket.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

private const val ICP_FILING_NUMBER = "蜀ICP备2026078494号-2A"
private const val ICP_LOOKUP_URI = "https://beian.miit.gov.cn/"

@Composable
internal fun IcpFilingFooter(showLabel: Boolean) {
    val uriHandler = LocalUriHandler.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button) { uriHandler.openUri(ICP_LOOKUP_URI) }
            .semantics { contentDescription = "工信部 ICP 备案查询：$ICP_FILING_NUMBER" }
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (showLabel) "ICP 备案号：$ICP_FILING_NUMBER" else ICP_FILING_NUMBER,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = if (showLabel) MaterialTheme.typography.bodySmall else MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
        )
    }
}
