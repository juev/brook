package org.evsyukov.brook.data.remote

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Sends article text only to the explicitly configured LibreTranslate server. */
class LibreTranslateApi(http: OkHttpClient) {
    private val client = http.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .cookieJar(okhttp3.CookieJar.NO_COOKIES)
        .callTimeout(4, TimeUnit.MINUTES)
        .readTimeout(4, TimeUnit.MINUTES)
        .build()
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun translate(server: HttpUrl, apiKey: String?, text: String, target: String, html: Boolean): String {
        if (text.toByteArray(Charsets.UTF_8).size > MAX_REQUEST_BYTES) {
            throw IOException("Translation request is too large")
        }

        val url = server.newBuilder().addPathSegment("translate").build()
        val form = FormBody.Builder()
            .add("q", text)
            .add("source", "auto")
            .add("target", target)
            .add("format", if (html) "html" else "text")
            .apply { apiKey?.takeIf(String::isNotBlank)?.let { add("api_key", it) } }
            .build()
        val body = object : RequestBody() {
            override fun contentType() = form.contentType()
            override fun contentLength() = form.contentLength()
            override fun writeTo(sink: BufferedSink) = form.writeTo(sink)
            override fun isOneShot() = true
        }
        val request = Request.Builder().url(url).post(body).build()

        val response = client.newCall(request).await()
        return response.use {
            if (!response.isSuccessful) throw IOException("LibreTranslate HTTP ${response.code}")
            val source = response.body.source()
            if (source.request(MAX_RESPONSE_BYTES + 1L)) throw IOException("LibreTranslate response is too large")
            val payload = try {
                json.decodeFromString<TranslationResponse>(source.readUtf8())
            } catch (_: IllegalArgumentException) {
                throw IOException("Invalid LibreTranslate response")
            }
            payload.translatedText
        }
    }

    @Serializable
    private data class TranslationResponse(val translatedText: String)

    private companion object {
        const val MAX_REQUEST_BYTES = 1_048_576
        const val MAX_RESPONSE_BYTES = 4_194_304
    }
}
