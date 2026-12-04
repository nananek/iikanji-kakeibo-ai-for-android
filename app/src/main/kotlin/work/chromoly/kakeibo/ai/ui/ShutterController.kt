package work.chromoly.kakeibo.ai.ui

/**
 * 撮影画面が開いている間だけ、音量ボタンをシャッターに使うための橋渡し。
 * Activity の onKeyDown から呼び、画面を離れたら null に戻す。
 */
object ShutterController {
    var handler: (() -> Boolean)? = null
}
