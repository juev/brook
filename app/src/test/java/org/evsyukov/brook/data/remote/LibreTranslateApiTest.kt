package org.evsyukov.brook.data.remote

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Test
import java.util.concurrent.TimeUnit

class LibreTranslateApiTest {
    @Test
    fun postsHtmlTranslationToConfiguredPathWithoutForwardingAccountCredentials() = runTest {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse.Builder().body("""{"translatedText":"<p>Привет</p>"}""").build())
            val api = LibreTranslateApi(OkHttpClient())

            val translated = api.translate(server.url("/translate/v1/"), "server-key", "<p>Hello</p>", "ru", html = true)

            assertThat(translated).isEqualTo("<p>Привет</p>")
            val request = requireNotNull(server.takeRequest(5, TimeUnit.SECONDS))
            assertThat(request.url.encodedPath).isEqualTo("/translate/v1/translate")
            assertThat(request.method).isEqualTo("POST")
            assertThat(request.headers["Authorization"]).isNull()
            assertThat(request.headers["Cookie"]).isNull()
            assertThat(request.body!!.utf8()).isEqualTo(
                "q=%3Cp%3EHello%3C%2Fp%3E&source=auto&target=ru&format=html&api_key=server-key",
            )
            assertThat(server.requestCount).isEqualTo(1)
        }
    }

    @Test
    fun postsPlainTextWithoutAnOptionalKey() = runTest {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse.Builder().body("""{"translatedText":"Привет & пока"}""").build())
            val api = LibreTranslateApi(OkHttpClient())

            val translated = api.translate(server.url("/"), null, "Hello & bye", "ru", html = false)

            assertThat(translated).isEqualTo("Привет & пока")
            val request = requireNotNull(server.takeRequest(5, TimeUnit.SECONDS))
            assertThat(request.body!!.utf8()).isEqualTo("q=Hello+%26+bye&source=auto&target=ru&format=text")
        }
    }

    @Test
    fun rejectsUnsuccessfulAndMalformedResponsesWithoutLeakingTheirContents() = runTest {
        MockWebServer().use { server ->
            server.start()
            val secret = "do-not-echo-this-key-or-body"
            val api = LibreTranslateApi(OkHttpClient())
            server.enqueue(MockResponse.Builder().code(429).body(secret).build())

            val httpError = runCatching { api.translate(server.url("/"), secret, "Hello", "ru", false) }.exceptionOrNull()

            assertThat(httpError).isInstanceOf(java.io.IOException::class.java)
            assertThat(httpError!!.message).doesNotContain(secret)
            server.enqueue(MockResponse.Builder().body("""{"error":"$secret"}""").build())

            val malformed = runCatching { api.translate(server.url("/"), secret, "Hello", "ru", false) }.exceptionOrNull()

            assertThat(malformed).isInstanceOf(java.io.IOException::class.java)
            assertThat(malformed!!.message).doesNotContain(secret)
        }
    }

    @Test
    fun doesNotReplayTranslationWhenServerRequestsAnImmediateRetry() = runTest {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse.Builder().code(503).addHeader("Retry-After", "0").build())
            server.enqueue(MockResponse.Builder().body("""{"translatedText":"Unexpected replay"}""").build())
            val api = LibreTranslateApi(OkHttpClient())

            val error = runCatching { api.translate(server.url("/"), "key", "Hello", "ru", false) }.exceptionOrNull()

            assertThat(error).isInstanceOf(java.io.IOException::class.java)
            assertThat(server.requestCount).isEqualTo(1)
        }
    }

    @Test
    fun doesNotFollowRedirectsToAnotherService() = runTest {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse.Builder().code(302).addHeader("Location", "/other").build())
            val api = LibreTranslateApi(OkHttpClient())

            val error = runCatching { api.translate(server.url("/"), "key", "Hello", "ru", false) }.exceptionOrNull()

            assertThat(error).isInstanceOf(java.io.IOException::class.java)
            assertThat(server.requestCount).isEqualTo(1)
        }
    }
}
