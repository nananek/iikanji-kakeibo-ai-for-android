package work.chromoly.kakeibo.ai.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OAuthRedirectTest {

    private val redirect = "work.chromoly.kakeibo.ai:/oauth2redirect"

    @Test
    fun `code and state are decoded`() {
        val parsed = OAuthRedirect.parse("$redirect?code=abc123&state=xyz")
        assertEquals("abc123", parsed?.code)
        assertEquals("xyz", parsed?.state)
        assertNull(parsed?.error)
    }

    @Test
    fun `error is decoded`() {
        val parsed = OAuthRedirect.parse("$redirect?error=access_denied&state=s1")
        assertEquals("access_denied", parsed?.error)
        assertNull(parsed?.code)
    }

    @Test
    fun `percent encoding is decoded`() {
        val parsed = OAuthRedirect.parse("$redirect?error=invalid%20request")
        assertEquals("invalid request", parsed?.error)
    }

    @Test
    fun `only the registered redirect is a callback`() {
        assertTrue(OAuthRedirect.isCallback("$redirect?code=a", redirect))
        assertFalse(OAuthRedirect.isCallback("work.chromoly.kakeibo.ai.evil:/oauth2redirect?code=a", redirect))
        assertFalse(OAuthRedirect.isCallback("https://example.com/oauth2redirect?code=a", redirect))
    }

    @Test
    fun `url without a query is not a callback payload`() {
        assertNull(OAuthRedirect.parse(redirect))
    }
}
