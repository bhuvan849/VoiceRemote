package dev.voiceremote

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

class TvViewModel(app: Application) : AndroidViewModel(app), Pad {
    private val prefs = app.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private val wifi = Wifi(app) {}
    private var tv: LgTv? = null
    private var connecting: Job? = null
    private val oneAtATime = Mutex() // so that button presses arrive in order

    var paired by mutableStateOf(isPaired(app))
        private set
    var ready by mutableStateOf(false)
        private set
    override var status by mutableStateOf("")
        private set
    var apps by mutableStateOf<List<TvItem>>(emptyList())
        private set
    var inputs by mutableStateOf<List<TvItem>>(emptyList())
        private set

    /** Words waiting to be typed when the TV's keyboard opens. */
    var pending by mutableStateOf<String?>(null)
        private set
    private var keyboardOpen = false

    override val canDrag = false
    override val dragging = false

    // Pointer movement not sent yet. Only touched on the main thread.
    private var dx = 0f
    private var dy = 0f
    private var wheel = 0f
    private val moved = Channel<Unit>(Channel.CONFLATED)

    init {
        viewModelScope.launch { for (signal in moved) movePointer() }
    }

    private suspend fun movePointer() {
        val tv = tv?.takeIf { it.isOpen }
        if (tv == null) {
            // Forget it, or the pointer would jump once the TV reconnects.
            dx = 0f
            dy = 0f
            wheel = 0f
            return
        }
        val x = dx.toInt()
        val y = dy.toInt()
        val turn = wheel.toInt()
        // Keep the fractions, so slow movement stays accurate.
        dx -= x
        dy -= y
        wheel -= turn
        try {
            if (x != 0 || y != 0) tv.move(x, y)
            if (turn != 0) tv.scroll(turn)
        } catch (e: RemoteException) {
            status = e.message.orEmpty()
        } catch (e: JSONException) {
            status = "Unexpected answer from the TV."
        }
        delay(16)
    }

    override fun move(x: Float, y: Float, distance: Float) {
        dx += x * boost(distance)
        dy += y * boost(distance)
        moved.trySend(Unit)
    }

    override fun turn(pixels: Float) {
        wheel -= pixels * 0.2f
        moved.trySend(Unit)
    }

    override fun click() {
        if (tv?.isOpen == true) run(TvAction.Click) else connect()
    }

    override fun longClick() = press("BACK")
    override fun toggleDrag() = Unit
    override fun type(text: String) = run(TvAction.Type(text))
    override fun enter() = run(TvAction.Enter)
    override fun delete() = run(TvAction.Delete)
    override fun deleteMore() {
        if (!oneAtATime.isLocked) delete() // wait for the TV, so it stops as soon as you let go
    }

    /** Connects, or does nothing if already connected or trying. */
    fun connect(): Job {
        connecting?.takeIf { it.isActive }?.let { return it }
        return viewModelScope.launch {
            if (tv?.isOpen == true) return@launch
            ready = false
            status = "Looking for your TV…"
            try {
                tv?.close()
                val (found, saved) = LgTv.open(wifi, load()) { status = "Press Accept on the TV" }
                tv = found
                save(saved)
                paired = true
                ready = true
                status = ""
                loadDetails(found)
            } catch (e: RemoteException) {
                status = e.message.orEmpty()
            }
        }.also { connecting = it }
    }

    private suspend fun loadDetails(tv: LgTv) {
        // The TV tells us whenever its own keyboard opens or closes.
        keyboardOpen = false
        tv.follow("com.webos.service.ime/registerRemoteKeyboard") { news ->
            val open = news.optJSONObject("currentWidget")?.optBoolean("focus") ?: return@follow
            viewModelScope.launch {
                keyboardOpen = open
                if (open && pending != null) typePending()
            }
        }
        // Each of these is a bonus, so one that fails is simply left out.
        optional {
            apps = items(tv.ask("com.webos.applicationManager/listLaunchPoints"), "launchPoints", "id", "title")
                .sortedBy { app -> FAVOURITES.indexOfFirst { it in app.title.lowercase() }.let { if (it < 0) 99 else it } }
        }
        optional { inputs = items(tv.ask("tv/getExternalInputList"), "devices", "id", "label") }
        optional {
            val info = tv.ask("com.webos.service.connectionmanager/getinfo")
            val found = listOf("wiredInfo", "wifiInfo")
                .mapNotNull { info.optJSONObject(it)?.optString("macAddress") }.filter { MAC.matches(it) }
            if (found.isNotEmpty()) prefs.edit().putString("mac", found.joinToString(",")).apply()
        }
    }

    private suspend fun optional(work: suspend () -> Unit) {
        try {
            work()
        } catch (e: RemoteException) {
            // Not available on this TV.
        } catch (e: JSONException) {
            // Not in the form we expected.
        }
    }

    private fun items(answer: JSONObject, list: String, id: String, title: String): List<TvItem> {
        val array = answer.optJSONArray(list) ?: JSONArray()
        return List(array.length()) { array.getJSONObject(it) }
            .map { TvItem(it.optString(id), it.optString(title)) }
            .filter { it.id.isNotEmpty() && it.title.isNotEmpty() }
    }

    fun press(button: String) = run(TvAction.Press(button))

