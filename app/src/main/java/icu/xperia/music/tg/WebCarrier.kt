package icu.xperia.music.tg

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.net.http.SslError
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.drinkless.tdlib.TdApi

/**
 * Веб-прокси: со стороны это обычный сайт. Его страницу открывает невидимый браузер, а TDLib передаёт через неё уже
 * зашифрованные данные. Сам обмен ведёт TDLib, здесь только браузер и передача данных в обе стороны.
 */
internal class WebCarriers(private val context: Context, private val send: (TdApi.Function<*>) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val pages = HashMap<Int, Page>() // только с главного потока

    /** Порядок обновлений важен, поэтому все идут через одну очередь. */
    fun onUpdate(update: TdApi.Update) {
        main.post {
            when (update) {
                is TdApi.UpdateWebProxyCarrierOpened -> open(update.carrier)
                is TdApi.UpdateWebProxyCarrierData -> pages[update.carrierId]?.deliver(update.data)
                is TdApi.UpdateWebProxyCarrierClosed -> pages.remove(update.carrierId)?.close()
            }
        }
    }

    /** Соединение закрыто целиком: страницы больше не нужны. */
    fun closeAll() { main.post { pages.values.forEach { it.close() }; pages.clear() } }

    private fun open(carrier: TdApi.WebProxyCarrier) {
        pages.remove(carrier.id)?.close()
        try {
            if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return report(carrier.id, TdApi.WebProxyCarrierErrorUnsupported())
            val page = Page(carrier)
            pages[carrier.id] = page
            page.load()
        } catch (_: Throwable) { // на телефоне нет браузера или он как раз обновляется
            pages.remove(carrier.id)?.close()
            report(carrier.id, TdApi.WebProxyCarrierErrorUnsupported())
        }
    }

    private fun report(id: Int, error: TdApi.WebProxyCarrierError) = send(TdApi.ReportWebProxyCarrierError(id, error))

    private inner class Page(private val carrier: TdApi.WebProxyCarrier) {
        private val origin = Uri.parse(carrier.origin)
        private val web = WebView(context)
        private var reply: JavaScriptReplyProxy? = null
        private var dead = false

        /** Старые версии браузера передают странице только строки, тогда данные идут в base64. */
        private val raw = WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_ARRAY_BUFFER)

        @SuppressLint("SetJavaScriptEnabled")
        fun load() {
            web.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = false
                allowFileAccess = false
                allowContentAccess = false
                cacheMode = WebSettings.LOAD_NO_CACHE
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                setSupportMultipleWindows(false)
                setGeolocationEnabled(false)
            }
            web.webViewClient = Guard()
            val only = setOf(carrier.origin)
            if (raw) WebViewCompat.addWebMessageListener(web, carrier.bridgeObjectName, only, ::onMessage)
            else {
                if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) throw UnsupportedOperationException()
                WebViewCompat.addWebMessageListener(web, INNER, only, ::onMessage)
                WebViewCompat.addDocumentStartJavaScript(web, wrapper(carrier.bridgeObjectName), only)
            }
            web.loadUrl(carrier.url)
        }

        private fun onMessage(view: WebView, message: WebMessageCompat, from: Uri, mainFrame: Boolean, replyTo: JavaScriptReplyProxy) {
            if (dead || !mainFrame || from.scheme != origin.scheme || from.host != origin.host) return
            reply = replyTo
            val text = if (message.type == WebMessageCompat.TYPE_STRING) message.data.orEmpty() else null
            val content = when {
                text == null -> TdApi.WebProxyCarrierMessageBinary(message.arrayBuffer)
                !raw && text.startsWith("b") -> TdApi.WebProxyCarrierMessageBinary(runCatching { Base64.decode(text.substring(1), Base64.NO_WRAP) }.getOrElse { return fail(TdApi.WebProxyCarrierErrorTerminated()) })
                !raw -> TdApi.WebProxyCarrierMessageText(text.drop(1))
                else -> TdApi.WebProxyCarrierMessageText(text)
            }
            send(TdApi.ProcessWebProxyCarrierMessage(carrier.id, content))
        }

        fun deliver(data: ByteArray) {
            if (dead) return
            try {
                val to = reply ?: return
                if (raw) to.postMessage(data) else to.postMessage("b" + Base64.encodeToString(data, Base64.NO_WRAP))
            } catch (_: Exception) { fail(TdApi.WebProxyCarrierErrorTerminated()) }
        }

        fun close() {
            if (dead) return
            dead = true
            val to = reply
            if (to == null) web.destroy()
            else {
                val bye = "{\"t\":\"close\"}"
                runCatching { to.postMessage(if (raw) bye else "s$bye") }
                main.postDelayed({ web.destroy() }, 200) // страница успевает попрощаться с сервером
            }
        }

        private fun fail(error: TdApi.WebProxyCarrierError) {
            if (dead) return
            dead = true
            pages.remove(carrier.id, this)
            report(carrier.id, error)
            main.post { web.destroy() }
        }

        /** Пускает страницу только на её собственный сервер. */
        private inner class Guard : WebViewClient() {
            private fun ours(url: Uri) = url.scheme == "https" && url.host.equals(origin.host, true) && (url.port == -1 || url.port == 443) &&
                url.userInfo == null && url.path.orEmpty().startsWith(carrier.pathPrefix)

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (request.isForMainFrame && ours(request.url)) return false
                if (request.isForMainFrame) fail(TdApi.WebProxyCarrierErrorLoadFailed("forbidden navigation"))
                return true
            }

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                if (request.url.scheme?.startsWith("http") != true || ours(request.url)) null else WebResourceResponse("text/plain", "utf-8", ByteArray(0).inputStream())

            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                handler.cancel()
                fail(TdApi.WebProxyCarrierErrorLoadFailed("TLS error ${error.primaryError}"))
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) fail(TdApi.WebProxyCarrierErrorLoadFailed("network error ${error.errorCode}"))
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                if (request.isForMainFrame) fail(TdApi.WebProxyCarrierErrorLoadFailed("HTTP ${response.statusCode}"))
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                fail(TdApi.WebProxyCarrierErrorTerminated())
                return true
            }
        }
    }

    private companion object {
        const val INNER = "XperiaCarrier"

        /** Даёт странице обычный мост, а сам переводит двоичные данные в строки «b…» и текст в «s…». */
        fun wrapper(name: String) = """
            (function () {
              if (window.top !== window || !window.$INNER) return;
              var inner = window.$INNER, handler = null;
              var bridge = Object.seal({
                postMessage: function (value) {
                  if (typeof value === 'string') return inner.postMessage('s' + value);
                  var bytes = value instanceof ArrayBuffer ? new Uint8Array(value)
                    : ArrayBuffer.isView(value) ? new Uint8Array(value.buffer, value.byteOffset, value.byteLength) : null;
                  if (!bytes) throw new TypeError('string or ArrayBuffer expected');
                  var text = '';
                  for (var i = 0; i < bytes.length; i += 8192) text += String.fromCharCode.apply(null, bytes.subarray(i, i + 8192));
                  inner.postMessage('b' + btoa(text));
                },
                get onmessage() { return handler; },
                set onmessage(value) { handler = value; }
              });
              inner.onmessage = function (event) {
                if (!handler) return;
                var body = event.data.substring(1);
                if (event.data[0] === 's') return handler({ data: body });
                var text = atob(body), bytes = new Uint8Array(text.length);
                for (var i = 0; i < text.length; i++) bytes[i] = text.charCodeAt(i);
                handler({ data: bytes.buffer });
              };
              Object.defineProperty(window, '$name', { value: bridge });
            })();
        """.trimIndent()
    }
}
