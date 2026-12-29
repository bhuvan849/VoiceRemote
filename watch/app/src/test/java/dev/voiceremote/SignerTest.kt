package dev.voiceremote

import org.junit.Assert.assertEquals
import org.junit.Test

class SignerTest {
    /** The laptop has the same test, so both sides are known to agree. */
    @Test fun sameSignatureAsTheLaptop() = assertEquals(
        "df5371fc393cf29735ea8642ed9ce954d2ca775efd2a518cc2654ad78ed48e1d",
        Signer.sign(Signer.makeKey("1234567890"), "{\"text\":\"pause\"}".toByteArray()),
    )
}
