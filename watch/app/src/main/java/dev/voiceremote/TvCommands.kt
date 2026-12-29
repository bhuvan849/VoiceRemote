package dev.voiceremote

/** An app or input on the TV. */
data class TvItem(val id: String, val title: String)

/** Something the TV can do. */
sealed interface TvAction {
    /** The same as pressing a button on LG's own remote. */
    data class Press(val button: String) : TvAction
    data class Volume(val level: Int) : TvAction
    data class Open(val app: TvItem) : TvAction
    data class Input(val input: TvItem) : TvAction
    /** [app] is null to search in whatever is open now. */
    data class Search(val words: String, val app: TvItem?) : TvAction
    data class Type(val text: String) : TvAction
    data object Click : TvAction
    data object Enter : TvAction
    data object Delete : TvAction
    data object Off : TvAction
    data object On : TvAction
}

/** Turns spoken words into a [TvAction]. Has no Android code, so it's easy to test. */
object TvCommands {
    private val ENDING = Regex("""\s+(on|in|of) (the |my )?(tv|television|t v)[.!?]?\s*$""", RegexOption.IGNORE_CASE)

    private val BUTTONS = mapOf(
        "VOLUMEUP" to listOf("volume up", "louder", "increase volume"),
        "VOLUMEDOWN" to listOf("volume down", "quieter", "decrease volume"),
        "MUTE" to listOf("mute", "unmute"),
        "PLAY" to listOf("play", "resume"),
        "PAUSE" to listOf("pause"),
        "STOP" to listOf("stop"),
        "REWIND" to listOf("rewind"),
        "FASTFORWARD" to listOf("fast forward", "forward"),
        "HOME" to listOf("home", "go home"),
        "BACK" to listOf("back", "go back"),
        "EXIT" to listOf("exit"),
        "ENTER" to listOf("ok", "okay", "enter", "select"),
        "UP" to listOf("up"),
        "DOWN" to listOf("down"),
        "LEFT" to listOf("left"),
        "RIGHT" to listOf("right"),
        "CHANNELUP" to listOf("channel up", "next channel"),
        "CHANNELDOWN" to listOf("channel down", "previous channel"),
        "MENU" to listOf("menu", "settings"),
        "INFO" to listOf("info"),
    ).flatMap { (button, phrases) -> phrases.map { it to button } }.toMap()

    /** True for things like "open Netflix on TV" or "turn off the TV", but not for dictation. */
    fun isForTv(text: String) = !text.trim().startsWith("type ", ignoreCase = true) &&
        (ENDING.containsMatchIn(text) || tidy(text).startsWith("tv ") || tidy(text) in POWER)

    fun find(text: String, apps: List<TvItem>, inputs: List<TvItem>): TvAction? {
        Regex("""\s*type\s+(.+?)\s*""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .matchEntire(text)?.let { return TvAction.Type(it.groupValues[1]) }

        POWER[tidy(text)]?.let { return it }
        val words = tidy(ENDING.replace(text, "")).removePrefix("tv ").removePrefix("press ")
        BUTTONS[words]?.let { return TvAction.Press(it) }
        when (words) {
            "click" -> return TvAction.Click
            "turn off", "switch off", "off" -> return TvAction.Off
            "turn on", "switch on", "on" -> return TvAction.On
        }
        Regex("""(?:set )?volume (?:to )?(\d{1,3})(?: percent)?""").matchEntire(words)?.let {
            val level = it.groupValues[1].toInt()
            return if (level <= 100) TvAction.Volume(level) else null
        }
        search(words, apps)?.let { return it }
        val name = Regex("""(?:open|start|launch|switch to|go to|watch) (.+)""").matchEntire(words)
            ?.groupValues?.get(1) ?: words
        // "HDMI one" and "HDMI 1" should both work.
        val number = NUMBERS.entries.fold(name) { all, (word, digit) -> all.replace(Regex("\\b$word\\b"), digit) }
        match(number, inputs)?.let { return TvAction.Input(it) }
        match(name, apps)?.let { return TvAction.Open(it) }
        return null
    }

    private fun search(words: String, apps: List<TvItem>): TvAction? {
        // "search harry potter on hotstar"
        Regex("""(?:search|find|play|look) (?:for )?(.+) (?:on|in) (.+)""").matchEntire(words)?.let {
            val (what, name) = it.destructured
            match(name, apps)?.let { app -> return TvAction.Search(what, app) }
        }
        // "search hotstar for harry potter"
        Regex("""search (.+?) for (.+)""").matchEntire(words)?.let {
            val (name, what) = it.destructured
            match(name, apps)?.let { app -> return TvAction.Search(what, app) }
        }
        return Regex("""(?:search|find) (?:for )?(.+)""").matchEntire(words)
            ?.let { TvAction.Search(it.groupValues[1], null) }
    }

    /** Prefers an exact name, then the shortest that contains all the words, ignoring spaces. */
    private fun match(name: String, items: List<TvItem>): TvItem? {
        val wanted = name.replace(" ", "")
        if (wanted.length < 2) return null
        val named = items.map { it to tidy(it.title).replace(" ", "") }
        return named.firstOrNull { it.second == wanted }?.first
            ?: named.filter { wanted in it.second && wanted.length >= 4 }.minByOrNull { it.second.length }?.first
    }

    /** Lower case, no punctuation, single spaces. */
    private fun tidy(text: String) =
        text.lowercase().replace(Regex("""[^\p{L}\p{N}\p{M}\s]"""), " ").trim().replace(Regex("""\s+"""), " ")

    private val NUMBERS = mapOf("one" to "1", "two" to "2", "three" to "3", "four" to "4")
    private val POWER = buildMap {
        for (tv in listOf("tv", "the tv", "my tv", "television")) {
            for (verb in listOf("turn", "switch")) {
                put("$verb off $tv", TvAction.Off)
                put("$verb $tv off", TvAction.Off)
                put("$verb on $tv", TvAction.On)
                put("$verb $tv on", TvAction.On)
            }
        }
    }
}
