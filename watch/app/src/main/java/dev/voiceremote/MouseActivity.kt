package dev.voiceremote

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material.CompactChip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The whole screen is a touchpad for the laptop. */
class MouseActivity : ComponentActivity() {
    private val model: MouseViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            MaterialTheme(colors = COLORS) {
                Touchpad(model, onClose = { finish() })
            }
        }
    }

    override fun onStop() {
        super.onStop()
        model.release()
    }
}

@Composable
private fun Touchpad(model: MouseViewModel, onClose: () -> Unit) {
    val type = rememberTyping("Text to type", model::type)
    val haptics = LocalHapticFeedback.current
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() } // so that the crown works

    Box(Modifier.fillMaxSize().background(Color(0xFF0B0F1C))) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .onRotaryScrollEvent {
                    model.turn(it.verticalScrollPixels)
                    true
                }
                .focusRequester(focus)
                .focusable()
                .pointerInput(model) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        var travelled = 0f
                        var time = down.uptimeMillis
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            time = change.uptimeMillis
                            if (!change.pressed) break
                            val step = change.positionChange()
                            travelled += step.getDistance()
                            // A finger always wobbles a little, so ignore tiny movements.
                            if (travelled > viewConfiguration.touchSlop / 2) {
                                model.move(step.x, step.y, step.getDistance())
                            }
                            change.consume()
                        }
                        if (travelled <= viewConfiguration.touchSlop / 2) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            model.click(if (time - down.uptimeMillis < 450) "left" else "right")
                        }
                    }
                },
        ) {
            Text(
                model.status.ifEmpty { if (model.dragging) "Dragging. Tap to drop" else "" },
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.caption1,
                color = MaterialTheme.colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 52.dp),
            )
        }
        Small("Close", Modifier.align(Alignment.TopCenter).padding(top = 6.dp), onClick = onClose)
        KeyButton("↵", "Enter", Modifier.align(Alignment.CenterStart).padding(start = 4.dp), onPress = {
            model.press("press enter")
        })
        KeyButton("⌫", "Delete", Modifier.align(Alignment.CenterEnd).padding(end = 4.dp), onPress = {
            model.press("backspace")
        }, onHold = model::deleteWord)
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp),
        ) {
            Small("Type", onClick = type)
            Small("Drag", highlighted = model.dragging, onClick = model::toggleDrag)
        }
    }
}

/** Acts as soon as you touch it. With [onHold], repeats that for as long as you keep holding. */
@Composable
private fun KeyButton(
    symbol: String,
    name: String,
    modifier: Modifier = Modifier,
    onPress: () -> Unit,
    onHold: (() -> Unit)? = null,
) {
    val haptics = LocalHapticFeedback.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(44.dp)
            .background(MaterialTheme.colors.surface, CircleShape)
            .semantics { contentDescription = name }
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onPress()
                    coroutineScope {
                        val repeating = launch {
                            delay(450)
                            while (onHold != null) {
                                onHold()
                                delay(200)
                            }
                        }
                        tryAwaitRelease()
                        repeating.cancel()
                    }
                })
            },
    ) {
        Text(symbol)
    }
}

@Composable
private fun Small(text: String, modifier: Modifier = Modifier, highlighted: Boolean = false, onClick: () -> Unit) {
    CompactChip(
        onClick = onClick,
        label = { Text(text) },
        colors = if (highlighted) ChipDefaults.primaryChipColors() else ChipDefaults.secondaryChipColors(),
        modifier = modifier,
    )
}
