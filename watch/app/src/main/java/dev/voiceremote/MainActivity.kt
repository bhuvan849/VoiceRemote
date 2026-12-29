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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.AutoCenteringParams
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.Colors
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.input.RemoteInputIntentHelper

val COLORS = Colors(primary = Color(0xFF9DB4FF), onPrimary = Color(0xFF10183A), surface = Color(0xFF1F2844))

class MainActivity : ComponentActivity() {
    private val model: RemoteViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Set when the user tapped the tile.
        val speakNow = intent?.getBooleanExtra(EXTRA_SPEAK, false) == true
        setContent {
            MaterialTheme(colors = COLORS) {
                Remote(model, speakNow)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        model.startWatching()
    }

    override fun onStop() {
        super.onStop()
        model.stopWatching()
    }

    companion object {
        const val EXTRA_SPEAK = "speak"
    }
}

@Composable
private fun Remote(model: RemoteViewModel, speakNow: Boolean) {
    val context = LocalContext.current
    val speak = rememberSpeech { text ->
        if (TvCommands.isForTv(text) && TvViewModel.isPaired(context)) {
            context.startActivity(Intent(context, TvActivity::class.java).putExtra(TvActivity.EXTRA_SAY, text))
        } else {
            model.send(text)
        }
    }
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
    if (paired) Home(model, speak, typeCode, typeAddress) else Pairing(model, typeCode)
}

@Composable
private fun Pairing(model: RemoteViewModel, typeCode: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
        modifier = Modifier.fillMaxSize().padding(horizontal = 26.dp),
    ) {
        Text(
            when {
                model.busy -> "Pairing…"
                model.status.isNotEmpty() -> model.status
                else -> "Open Voice Remote on your laptop to see its code"
            },
            textAlign = TextAlign.Center,
        )
        Action("Enter code", main = true, enabled = !model.busy, onClick = typeCode)
        val context = LocalContext.current
        Action("TV remote") { context.startActivity(Intent(context, TvActivity::class.java)) }
    }
}

@Composable
private fun Home(model: RemoteViewModel, speak: () -> Unit, typeCode: () -> Unit, typeAddress: () -> Unit) {
    val context = LocalContext.current
    val info = model.info
    val state = rememberScalingLazyListState(initialCenterItemIndex = 1)
    Scaffold(positionIndicator = { PositionIndicator(scalingLazyListState = state) }) {
        ScalingLazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = state,
            autoCentering = AutoCenteringParams(itemIndex = 1),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { Header(info) }
            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Round(R.drawable.icon_mouse, "Mouse", 50) {
                        context.startActivity(Intent(context, MouseActivity::class.java))
                    }
                    Round(R.drawable.icon_mic, "Speak", 78, main = true, enabled = !model.busy, onClick = speak)
                    Round(R.drawable.icon_slides, "Slides", 50) {
                        context.startActivity(Intent(context, SlidesActivity::class.java))
                    }
                }
            }
            item {
                Text(
                    when {
                        model.busy -> "${model.status}…"
                        model.status.isNotEmpty() -> model.status
                        else -> "Tap to speak"
                    },
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    style = MaterialTheme.typography.caption1,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                )
            }
            item {
                Action("TV remote") { context.startActivity(Intent(context, TvActivity::class.java)) }
            }
            items(CONTROLS) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { control ->
                        Round(control.icon, control.name, 50, enabled = !model.busy) { model.send(control.words) }
                    }
                }
            }
            if (info != null && info.routines.isNotEmpty()) {
                item { Heading("Routines") }
                items(info.routines) { name ->
                    Action(name.replaceFirstChar { it.uppercase() }, enabled = !model.busy) { model.send(name) }
                }
            }
            item { Heading("More") }
            item { Action("Find my laptop", enabled = !model.busy) { model.send("find my laptop") } }
            item { Action("Change pairing code", onClick = typeCode) }
            item { Action(model.address?.let { "Laptop: $it" } ?: "Type laptop address", onClick = typeAddress) }
            if (model.address != null) {
                item { Action("Search automatically") { model.useAddress("") } }
            }
        }
    }
}

/** The laptop's name and battery, or that it can't be reached. */
@Composable
private fun Header(info: LaptopStatus?) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 30.dp)) {
        Text(info?.name ?: "Looking for laptop…", maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.caption1)
        if (info != null && info.battery >= 0) {
            Text(
                "${info.battery}%" + if (info.charging) "  Charging" else "",
                style = MaterialTheme.typography.caption2,
                color = if (info.battery <= 20 && !info.charging) MaterialTheme.colors.error
                else MaterialTheme.colors.onSurfaceVariant,
            )
        }
    }
}

/** Each button sends the same [words] you could say. */
private class Control(val icon: Int, val name: String, val words: String)

private val CONTROLS = listOf(
    listOf(
        Control(R.drawable.icon_previous, "Previous track", "previous track"),
        Control(R.drawable.icon_play_pause, "Play or pause", "pause"),
        Control(R.drawable.icon_next, "Next track", "next track"),
    ),
    listOf(
        Control(R.drawable.icon_volume_down, "Volume down", "volume down"),
        Control(R.drawable.icon_mute, "Mute", "mute"),
        Control(R.drawable.icon_volume_up, "Volume up", "volume up"),
    ),
    listOf(
        Control(R.drawable.icon_windows, "Switch window", "switch window"),
        Control(R.drawable.icon_desktop, "Show desktop", "show desktop"),
        Control(R.drawable.icon_lock, "Lock laptop", "lock laptop"),
    ),
)

@Composable
fun Round(
    icon: Int,
    name: String,
    size: Int,
    main: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = if (main) ButtonDefaults.primaryButtonColors() else ButtonDefaults.secondaryButtonColors(),
        modifier = Modifier.size(size.dp),
    ) {
        Icon(painterResource(icon), contentDescription = name, modifier = Modifier.size((size * 0.48f).dp))
    }
}

@Composable
fun Heading(text: String) =
    Text(text, style = MaterialTheme.typography.caption2, color = MaterialTheme.colors.onSurfaceVariant)

@Composable
fun Action(text: String, main: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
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
fun rememberSpeech(onText: (String) -> Unit): () -> Unit {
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
fun rememberTyping(label: String, onText: (String) -> Unit): () -> Unit {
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
