package org.evsyukov.brook.data.translation

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class BergamotSegment(val text: String, val html: Boolean)
internal class BergamotInputTooLarge : IOException()

fun interface BergamotEngine {
    suspend fun translate(segments: List<BergamotSegment>): List<String>
    suspend fun prepare(onDownload: suspend (Int) -> Unit) = Unit
}

internal class BergamotWebView(
    context: Context,
    private val model: BergamotModelStore? = null,
    private val language: String = DEFAULT_OFFLINE_LANGUAGE,
) : BergamotEngine {
    private val context = context.applicationContext

    override suspend fun prepare(onDownload: suspend (Int) -> Unit) {
        model?.prepare(onDownload)
    }

    override suspend fun translate(segments: List<BergamotSegment>): List<String> {
        if (segments.isEmpty()) return emptyList()
        if (segments.sumOf { it.text.length.toLong() } > MAX_INPUT_CHARS) {
            throw BergamotInputTooLarge()
        }
        return withContext(Dispatchers.Main.immediate) {
            withTimeout(TRANSLATION_TIMEOUT_MS) {
                suspendCancellableCoroutine { continuation ->
                    val session = TranslationSession(context, model, language, segments, continuation)
                    continuation.invokeOnCancellation { session.cancel() }
                    session.start()
                }
            }
        }
    }

    private class TranslationSession(
        context: Context,
        private val model: BergamotModelStore?,
        private val language: String,
        private val segments: List<BergamotSegment>,
        private val continuation: CancellableContinuation<List<String>>,
    ) {
        private val assets = context.assets
        private val mainHandler = Handler(Looper.getMainLooper())
        private val webView = WebView(context)
        private var started = false
        private var finished = false
        private var destroyed = false

        init {
            webView.settings.apply {
                javaScriptEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            }
            webView.addJavascriptInterface(Bridge(), BRIDGE_NAME)
            webView.webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse =
                    serve(request.url)

                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                    !isLocalOrigin(request.url)

                @Suppress("DEPRECATION")
                override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean =
                    !isLocalOrigin(Uri.parse(url))

                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    finish(exception = IOException("Bergamot WebView renderer stopped"))
                    return true
                }
            }
        }

        fun start() {
            webView.loadUrl("$ORIGIN/index.html")
        }

        fun cancel() {
            mainHandler.post { destroy() }
        }

        private fun onReady() = mainHandler.post {
            if (finished || started) return@post
            started = true
            val payload = JSONArray().apply {
                segments.forEach { segment ->
                    put(JSONObject().put("text", segment.text).put("html", segment.html))
                }
            }
            webView.evaluateJavascript("window.Brook.translate($payload, ${JSONObject.quote(language)})", null)
        }

        private fun onResult(json: String) = mainHandler.post {
            if (finished) return@post
            try {
                if (json.length > MAX_RESULT_JSON_CHARS) throw IOException("Bergamot response is too large")
                val result = JSONObject(json)
                if (result.has("error")) {
                    finish(exception = IOException(result.optString("error").ifBlank { "Bergamot translation failed" }))
                    return@post
                }
                val translated = result.getJSONArray("segments")
                if (translated.length() != segments.size) throw IOException("Bergamot returned an unexpected segment count")
                var outputChars = 0L
                val output = List(translated.length()) { index ->
                    val text = translated.get(index) as? String
                        ?: throw IOException("Bergamot returned a non-text segment")
                    outputChars += text.length
                    if (outputChars > MAX_OUTPUT_CHARS) throw IOException("Bergamot output is too large")
                    text
                }
                finish(output)
            } catch (exception: IOException) {
                finish(exception = exception)
            } catch (exception: Exception) {
                finish(exception = IOException("Invalid Bergamot response", exception))
            }
        }

        private fun onError(message: String) = mainHandler.post {
            if (!finished) finish(exception = IOException(message.ifBlank { "Bergamot translation failed" }))
        }

        private fun finish(result: List<String>? = null, exception: Exception? = null) {
            if (finished) return
            finished = true
            destroy()
            if (!continuation.isActive) return
            if (exception != null) continuation.resumeWithException(exception)
            else continuation.resume(result ?: emptyList())
        }

        private fun destroy() {
            if (destroyed) return
            destroyed = true
            if (!finished) finished = true
            webView.stopLoading()
            webView.removeJavascriptInterface(BRIDGE_NAME)
            webView.webViewClient = WebViewClient()
            webView.destroy()
        }

        private inner class Bridge {
            @JavascriptInterface fun ready() {
                if (!finished) onReady()
            }

            @JavascriptInterface fun result(json: String) {
                if (!finished) onResult(json)
            }

            @JavascriptInterface fun error(message: String) {
                if (!finished) onError(message)
            }
        }

        private fun serve(uri: Uri): WebResourceResponse {
            if (!isLocalOrigin(uri)) return blocked(403, "Forbidden")
            val path = uri.path ?: return blocked(403, "Forbidden")
            if (!path.startsWith('/') || path.length < 2 || path.substring(1).contains('/')) {
                return blocked(403, "Forbidden")
            }
            val name = path.substring(1)
            val mime = MIME_TYPES[name] ?: if (model?.contains(name) == true) {
                "application/octet-stream"
            } else return blocked(403, "Forbidden")
            return try {
                WebResourceResponse(mime, if (mime in TEXT_MIME_TYPES) "utf-8" else null,
                    model?.open(name) ?: assets.open("bergamot/$name"))
            } catch (exception: Exception) {
                Log.w(TAG, "Bergamot asset unavailable: $name", exception)
                blocked(404, "Not Found")
            }
        }

        private fun blocked(code: Int, reason: String) = WebResourceResponse(
            "text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)),
        ).apply { setStatusCodeAndReasonPhrase(code, reason) }
    }

    companion object {
        private const val TAG = "BergamotWebView"
        private const val BRIDGE_NAME = "BergamotBridge"
        private const val ORIGIN = "https://bergamot.brook.invalid"
        private const val TRANSLATION_TIMEOUT_MS = 180_000L
        private const val MAX_INPUT_CHARS = 100_000L
        private const val MAX_OUTPUT_CHARS = 600_000L
        private const val MAX_RESULT_JSON_CHARS = 700_000
        private val MIME_TYPES = mapOf(
            "index.html" to "text/html",
            "client.js" to "text/javascript",
            "worker.js" to "text/javascript",
            "bergamot-translator.js" to "text/javascript",
            "firefox-bergamot-utils.js" to "text/javascript",
            "bergamot-translator.wasm" to "application/wasm",
        )
        private val TEXT_MIME_TYPES = setOf("text/html", "text/javascript", "application/json")

        private fun isLocalOrigin(uri: Uri): Boolean =
            uri.scheme == "https" && uri.host == "bergamot.brook.invalid" &&
                (uri.port == -1 || uri.port == 443)
    }
}
