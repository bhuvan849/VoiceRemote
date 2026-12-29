package dev.voiceremote

import android.app.RemoteInput
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.AutoCenteringParams
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.Colors
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.input.RemoteInputIntentHelper

class MainActivity : ComponentActivity() {
    private val model: RemoteViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Set when the user tapped the tile.
        val speakNow = intent?.getBooleanExtra(EXTRA_SPEAK, false) == true
        setContent {
            MaterialTheme(colors = Colors(primary = Color(0xFF9DB4FF), onPrimary = Color(0xFF10183A))) {
                Remote(model, speakNow)
            }
        }
    }

    companion object {
        const val EXTRA_SPEAK = "speak"
    }
}

/** Buttons for the commands you'd use most. Each sends the same words you could say. */
private val SHORTCUTS = listOf("Play / pause" to "pause", "Volume up" to "volume up",
    "Volume down" to "volume down", "Next slide" to "next slide", "Lock PC" to "lock pc")

@Composable
private fun Remote(model: RemoteViewModel, speakNow: Boolean) {
    val speak = rememberSpeech(model::send)
    val typeCode = rememberTyping("10-digit pairing code", model::pair)
    val typeAddress = rememberTyping("Laptop address", model::useAddress)
    val paired = model.key != null

    // Listen once when opened from the tile, not again if the screen is recreated.
    var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (speakNow && paired && !asked) {
            asked = true
            speak()
        }
    }

    val state = rememberScalingLazyListState(initialCenterItemIndex = 1)
    Scaffold(positionIndicator = { PositionIndicator(scalingLazyListState = state) }) {
        ScalingLazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = state,
            autoCentering = AutoCenteringParams(itemIndex = 1),
        ) {
            item {
                Text(
                    when {
                        model.busy && paired -> "${model.status}…"
                        model.busy -> "Pairing…"
                        !paired && model.status == "Tap Speak" -> "Start server.py on the laptop, then enter its code"
                        else -> model.status
                    },
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
            }
            if (!paired) {
                item { Action("Enter code", main = true, enabled = !model.busy, onClick = typeCode) }
            } else {
                item { Action("Speak", main = true, enabled = !model.busy, onClick = speak) }
                items(SHORTCUTS) { (label, words) ->
                    Action(label, enabled = !model.busy) { model.send(words) }
                }
                item { Action("Change pairing code", onClick = typeCode) }
                item {
                    Action(model.address?.let { "Laptop: $it" } ?: "Type laptop address", onClick = typeAddress)
                }
                if (model.address != null) {
                    item { Action("Search automatically") { model.useAddress("") } }
                }
            }
        }
    }
}

@Composable
private fun Action(text: String, main: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Chip(
        onClick = onClick,
        enabled = enabled,
        label = { Text(text, maxLines = 2) },
        colors = if (main) ChipDefaults.primaryChipColors() else ChipDefaults.secondaryChipColors(),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Goes straight to listening. If the watch has no speech screen, uses the normal input screen. */
@Composable
private fun rememberSpeech(onText: (String) -> Unit): () -> Unit {
    val typing = rememberTyping("Command", onText)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val text = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!text.isNullOrBlank()) onText(text)
    }
    return {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        try {
            launcher.launch(intent)
        } catch (e: ActivityNotFoundException) {
            typing()
        }
    }
}

/** Opens the watch's own input screen, which offers keyboard and voice. */
@Composable
private fun rememberTyping(label: String, onText: (String) -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val text = result.data?.let { RemoteInput.getResultsFromIntent(it) }?.getCharSequence(INPUT_KEY)
        if (!text.isNullOrBlank()) onText(text.toString())
    }
    return remember(launcher, label) {
        {
            val input = RemoteInput.Builder(INPUT_KEY).setLabel(label).build()
            val intent = RemoteInputIntentHelper.createActionRemoteInputIntent()
            RemoteInputIntentHelper.putRemoteInputsExtra(intent, listOf(input))
            launcher.launch(intent)
        }
    }
}

private const val INPUT_KEY = "text"
