package work.chromoly.kakeibo.ai.core

import kotlinx.coroutines.delay

/**
 * サーバーに届くまで少し粘る。
 *
 * Wi-Fi がつながった直後は VPN (Tailscale) のトンネルがまだ張られていないことがあり、
 * そのまま送ると「通信エラー」だけが履歴に積まれる。ここで [probe] が成功するまで
 * 待ち、駄目なら false を返す。呼び手は何も記録せず、次の機会 (WorkManager の
 * バックオフ) に回す。
 */
suspend fun awaitReachable(
    timeoutMillis: Long,
    intervalMillis: Long,
    nowMillis: () -> Long = { System.currentTimeMillis() },
    probe: suspend () -> Boolean,
): Boolean {
    val deadline = nowMillis() + timeoutMillis
    while (true) {
        if (probe()) return true
        if (nowMillis() >= deadline) return false
        delay(intervalMillis)
    }
}