    /** Carries out spoken words, waiting for the TV to connect if needed. */
    fun say(text: String) {
        viewModelScope.launch {
            val early = TvCommands.find(text, apps, inputs)
            if (early == TvAction.On) return@launch perform(early)
            connect().join() // also waits for the list of apps
            if (!ready) return@launch
            val action = TvCommands.find(text, apps, inputs)
            if (action == null) status = "I don't know \"$text\"" else perform(action)
        }
    }

    fun run(action: TvAction) {
        viewModelScope.launch { perform(action) }
    }

    private suspend fun perform(action: TvAction): Unit = oneAtATime.withLock {
        try {
            if (action == TvAction.On) return@withLock turnOn()
            val tv = tv?.takeIf { it.isOpen }
            if (tv == null) {
                ready = false
                status = "The TV disconnected. Tap Connect."
                return@withLock
            }
            status = ""
            when (action) {
                is TvAction.Press -> tv.press(action.button)
                TvAction.Click -> tv.click()
                TvAction.Enter -> tv.ask("com.webos.service.ime/sendEnterKey")
                TvAction.Delete -> tv.ask("com.webos.service.ime/deleteCharacters", JSONObject().put("count", 1))
                is TvAction.Volume -> tv.ask("audio/setVolume", JSONObject().put("volume", action.level))
                is TvAction.Open -> {
                    status = "Opening ${action.app.title}"
                    tv.ask("system.launcher/launch", JSONObject().put("id", action.app.id))
                }
                is TvAction.Search -> search(tv, action)
                is TvAction.Input -> {
                    status = action.input.title
                    tv.ask("tv/switchInput", JSONObject().put("inputId", action.input.id))
                }
                is TvAction.Type -> tv.ask("com.webos.service.ime/insertText",
                    JSONObject().put("text", action.text).put("replace", 0))
                TvAction.Off -> {
                    optional { tv.ask("system/turnOff") } // it often switches off before answering
                    ready = false
                    tv.close()
                    status = "TV is off"
                }
                TvAction.On -> Unit
            }
        } catch (e: RemoteException) {
            status = e.message.orEmpty()
            ready = tv?.isOpen == true
        } catch (e: JSONException) {
            status = "Unexpected answer from the TV."
        }
    }

    private suspend fun search(tv: LgTv, action: TvAction.Search) {
        val app = action.app
        if (app == null && keyboardOpen) {
            enterText(tv, action.words)
            return
        }
        if (app != null) {
            val launch = JSONObject().put("id", app.id)
            if ("youtube" in app.id) {
                // YouTube may open its results straight away. If it doesn't, it just opens normally.
                val link = "https://www.youtube.com/tv#/search?q=" + Uri.encode(action.words)
                launch.put("params", JSONObject().put("contentTarget", link))
            }
            tv.ask("system.launcher/launch", launch)
        }
        pending = action.words
        status = "Select the search box${if (app != null) " in ${app.title}" else ""} and I'll type \"${action.words}\""
    }

    /** Types the waiting words. Also works as "try anyway" if the TV didn't say its keyboard was open. */
    fun typePending() {
        val words = pending ?: return
        pending = null
        viewModelScope.launch {
            delay(400) // the box needs a moment before it accepts text
            oneAtATime.withLock {
                try {
                    tv?.takeIf { it.isOpen }?.let { enterText(it, words) }
                } catch (e: RemoteException) {
                    status = e.message.orEmpty()
                }
            }
        }
    }

    fun cancelPending() {
        pending = null
        status = ""
    }

    private suspend fun enterText(tv: LgTv, words: String) {
        tv.ask("com.webos.service.ime/insertText", JSONObject().put("text", words).put("replace", 0))
        delay(300)
        tv.ask("com.webos.service.ime/sendEnterKey")
        status = "Typed \"$words\""
    }

    private suspend fun turnOn() {
        if (tv?.isOpen == true) {
            status = "The TV is already on"
            return
        }
        val addresses = prefs.getString("mac", null)?.split(",")
        if (addresses == null) {
            status = "Connect once while the TV is on, then the watch can turn it on."
            return
        }
        status = "Turning on…"
        LgTv.wake(wifi, addresses)
        delay(6_000)
        connect().join()
        if (!ready) status = "The TV didn't wake. Check that it allows turning on over Wi-Fi."
    }

    fun forget() {
        connecting?.cancel()
        tv?.close()
        tv = null
        prefs.edit().clear().apply()
        paired = false
        ready = false
        apps = emptyList()
        inputs = emptyList()
        pending = null
        status = "Forgotten"
    }

    private fun load(): SavedTv? {
        return SavedTv(
            prefs.getString("host", null) ?: return null,
            prefs.getString("key", null) ?: return null,
            prefs.getString("certificate", null) ?: return null,
        )
    }

    private fun save(tv: SavedTv) = prefs.edit()
        .putString("host", tv.host).putString("key", tv.key).putString("certificate", tv.certificate).apply()

    override fun onCleared() {
        tv?.close()
        wifi.close()
    }

    companion object {
        private const val FILE = "tv"
        private val MAC = Regex("([0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}")
        private val FAVOURITES = listOf("youtube", "netflix", "prime video", "hotstar", "disney", "sony", "zee5", "spotify")

        fun isPaired(context: Context) =
            context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString("key", null) != null
    }
}
