package dev.voiceremote

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.wear.compose.material.MaterialTheme

/** Moves the TV's own pointer, like LG's Magic Remote. A screen of its own, so swiping right doesn't close it. */
class TvMouseActivity : ComponentActivity() {
    private val model: TvViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            MaterialTheme(colors = COLORS) { Touchpad(model, onClose = { finish() }) }
        }
    }

    override fun onStart() {
        super.onStart()
        model.connect()
    }
}
