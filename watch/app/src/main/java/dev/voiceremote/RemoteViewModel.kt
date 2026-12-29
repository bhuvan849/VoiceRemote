package dev.voiceremote

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class RemoteViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("remote", Context.MODE_PRIVATE)
    private val laptop = Laptop(app)
    private var found: String? = null

    /** Made from the pairing code. Null until the watch is paired. */
    var key by mutableStateOf(prefs.getString("key", null))
        private set
    /** Only set if you typed it, for networks where searching doesn't work. */
    var address by mutableStateOf(prefs.getString("address", null))
        private set
    var busy by mutableStateOf(false)
        private set
    var status by mutableStateOf("Tap Speak")
        private set

    fun send(text: String) {
        val key = key ?: return
        if (busy) return
        busy = true
        status = text
        viewModelScope.launch {
            status = try {
                val answer = laptop.send(text, key, address ?: found)
                found = answer.host // so the next command doesn't need to search
                answer.message
            } catch (e: RemoteException) {
                found = null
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
            val made = withContext(Dispatchers.Default) { Signer.makeKey(code) }
            prefs.edit().putString("key", made).apply()
            key = made
            status = "Code saved. Tap Speak."
            busy = false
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
