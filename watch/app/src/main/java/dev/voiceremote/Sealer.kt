package dev.voiceremote

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encrypts and signs everything sent between the watch and the laptop.
 * It must do exactly the same as security.py on the laptop.
 *
 * A sealed message is: 16 random bytes + encrypted text + 32-byte signature
 */
object Sealer {
    const val WATCH = "watch"
    const val LAPTOP = "laptop"
    const val NONCE = 16
    private const val SIGNATURE = 32
    private val random = SecureRandom()

    /** Deliberately slow (about a second on a watch), so it runs once and the key is kept. */
    fun makeKey(code: String): String {
        val spec = PBEKeySpec(code.toCharArray(), "voice-remote".toByteArray(), 200_000, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded.toHex()
    }

    fun seal(key: String, sender: String, data: ByteArray, nonce: ByteArray = newNonce()): ByteArray {
        val sealed = nonce + scramble(key.fromHex(), sender, nonce, data)
        return sealed + signature(key.fromHex(), sender, sealed)
    }

    /** Returns the original bytes, or null if it isn't genuine. */
    fun unseal(key: String, sender: String, sealed: ByteArray): ByteArray? {
        if (sealed.size < NONCE + SIGNATURE) return null
        val body = sealed.copyOfRange(0, sealed.size - SIGNATURE)
        val signature = sealed.copyOfRange(sealed.size - SIGNATURE, sealed.size)
        if (!MessageDigest.isEqual(signature(key.fromHex(), sender, body), signature)) return null
        return scramble(key.fromHex(), sender, body.copyOf(NONCE), body.copyOfRange(NONCE, body.size))
    }

    /** Encrypts, and also decrypts: doing it twice gives back the original. */
    private fun scramble(key: ByteArray, sender: String, nonce: ByteArray, data: ByteArray): ByteArray {
        val secret = hmac(key, "$sender encrypt".toByteArray())
        val out = data.copyOf()
        for (start in data.indices step 32) {
            val block = start / 32
            val count = byteArrayOf((block shr 24).toByte(), (block shr 16).toByte(), (block shr 8).toByte(), block.toByte())
            val stream = hmac(secret, nonce + count)
            for (i in start until minOf(start + 32, data.size)) {
                out[i] = (data[i].toInt() xor stream[i - start].toInt()).toByte()
            }
        }
        return out
    }

    private fun signature(key: ByteArray, sender: String, data: ByteArray) =
        hmac(hmac(key, "$sender sign".toByteArray()), data)

    private fun hmac(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }

    private fun newNonce() = ByteArray(NONCE).also { random.nextBytes(it) }
}

fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
private fun String.fromHex() = chunked(2).map { it.toInt(16).toByte() }.toByteArray()
