package dev.voiceremote

/** Whatever the touchpad screen controls: the laptop's mouse or the TV's pointer. */
interface Pad {
    /** Shown in the middle of the touchpad. Empty when all is well. */
    val status: String
    val canDrag: Boolean
    val dragging: Boolean

    fun move(x: Float, y: Float, distance: Float)
    /** The crown was turned. */
    fun turn(pixels: Float)
    fun click()
    /** Pressed and held, then let go. */
    fun longClick()
    fun toggleDrag()
    fun type(text: String)
    fun enter()
    fun delete()
    /** Called again and again while delete is held. */
    fun deleteMore()
}

/** Fast swipes move further than slow ones, so you can be both quick and precise. */
fun boost(distance: Float) = (1.2f + distance * 0.08f).coerceAtMost(4f)
