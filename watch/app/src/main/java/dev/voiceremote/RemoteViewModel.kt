package dev.voiceremote

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

class RemoteViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("remote", Context.MODE_PRIVATE)
    private val laptop = Laptop(app)

    /** Made from the pairing code. Null until the watch is paired. */
    var key by mutableStateOf(prefs.getString("key", null))
        private set
    /** Only set if you typed it, for networks where searching doesn't work. */
    var address by mutableStateOf(prefs.getString("address", null))
        private set
    var busy by mutableStateOf(false)
        private set
    var status by mutableStateOf("")
        private set

    /** Null until the laptop has answered. */
    var info by mutableStateOf<LaptopStatus?>(null)
        private set
    private var watching: Job? = null

    /** Keeps the battery and connection up to date while the app is on screen. */
    fun startWatching() {
        watching?.cancel()
        watching = viewModelScope.launch {
            while (true) {
                val key = key
                if (key != null) {
                    info = try {
                        LaptopStatus(JSONObject(laptop.send("status", "", key, address)))
                    } catch (e: RemoteException) {
                        null
                    } catch (e: JSONException) {
                        null // an older version on the laptop
                    }
                }
                delay(if (info == null) 5_000 else 20_000)
            }
        }
    }

    fun stopWatching() {
        watching?.cancel()
    }

    fun send(text: String) {
        val key = key ?: return
        if (busy) return
        busy = true
        status = text
        viewModelScope.launch {
            status = try {
                laptop.send("say", text, key, address)
            } catch (e: RemoteException) {
                e.message.orEmpty()
            } finally {
                busy = false
            }
        }
    }

    fun pair(input: String) {
        val code = input.filter { it in '0'..'9' }
        if (code.length != 10) {
            status = "The code has 10 digits. Try again."
            return
        }
        busy = true
        viewModelScope.launch {
            val made = withContext(Dispatchers.Default) { Sealer.makeKey(code) }
            prefs.edit().putString("key", made).apply()
            key = made
            status = "Paired"
            busy = false
            startWatching()
        }
    }

    fun useAddress(input: String) {
        val typed = input.trim().replace(" ", "")
        if (typed.isNotEmpty() && !Regex("""\d{1,3}(\.\d{1,3}){3}""").matches(typed)) {
            status = "That isn't an address like 192.168.0.5"
            return
        }
        address = typed.ifEmpty { null }
        prefs.edit().putString("address", address).apply()
        status = if (address == null) "Searching automatically" else "Using $typed"
    }

    override fun onCleared() = laptop.close()
}
