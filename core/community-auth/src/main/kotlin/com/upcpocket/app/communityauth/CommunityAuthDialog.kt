package com.upcpocket.app.communityauth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.upcpocket.app.ui.components.CampusFilterChip
import com.upcpocket.app.ui.components.GlassOutlinedTextField
import com.upcpocket.app.ui.icons.CampusIcons
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class CommunityAuthTab(val label: String) {
    LOGIN("登录"),
    REGISTER("注册"),
    RESET("找回密码"),
}

/**
 * Reusable full-screen login / register / password-reset dialog shared across
 * Dining Reviews and Course Evaluations.
 */
@Composable
fun CommunityAuthDialog(
    repository: CommunityAuthRepository,
    extraNotice: String? = null,
    onDismiss: () -> Unit,
    onSuccess: (CommunityUser) -> Unit,
) {
    val authState by repository.state.collectAsStateWithLifecycle()
    val allowedDomains = authState.meta.allowedEmailDomains
    val smtpAvailable = authState.meta.smtpAvailable

    var tab by remember { mutableStateOf(CommunityAuthTab.LOGIN) }
    var email by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var nickname by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var sendingCode by remember { mutableStateOf(false) }
    var cooldown by remember { mutableIntStateOf(0) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var infoMsg by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(cooldown) {
        if (cooldown > 0) {
            delay(1000)
            cooldown--
        }
    }

    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        "校园评价账号",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    IconButton(onClick = onDismiss, enabled = !busy) {
                        Icon(CampusIcons.Filled.Close, contentDescription = "关闭")
                    }
                }
                Text(
                    text = "此校园邮箱账号用于食堂评价与课程评价共用，与学校统一认证（CAS）密码相互独立，建议设置独立密码。服务端仅保存邮箱单向摘要，不保存明文邮箱。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                extraNotice?.takeIf { it.isNotBlank() }?.let { note ->
                    Text(
                        text = note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (!smtpAvailable) {
                    Text(
                        text = "当前服务端尚未开启邮件发信，注册验证码暂不可用。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CommunityAuthTab.entries.forEach { t ->
                        CampusFilterChip(
                            selected = tab == t,
                            onClick = {
                                tab = t
                                errorMsg = null
                                infoMsg = null
                            },
                            label = { Text(t.label) },
                        )
                    }
                }

                GlassOutlinedTextField(
                    value = email,
                    onValueChange = { email = it; errorMsg = null },
                    label = { Text("学校邮箱（@s.upc.edu.cn / @upc.edu.cn）") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth(),
                )

                if (tab != CommunityAuthTab.LOGIN) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        GlassOutlinedTextField(
                            value = code,
                            onValueChange = {
                                if (it.length <= 6) code = it.filter(Char::isDigit)
                                errorMsg = null
                            },
                            label = { Text("6 位验证码") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(
                            enabled = !sendingCode && cooldown == 0,
                            onClick = {
                                val eErr = validateCommunityEmail(email, allowedDomains)
                                if (eErr != null) {
                                    errorMsg = eErr
                                    return@OutlinedButton
                                }
                                sendingCode = true
                                errorMsg = null
                                infoMsg = null
                                scope.launch {
                                    val purpose = if (tab == CommunityAuthTab.REGISTER) {
                                        CommunityOTPPurpose.REGISTER
                                    } else {
                                        CommunityOTPPurpose.RESET_PASSWORD
                                    }
                                    when (val res = repository.sendVerificationCode(email, purpose)) {
                                        is CommunityAuthResult.Success -> {
                                            cooldown = 60
                                            infoMsg = "如符合条件，验证码已发送至学校邮箱（10 分钟内有效）。"
                                        }
                                        is CommunityAuthResult.Failure -> errorMsg = res.error.message
                                    }
                                    sendingCode = false
                                }
                            },
                        ) {
                            Text(
                                when {
                                    sendingCode -> "发送中…"
                                    cooldown > 0 -> "${cooldown}s"
                                    else -> "获取验证码"
                                },
                            )
                        }
                    }
                }

                if (tab == CommunityAuthTab.REGISTER) {
                    GlassOutlinedTextField(
                        value = nickname,
                        onValueChange = { if (it.length <= 16) nickname = it; errorMsg = null },
                        label = { Text("评价昵称（2–16 字，食堂评价公开展示）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                GlassOutlinedTextField(
                    value = password,
                    onValueChange = { if (it.length <= 72) password = it; errorMsg = null },
                    label = { Text(if (tab == CommunityAuthTab.RESET) "新密码（8–72 位）" else "密码（8–72 位）") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )

                errorMsg?.let {
                    Text(text = it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                infoMsg?.let {
                    Text(text = it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }

                Button(
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        errorMsg = validateCommunityEmail(email, allowedDomains)
                            ?: (if (tab != CommunityAuthTab.LOGIN) validateCommunityOtpCode(code) else null)
                            ?: (if (tab == CommunityAuthTab.REGISTER) validateCommunityNickname(nickname) else null)
                            ?: validateCommunityPassword(password)
                        if (errorMsg != null) return@Button

                        busy = true
                        infoMsg = null
                        scope.launch {
                            when (tab) {
                                CommunityAuthTab.LOGIN -> when (val res = repository.login(email, password)) {
                                    is CommunityAuthResult.Success -> onSuccess(res.value)
                                    is CommunityAuthResult.Failure -> errorMsg = res.error.message
                                }
                                CommunityAuthTab.REGISTER -> when (val res = repository.register(email, code, nickname, password)) {
                                    is CommunityAuthResult.Success -> onSuccess(res.value)
                                    is CommunityAuthResult.Failure -> errorMsg = res.error.message
                                }
                                CommunityAuthTab.RESET -> when (val res = repository.resetPassword(email, code, password)) {
                                    is CommunityAuthResult.Success -> {
                                        infoMsg = "密码已重置，请使用新密码登录。"
                                        password = ""
                                        code = ""
                                        tab = CommunityAuthTab.LOGIN
                                    }
                                    is CommunityAuthResult.Failure -> errorMsg = res.error.message
                                }
                            }
                            busy = false
                        }
                    },
                ) {
                    if (busy) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text(tab.label)
                    }
                }
            }
        }
    }
}

/**
 * Shared profile controls embedded inside Dining and Course Eval account sheets:
 * identity pill, nickname edit, logout, and password-confirmed account deletion.
 */
@Composable
fun CommunityAccountProfileSection(
    user: CommunityUser,
    repository: CommunityAuthRepository,
    onSignedOut: () -> Unit,
    onAccountDeleted: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val expected = remember { repository.session }
    var nick by remember(user.nickname) { mutableStateOf(user.nickname) }
    var savingNick by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var deletePassword by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf(false) }
    var deleteError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = user.accountKind.label(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .background(
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                        RoundedCornerShape(6.dp),
                    )
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
            Text(
                text = "食堂评价与课程评价共用",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GlassOutlinedTextField(
                value = nick,
                onValueChange = { if (it.length <= 16) nick = it },
                label = { Text("公开昵称（仅食堂评价展示）") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(
                enabled = !savingNick,
                onClick = {
                    savingNick = true
                    feedback = null
                    scope.launch {
                        when (val res = repository.updateNickname(nick, expected)) {
                            is CommunityAuthResult.Success -> {
                                isError = false
                                feedback = "昵称已更新"
                            }
                            is CommunityAuthResult.Failure -> {
                                isError = true
                                feedback = res.error.message
                            }
                        }
                        savingNick = false
                    }
                },
            ) {
                Text(if (savingNick) "保存中…" else "保存")
            }
        }

        feedback?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
        }

        Spacer(Modifier.height(2.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                modifier = Modifier.weight(1f),
                onClick = {
                    scope.launch {
                        repository.logout(expected)
                        onSignedOut()
                    }
                },
            ) {
                Text("退出登录")
            }
            OutlinedButton(
                modifier = Modifier.weight(1f),
                onClick = {
                    deletePassword = ""
                    deleteError = null
                    showDeleteDialog = true
                },
            ) {
                Text("注销账号", color = MaterialTheme.colorScheme.error)
            }
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { if (!deleting) showDeleteDialog = false },
            title = { Text("确认注销校园评价账号？") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "注销后将永久移除你在食堂评价和课程评价中的全部评价、收藏、点赞及账号数据，无法恢复。此操作不影响学校统一认证（CAS）账号。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    GlassOutlinedTextField(
                        value = deletePassword,
                        onValueChange = {
                            if (it.length <= 72) deletePassword = it
                            deleteError = null
                        },
                        label = { Text("输入当前密码确认") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    deleteError?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !deleting && deletePassword.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    onClick = {
                        deleting = true
                        deleteError = null
                        scope.launch {
                            when (val res = repository.deleteAccount(deletePassword, expected)) {
                                is CommunityAuthResult.Success -> {
                                    showDeleteDialog = false
                                    onAccountDeleted()
                                }
                                is CommunityAuthResult.Failure -> {
                                    deleteError = res.error.message
                                }
                            }
                            deleting = false
                        }
                    },
                ) {
                    Text(if (deleting) "注销中…" else "永久注销")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !deleting,
                    onClick = { showDeleteDialog = false },
                ) {
                    Text("取消")
                }
            },
        )
    }
}
