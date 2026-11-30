package org.evsyukov.brook.ui.reader

import android.os.SystemClock
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.json.JSONArray
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class ReaderMarginsDeviceTest {
    @Test
    fun fullTextUsesTheSameColumnAsTheFeedExcerpt() {
        val colors = ReaderColors("#FFFFFF", "#111111", "#555555", "#0055AA", "#EEEEEE")
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            lateinit var view: WebView
            scenario.onActivity { activity ->
                view = WebView(activity)
                // JavaScript is enabled only to measure the rendered document in this test.
                view.settings.javaScriptEnabled = true
                activity.setContentView(view)
            }
            try {
                fun edges(text: String, body: String): List<Double> {
                    val html = readerHtml("Article", null, "", "", "", body, emptyList(), colors)
                    scenario.onActivity { view.loadDataWithBaseURL("https://example.org/", html, "text/html", "UTF-8", null) }
                    val result = LinkedBlockingQueue<String>()
                    val deadline = SystemClock.elapsedRealtime() + 10_000
                    while (SystemClock.elapsedRealtime() < deadline) {
                        scenario.onActivity {
                            view.evaluateJavascript(
                                """
                                (() => {
                                    const paragraph = document.querySelector('article p');
                                    if (paragraph?.textContent !== '$text' || !paragraph.offsetWidth) return null;
                                    const {left, right} = paragraph.getBoundingClientRect();
                                    return [left, right];
                                })()
                                """.trimIndent(),
                            ) { if (it != "null") result.offer(it) }
                        }
                        result.poll(100, TimeUnit.MILLISECONDS)?.let {
                            val rect = JSONArray(it)
                            return listOf(rect.getDouble(0), rect.getDouble(1))
                        }
                    }
                    error("WebView did not lay out $text")
                }

                val excerpt = edges("Excerpt", "<p>Excerpt</p>")
                val full = edges("Full text", """<div id="readability-page-1" class="page"><p>Full text</p></div>""")
                assertThat(full).isEqualTo(excerpt)
            } finally {
                scenario.onActivity {
                    (view.parent as? android.view.ViewGroup)?.removeView(view)
                    view.destroy()
                }
            }
        }
    }
}
