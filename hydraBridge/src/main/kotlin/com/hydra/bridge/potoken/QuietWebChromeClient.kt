package com.hydra.bridge.potoken

import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient

/** Copia de BitChord: el WebView de BotGuard no escribe su consola en logcat. */
internal open class QuietWebChromeClient : WebChromeClient() {
    override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean = true
}
