package dev.voiceremote

import android.os.Bundle
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.CompactChip
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import kotlinx.coroutines.delay

/** Next and back for presentations, with a timer that buzzes before your time is up. */
class SlidesActivity : ComponentActivity() {
    private val model: MouseViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            MaterialTheme(colors = COLORS) { Slides(model, ::buzz) }
        }
    }

    private fun buzz(times: Int) {
        val pattern = LongArray(times * 2) { if (it % 2 == 0) 150L else 350L }
        getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(pattern, -1))
    }
}

private val LENGTHS = listOf(0, 5, 10, 15, 20, 30, 45, 60)

@Composable
private fun Slides(model: MouseViewModel, buzz: (Int) -> Unit) {
    var length by rememberSaveable { mutableIntStateOf(0) } // minutes, 0 for no limit
    var started by rememberSaveable { mutableLongStateOf(0L) } // 0 until the first slide
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val passed = if (started == 0L) 0 else ((now - started) / 1000).toInt().coerceAtLeast(0)
    val left = length * 60 - passed

    LaunchedEffect(started) {
        while (started != 0L) {
            now = SystemClock.elapsedRealtime()
            delay(500)
        }
    }
    // Two buzzes with five minutes left (one minute for short talks), and four when time is up.
    val warning = if (length > 5) 300 else 60
    val stage = when {
        length == 0 || started == 0L -> 0
        left <= 0 -> 2
        left <= warning -> 1
        else -> 0
    }
    LaunchedEffect(stage) { if (stage > 0) buzz(stage * 2) }

    fun go(words: String) {
        if (started == 0L) started = SystemClock.elapsedRealtime()
        model.press(words)
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
    ) {
        Text(
            clock(if (length == 0) passed else left),
            style = MaterialTheme.typography.title2,
            color = when (stage) {
                2 -> MaterialTheme.colors.error
                1 -> MaterialTheme.colors.primary
                else -> MaterialTheme.colors.onBackground
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Round(R.drawable.icon_previous, "Previous slide", 54) { go("previous slide") }
            Round(R.drawable.icon_next, "Next slide", 92, main = true) { go("next slide") }
        }
        if (model.status.isNotEmpty()) {
            Text(model.status, maxLines = 2, textAlign = TextAlign.Center, style = MaterialTheme.typography.caption2)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CompactChip(
                onClick = { length = LENGTHS[(LENGTHS.indexOf(length) + 1) % LENGTHS.size] },
                label = { Text(if (length == 0) "No limit" else "$length min") },
                colors = ChipDefaults.secondaryChipColors(),
            )
            CompactChip(
                onClick = { if (started == 0L) go("start slideshow") else started = 0L },
                label = { Text(if (started == 0L) "Start" else "Reset") },
                colors = ChipDefaults.secondaryChipColors(),
            )
        }
    }
}

/** 125 gives 2:05, and -5 gives -0:05. */
private fun clock(seconds: Int): String {
    val size = kotlin.math.abs(seconds)
    return (if (seconds < 0) "-" else "") + "${size / 60}:${(size % 60).toString().padStart(2, '0')}"
}
