package dev.voiceremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvCommandsTest {
    private val youtube = TvItem("youtube.leanback.v4", "YouTube")
    private val music = TvItem("ytmusic", "YouTube Music")
    private val prime = TvItem("amazon", "Prime Video")
    private val hotstar = TvItem("hotstar", "JioHotstar")
    private val hdmi = TvItem("HDMI_2", "HDMI 2")

    private fun find(text: String) = TvCommands.find(text, listOf(music, youtube, prime, hotstar), listOf(hdmi))

    @Test fun understands() {
        assertEquals(TvAction.Open(youtube), find("Open YouTube on TV"))
        assertEquals(TvAction.Open(youtube), find("open you tube"))
        assertEquals(TvAction.Open(prime), find("watch Prime on the TV."))
        assertEquals(TvAction.Input(hdmi), find("Switch to HDMI two"))
        assertEquals(TvAction.Press("VOLUMEUP"), find("volume up on my TV"))
        assertEquals(TvAction.Press("PAUSE"), find("TV pause"))
        assertEquals(TvAction.Volume(20), find("set volume to 20%"))
        assertEquals(TvAction.Off, find("Turn off the TV"))
        assertEquals(TvAction.On, find("switch the TV on"))
        assertEquals(TvAction.Type("Stranger Things!"), find("type Stranger Things!"))
    }

    @Test fun searches() {
        assertEquals(TvAction.Search("harry potter", hotstar), find("Search Harry Potter on Hotstar"))
        assertEquals(TvAction.Search("harry potter", hotstar), find("search Hotstar for Harry Potter on TV"))
        assertEquals(TvAction.Search("lofi music", youtube), find("play lofi music on YouTube"))
        assertEquals(TvAction.Search("harry potter", null), find("search for Harry Potter"))
        assertEquals(TvAction.Search("life in space", null), find("search for life in space"))
    }

    @Test fun ignoresTheRest() {
        for (text in listOf("", "volume 300", "open fridge", "dance on TV", "u")) assertNull(text, find(text))
    }

    @Test fun knowsWhichCommandsAreForTheTv() {
        for (text in listOf("open Netflix on TV", "turn off the TV", "TV mute")) assertTrue(text, TvCommands.isForTv(text))
        for (text in listOf("open Netflix", "type I saw it on TV", "volume up")) assertFalse(text, TvCommands.isForTv(text))
    }
}
