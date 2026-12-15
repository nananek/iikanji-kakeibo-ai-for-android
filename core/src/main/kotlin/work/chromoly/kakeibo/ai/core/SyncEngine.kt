package work.chromoly.kakeibo.ai.core

import kotlinx.coroutines.CancellationException
import java.time.Instant
import java.util.UUID

/**
 * 未送信キューをサーバーへ流す。UI にも WorkManager にも依存しないので、
 * JVM テストで「Wi-Fi 待ちの撮りため → 一括送信」の遷移をそのまま検証できる。
 */
class SyncEngine(
    private val outbox: OutboxStore,
    private val drafts: DraftCache,
    private val api: KakeiboApi,
    private val nowIso: () -> String = { Instant.now().toString() },
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {

    suspend fun run(): SyncReport {
        val report = SyncReport()
        // 処理中に増えた分は次の run に回す (スナップショットを取る)。
        for (item in outbox.items.value) {
            when (item.state) {
                OutboxState.CAPTURED -> analyze(item, report)
                OutboxState.NEEDS_SEND -> submit(item, report)
                OutboxState.ERROR -> Unit
            }
            if (report.permissionErrors > 0) break
        }
        return report
    }

    private suspend fun analyze(item: OutboxItem, report: SyncReport) {
        val bytes = outbox.image(item.imageFile)
        if (bytes == null) {
            markPermanent(item, ErrorKind.ANALYZE, "画像ファイルが見つかりません。", null, report)
            return
        }
        try {
            // 同じ撮影を再送してもサーバー側で同じ下書きに畳まれるよう、
            // 未送信アイテムの id をそのまま Idempotency-Key にする。
            val result = api.analyze(bytes, item.mime, item.comment, item.id)
            val draft = Draft(
                id = result.draftId,
                status = "analyzed",
                comment = item.comment,
                createdAt = nowIso(),
                summary = summarize(result.suggestions),
                suggestions = result.suggestions,
            )
            drafts.put(draft)
            // 先にキューから消す。ここで中断されると同じ画像を解析し直して
            // 下書きが 2 つできるため、サーバーが受け付けた直後に消す。
            outbox.remove(item.id)
            drafts.putImage(draft.id, bytes)
            outbox.resolveErrors(item.id)
            report.analyzed++
        } catch (t: CancellationException) {
            throw t
        } catch (t: Throwable) {
            fail(item, ErrorKind.ANALYZE, t, report)
        }
    }

    private suspend fun submit(item: OutboxItem, report: SyncReport) {
        val payload = item.payload
        if (payload == null) {
            markPermanent(item, ErrorKind.SUBMIT, "送信内容がありません。", null, report)
            return
        }
        try {
            // 下書き ID から決まるキーを使う。応答が失われて再送しても
            // サーバーが既存の仕訳を返す (二重登録しない)。
            val key = payload.draftId?.let { journalIdempotencyKey(it) } ?: item.id
            api.createJournal(payload, key)
            // 登録が通ったら、まずキューから消す。ここで中断されても
            // 同じ仕訳をもう一度送らない (二重登録しない)。
            outbox.remove(item.id)
            payload.draftId?.let { drafts.remove(it) }
            outbox.resolveErrors(item.id)
            report.submitted++
        } catch (t: CancellationException) {
            throw t
        } catch (t: Throwable) {
            fail(item, ErrorKind.SUBMIT, t, report)
        }
    }

    private suspend fun fail(item: OutboxItem, kind: ErrorKind, t: Throwable, report: SyncReport) {
        val message = failureMessage(t)
        if (t is NotLoggedInException) {
            report.permissionErrors++
            outbox.addError(
                ErrorRecord(
                    id = newId(), at = nowIso(), kind = ErrorKind.AUTH, target = item.id,
                    status = 401, message = message, transient = false,
                )
            )
            return
        }
        if (isTransientFailure(t)) {
            // 通信断・5xx: 状態は変えずに次の機会へ。履歴には残す。
            outbox.update(item.copy(attempts = item.attempts + 1, lastError = message))
            outbox.addError(
                ErrorRecord(
                    id = newId(), at = nowIso(), kind = kind, target = item.id,
                    status = (t as? ApiException)?.status,
                    message = message, transient = true,
                )
            )
        } else {
            markPermanent(item, kind, message, (t as? ApiException)?.status, report)
        }
    }

    private suspend fun markPermanent(
        item: OutboxItem,
        kind: ErrorKind,
        message: String,
        status: Int?,
        report: SyncReport,
    ) {
        outbox.update(
            item.copy(
                state = OutboxState.ERROR,
                attempts = item.attempts + 1,
                lastError = message,
            )
        )
        outbox.addError(
            ErrorRecord(
                id = newId(), at = nowIso(), kind = kind, target = item.id,
                status = status, message = message, transient = false,
            )
        )
        report.failed++
        if (report.firstError == null) report.firstError = message
    }
}
