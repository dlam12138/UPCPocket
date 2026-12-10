package com.upcpocket.app.campusassistant

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput

internal class AssistantKeyboardTap {
    var excluded: PointerId? = null
}

internal val LocalAssistantKeyboardTap = compositionLocalOf<AssistantKeyboardTap?> { null }

internal fun Modifier.dismissesKeyboardOnTap(state: AssistantKeyboardTap, onTap: () -> Unit): Modifier =
    pointerInput(state, onTap) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            state.excluded = null
            val event = awaitPointerEvent(PointerEventPass.Main)
            if (state.excluded != down.id && event.changes.none { it.isConsumed } &&
                waitForUpOrCancellation()?.id == down.id
            ) {
                onTap()
            }
        }
    }

internal fun Modifier.excludesKeyboardTapDismiss(): Modifier = composed {
    val state = LocalAssistantKeyboardTap.current ?: return@composed this
    pointerInput(state) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            state.excluded = down.id
        }
    }
}
