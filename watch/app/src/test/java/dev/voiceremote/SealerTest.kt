package dev.voiceremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SealerTest {
    private val key = Sealer.makeKey("1234567890")
    private val text = "The same forty characters on both sides!"

    /** test_remote.py checks the same value, so both sides are known to agree. */
    @Test fun sameResultAsTheLaptop() = assertEquals(
        "000102030405060708090a0b0c0d0e0fb5689404f063ef265ad679c04b31f09793d9b69ba05c25a39f722b484fa9c5fbdd53d70308d4fa22641e72fd340e26e40194cf2d258aa8ad0e8fdc343eedeab5b92cd5d860284774",
        Sealer.seal(key, Sealer.WATCH, text.toByteArray(), ByteArray(16) { it.toByte() }).toHex(),
    )

    @Test fun opensOnlyGenuineMessages() {
        val sealed = Sealer.seal(key, Sealer.LAPTOP, text.toByteArray())
        assertEquals(text, Sealer.unseal(key, Sealer.LAPTOP, sealed)?.decodeToString())
        assertNull(Sealer.unseal(key, Sealer.WATCH, sealed))
        assertNull(Sealer.unseal(Sealer.makeKey("0"), Sealer.LAPTOP, sealed))
        sealed[20] = (sealed[20] + 1).toByte()
        assertNull(Sealer.unseal(key, Sealer.LAPTOP, sealed))
        assertNull(Sealer.unseal(key, Sealer.LAPTOP, ByteArray(5)))
    }
}
