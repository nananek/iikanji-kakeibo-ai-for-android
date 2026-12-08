package work.chromoly.kakeibo.ai.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReachabilityTest {

    @Test
    fun `トンネルが後から張られた場合も、届いた時点で true`() = runBlocking {
        var calls = 0
        val ok = awaitReachable(
            timeoutMillis = 10_000,
            intervalMillis = 1,
            probe = { calls += 1; calls >= 3 },
        )
        assertTrue(ok)
        assertEquals(3, calls)
    }

    @Test
    fun `期限まで届かなければ false (例外にはしない)`() = runBlocking {
        var clock = 0L
        var calls = 0
        val ok = awaitReachable(
            timeoutMillis = 100,
            intervalMillis = 1,
            nowMillis = { clock += 10; clock },
            probe = { calls += 1; false },
        )
        assertFalse(ok)
        assertTrue("何度かは試す", calls >= 2)
    }

    @Test
    fun `最初から届いていれば待たない`() = runBlocking {
        var calls = 0
        val ok = awaitReachable(
            timeoutMillis = 10_000,
            intervalMillis = 1_000,
            probe = { calls += 1; true },
        )
        assertTrue(ok)
        assertEquals(1, calls)
    }
}
