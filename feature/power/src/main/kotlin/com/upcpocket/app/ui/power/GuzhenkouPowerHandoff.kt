package com.upcpocket.app.ui.power

import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.InputType
import android.widget.EditText
import android.widget.Toast
import com.upcpocket.app.data.power.PowerCampusEntries
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

class GuzhenkouPowerHandoff(private val context: Context) {
    private var dialog: AlertDialog? = null
    private var input: EditText? = null
    var enabled: Boolean = false

    fun close() {
        input?.text?.clear()
        input = null
        dialog?.dismiss()
        dialog = null
    }

    fun open() {
    if (!enabled) return
    close()
    val input = EditText(context).apply {
        hint = "请输入本人学号"
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        isSaveEnabled = false
    }
    val dialog = AlertDialog.Builder(context)
        .setTitle("古镇口西区本科生电费")
        .setMessage("仅供本人使用。学校页面使用 HTTP，学号会明文传输，并可被浏览器看到。")
        .setView(input)
        .setNegativeButton("取消", null)
        .setPositiveButton("打开学校页面", null)
        .create()
    dialog.setOnShowListener {
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val url = PowerCampusEntries.guzhenkouUrl(input.text.toString())
            if (url == null) {
                input.error = "请输入完整学号"
            } else {
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE))
                    dialog.dismiss()
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(context, "没有找到可用的浏览器", Toast.LENGTH_SHORT).show()
                } catch (_: SecurityException) {
                    Toast.makeText(context, "系统未允许打开此网页", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    dialog.setOnDismissListener {
        input.text.clear()
        if (this.dialog === dialog) { this.dialog = null; this.input = null }
    }
    this.input = input
    this.dialog = dialog
    dialog.show()
    }
}

@Composable
fun rememberGuzhenkouPowerHandoff(active: Boolean): GuzhenkouPowerHandoff {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val handoff = remember(context) { GuzhenkouPowerHandoff(context) }
    DisposableEffect(owner, handoff, active) {
        handoff.enabled = active && owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        if (!handoff.enabled) handoff.close()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) handoff.enabled = active
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_DESTROY) {
                handoff.enabled = false
                handoff.close()
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { handoff.enabled = false; owner.lifecycle.removeObserver(observer); handoff.close() }
    }
    return handoff
}
