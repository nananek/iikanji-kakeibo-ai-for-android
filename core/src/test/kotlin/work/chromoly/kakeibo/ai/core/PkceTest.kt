package work.chromoly.kakeibo.ai.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom

class PkceTest {

    /** 独立に計算した値 (openssl/python の SHA-256 + base64url) との照合。 */
    @Test
    fun `challenge matches an independently computed S256 vector`() {
        val verifier = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-._~abc"
        assertEquals(
            "dYSqskoTcWrpu8GYY0XpWlzOc0c5rd9YO3uAgh_zmV4",
            Pkce.challenge(verifier),
        )
    }

    @Test
    fun `verifier is 64 unreserved characters`() {
        val verifier = Pkce.verifier(SecureRandom())
        assertEquals(64, verifier.length)
        assertTrue(verifier.all { it.isLetterOrDigit() || it in "-._~" })
    }

    @Test
    fun `state is url safe and unique`() {
        val a = Pkce.newState()
        val b = Pkce.newState()
        assertTrue(a != b)
        assertTrue(a.none { it == '+' || it == '/' || it == '=' })
    }
}
