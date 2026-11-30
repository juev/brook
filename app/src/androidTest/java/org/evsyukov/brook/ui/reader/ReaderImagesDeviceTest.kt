package org.evsyukov.brook.ui.reader

import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.evsyukov.brook.data.images.ImageCache
import org.json.JSONArray
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.file.Files
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class ReaderImagesDeviceTest {
    @Test
    fun aTransientImageFailureRecoversWithoutReopeningAndABrokenImageLeavesNoGap() {
        val colors = ReaderColors("#FFFFFF", "#111111", "#555555", "#0055AA", "#EEEEEE")
        val svg = """
            <svg xmlns="http://www.w3.org/2000/svg" width="16" height="12">
                <rect width="16" height="12"/>
            </svg>
        """.trimIndent()
        val imageUrl = "https://images.invalid/picture.svg"
        val body = """
            <p>Before the pictures</p>
            <figure><img src="data:image/png,broken" width="1500" height="1125" alt=""></figure>
            <figure><img src="$imageUrl" width="1500" height="1125" alt=""></figure>
        """.trimIndent()
        val html = readerHtml("Article", null, "", "", "", body, emptyList(), colors)
        val imageRequests = AtomicInteger()
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val code = when {
                request.url.toString() != imageUrl -> 404
                imageRequests.incrementAndGet() == 1 -> 502
                else -> 200
            }
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("Fixture response")
                .header("Content-Type", "image/svg+xml")
                .body((if (code == 200) svg else "").toResponseBody())
                .build()
        }.build()

        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            lateinit var page: ReaderPage
            lateinit var view: EntryWebView
            scenario.onActivity { activity ->
                val dir = Files.createTempDirectory(activity.cacheDir.toPath(), "reader-test").toFile()
                val images = ImageCache(dir, http)
                page = ReaderPage(activity, images, threshold = 8f)
                view = page.attach()
                // Only the test needs JavaScript to read the layout from WebView.
                view.settings.javaScriptEnabled = true
                activity.setContentView(view)
                page.load(html, "https://example.org/article")
            }

            try {
                val sizes = LinkedBlockingQueue<String>()
                val deadline = SystemClock.elapsedRealtime() + 10_000
                var visualSizes: String? = null
                while (visualSizes == null && SystemClock.elapsedRealtime() < deadline) {
                    scenario.onActivity {
                        view.evaluateJavascript(
                            """
                            (() => {
                                const [missing, loaded] = document.querySelectorAll('article img');
                                if (!missing?.complete || !loaded?.complete || !loaded.offsetWidth) return null;
                                return [missing.offsetHeight, loaded.naturalWidth, loaded.offsetWidth, loaded.offsetHeight];
                            })()
                            """.trimIndent(),
                        ) { if (it != "null") sizes.offer(it) }
                    }
                    visualSizes = sizes.poll(100, TimeUnit.MILLISECONDS)
                }
                val pixels = JSONArray(checkNotNull(visualSizes) { "WebView did not lay out the pictures" })
                assertThat(pixels.getInt(0)).isEqualTo(0)
                assertThat(pixels.getInt(1)).isEqualTo(16)
                assertThat(pixels.getInt(3).toDouble()).isWithin(1.0).of(pixels.getInt(2) * 0.75)
                assertThat(imageRequests.get()).isEqualTo(2)
            } finally {
                scenario.onActivity { page.destroy() }
            }
        }
    }
}
