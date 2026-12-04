package work.chromoly.kakeibo.ai.core

import java.io.IOException

/** サーバーが返したエラー。`transient` が true なら再試行に意味がある。 */
class ApiException(
    message: String,
    val status: Int = 0,
    val transient: Boolean = false,
) : Exception(message)

/** トークンが無い / リフレッシュも失敗した。 */
class NotLoggedInException(message: String = "ログインが必要です。") : Exception(message)

fun isTransient(status: Int): Boolean = status == 0 || status == 408 || status == 429 || status >= 500

/** 失敗を「待てば直る」か「利用者の操作が要る」かに振り分ける。 */
fun isTransientFailure(t: Throwable): Boolean = when (t) {
    is ApiException -> t.transient
    is IOException -> true
    else -> false
}

fun failureMessage(t: Throwable): String = when (t) {
    is NotLoggedInException -> "ログインが必要です。設定からログインしてください。"
    else -> t.message?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
}
