package dev.voiceremote

import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Proves to the laptop that a command came from this watch.
 * It must do exactly the same as security.py on the laptop.
 */
object Signer {
    /** Deliberately slow (about a second on a watch), so it runs once and the key is kept. */
    fun makeKey(code: String): String {
        val spec = PBEKeySpec(code.toCharArray(), "voice-remote".toByteArray(), 200_000, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded.toHex()
    }

    fun sign(key: String, body: ByteArray): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key.fromHex(), "HmacSHA256"))
        return mac.doFinal(body).toHex()
    }

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
    private fun String.fromHex() = chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
