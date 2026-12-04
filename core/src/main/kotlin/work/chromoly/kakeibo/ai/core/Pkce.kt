package work.chromoly.kakeibo.ai.core

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * PKCE (RFC 7636) の verifier / S256 challenge。
 *
 * Android の [android.util.Base64] ではなく java.util.Base64 を使う
 * (API 26+ / JVM テストの両方で同じ実装になる)。
 */
object Pkce {
    private const val CHARSET =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"

    fun verifier(random: SecureRandom = SecureRandom(), length: Int = 64): String {
        require(length in 43..128) { "PKCE verifier は 43〜128 文字" }
        val sb = StringBuilder(length)
        repeat(length) {
            sb.append(CHARSET[random.nextInt(CHARSET.length)])
        }
        return sb.toString()
    }

    fun challenge(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(verifier.toByteArray(Charsets.US_ASCII))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }

    fun newState(random: SecureRandom = SecureRandom()): String {
        val bytes = ByteArray(24)
        random.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }
}
