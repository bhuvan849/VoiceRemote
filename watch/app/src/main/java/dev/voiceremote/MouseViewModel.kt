package dev.voiceremote

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MouseViewModel(app: Application) : AndroidViewModel(app), Pad {
    private class Message(val kind: String, val value: Any)

    private val prefs = app.getSharedPreferences("remote", Context.MODE_PRIVATE)
    private val key = prefs.getString("key", null)
    private val address = prefs.getString("address", null)
    private val laptop = Laptop(app)

    override var status by mutableStateOf("Connecting…")
        private set
    override val canDrag = true
    override var dragging by mutableStateOf(false)
        private set

    /** True from asking the laptop to hold its button until it confirms letting go. */
    private var held = false

    /** How many messages the laptop hasn't answered yet. */
    private var waiting = 0

    // Movement not sent yet. Only touched on the main thread.
    private var dx = 0f
    private var dy = 0f
    private var wheel = 0f
    private val moved = Channel<Unit>(Channel.CONFLATED)

    /** Clicks and typing go one at a time, so they always arrive in order. */
    private val messages = Channel<Message>(Channel.UNLIMITED)

    init {
        if (key == null) {
            status = "Enter the pairing code first"
        } else {
            queue(Message("hello", ""))
            viewModelScope.launch { for (message in messages) deliver(key, message) }
            viewModelScope.launch { for (signal in moved) movePointer(key) }
        }
    }

    private fun queue(message: Message) {
        waiting++
        messages.trySend(message)
    }

    private suspend fun deliver(key: String, message: Message) {
        status = try {
            val answer = laptop.send(message.kind, message.value, key, address)
            if (message.kind == "hold" && message.value == false) held = dragging
            if (answer in QUIET) "" else answer
        } catch (e: RemoteException) {
            if (message.kind == "hold") dragging = false
            "${e.message}\n\nTap to try again"
        }
        waiting--
    }

    private suspend fun movePointer(key: String) {
        val x = dx.toInt()
        val y = dy.toInt()
        val turn = wheel.toInt()
        // Keep the fractions, so slow movement stays accurate.
        dx -= x
        dy -= y
        wheel -= turn
        if (x != 0 || y != 0 || turn != 0) laptop.point(x, y, turn, key, address)
        delay(12) // about 80 times a second is plenty
    }

    override fun move(x: Float, y: Float, distance: Float) {
        dx += x * boost(distance)
        dy += y * boost(distance)
        moved.trySend(Unit)
    }

    override fun turn(pixels: Float) {
        wheel -= pixels * 2f
        moved.trySend(Unit)
    }

    override fun click() = click("left")
    override fun longClick() = click("right")
    override fun enter() = press("press enter")
    override fun delete() = press("backspace")

    private fun click(kind: String) {
        if (dragging) return toggleDrag() // a tap drops what you're dragging
        queue(Message("click", kind))
    }

    override fun toggleDrag() {
        dragging = !dragging
        if (dragging) held = true
        queue(Message("hold", dragging))
    }

    /** Sends a key press using the same words you could say. */
    fun press(words: String) {
        queue(Message("say", words))
    }

    /**
     * Holding delete removes a whole word at a time. Waits for the laptop between words,
     * so that it stops as soon as you let go.
     */
    override fun deleteMore() {
        if (waiting == 0) press("delete word")
    }

    override fun type(text: String) {
        queue(Message("type", text))
    }

    /** Never leave the laptop's mouse button held down after the touchpad closes. */
    fun release() {
        if (dragging) toggleDrag()
    }

    override fun onCleared() {
        val letGo = held
        // This has to outlive the screen, so that the button is let go before disconnecting.
        CoroutineScope(Dispatchers.IO).launch {
            if (letGo && key != null) runCatching { laptop.send("hold", false, key, address) }
            laptop.close()
        }
    }

    private companion object {
        val QUIET = setOf("Ready", "Clicked", "Typed", "Deleted", "Deleted word", "Pressed enter", "Next slide", "Previous slide",
            "Slideshow started", "Dragging", "Dropped")
    }
}
