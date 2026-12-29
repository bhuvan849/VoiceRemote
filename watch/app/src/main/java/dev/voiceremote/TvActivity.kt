package dev.voiceremote

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.AutoCenteringParams
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text

/** A remote for LG TVs. It talks to the TV directly, so the laptop can be off. */
class TvActivity : ComponentActivity() {
    private val model: TvViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Set when you said something like "open Netflix on TV" on the main screen.
        val said = intent?.getStringExtra(EXTRA_SAY)
        if (savedInstanceState == null && said != null) model.say(said)
        setContent {
            MaterialTheme(colors = COLORS) { Tv(model) }
        }
    }

    override fun onStart() {
        super.onStart()
        if (model.paired) model.connect() // the first time, wait for you to press Connect
    }

    companion object {
        const val EXTRA_SAY = "say"
    }
}

@Composable
private fun Tv(model: TvViewModel) {
    val speak = rememberSpeech(model::say)
    val type = rememberTyping("Text to type") { model.run(TvAction.Type(it)) }
    if (model.ready) TvRemote(model, speak, type) else TvConnect(model)
}

@Composable
private fun TvConnect(model: TvViewModel) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        modifier = Modifier.fillMaxSize().padding(horizontal = 26.dp),
    ) {
        Text(
            model.status.ifEmpty { "Turn on your LG TV, then tap Connect" },
            textAlign = TextAlign.Center,
            maxLines = 5,
            style = MaterialTheme.typography.caption1,
        )
        Action("Connect", main = true) { model.connect() }
        if (model.paired) Action("Turn on TV") { model.run(TvAction.On) }
    }
}

@Composable
private fun TvRemote(model: TvViewModel, speak: () -> Unit, type: () -> Unit) {
    val context = LocalContext.current
    var playing by rememberSaveable { mutableStateOf(true) }
    val state = rememberScalingLazyListState(initialCenterItemIndex = 0)
    Scaffold(positionIndicator = { PositionIndicator(scalingLazyListState = state) }) {
        ScalingLazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = state,
            autoCentering = AutoCenteringParams(itemIndex = 0),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { Arrows(model::press) }
            item {
                Text(
                    model.status,
                    textAlign = TextAlign.Center,
                    maxLines = 4,
                    style = MaterialTheme.typography.caption2,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                )
            }
            if (model.pending != null) {
                item { Action("Type it now", main = true, onClick = model::typePending) }
                item { Action("Cancel", onClick = model::cancelPending) }
            }
            item {
                Three {
                    Round(R.drawable.icon_back, "Back", 50) { model.press("BACK") }
                    Round(R.drawable.icon_mic, "Speak", 50, main = true, onClick = speak)
                    Round(R.drawable.icon_home, "Home", 50) { model.press("HOME") }
                }
            }
            item {
                Three {
                    Round(R.drawable.icon_volume_down, "Volume down", 50) { model.press("VOLUMEDOWN") }
                    Round(R.drawable.icon_mute, "Mute", 50) { model.press("MUTE") }
                    Round(R.drawable.icon_volume_up, "Volume up", 50) { model.press("VOLUMEUP") }
                }
            }
            item {
                Three {
                    Round(R.drawable.icon_rewind, "Rewind", 50) { model.press("REWIND") }
                    Round(R.drawable.icon_play_pause, "Play or pause", 50) {
                        model.press(if (playing) "PAUSE" else "PLAY")
                        playing = !playing
                    }
                    Round(R.drawable.icon_forward, "Fast forward", 50) { model.press("FASTFORWARD") }
                }
            }
            item { Action("Mouse", main = true) { context.startActivity(Intent(context, TvMouseActivity::class.java)) } }
            item { Action("Type", onClick = type) }
            if (model.apps.isNotEmpty()) {
                item { Heading("Apps") }
                items(model.apps) { app -> Action(app.title) { model.run(TvAction.Open(app)) } }
            }
            if (model.inputs.isNotEmpty()) {
                item { Heading("Inputs") }
                items(model.inputs) { input -> Action(input.title) { model.run(TvAction.Input(input)) } }
            }
            item { Heading("TV") }
            item { Action("Turn off TV") { model.run(TvAction.Off) } }
            item { Action("Forget this TV", onClick = model::forget) }
        }
    }
}

@Composable
private fun Three(content: @Composable () -> Unit) = Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { content() }

/** Arrows around an OK button. */
@Composable
private fun Arrows(press: (String) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Round(R.drawable.icon_up, "Up", 50) { press("UP") }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Round(R.drawable.icon_left, "Left", 50) { press("LEFT") }
            Button(onClick = { press("ENTER") }, modifier = Modifier.size(62.dp)) { Text("OK") }
            Round(R.drawable.icon_right, "Right", 50) { press("RIGHT") }
        }
        Round(R.drawable.icon_down, "Down", 50) { press("DOWN") }
    }
}
