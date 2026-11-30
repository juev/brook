package org.evsyukov.brook.data.translation

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.evsyukov.brook.data.db.EntryEntity
import org.jsoup.Jsoup
import org.junit.Test
import java.io.IOException

class BergamotArticleReaderTest {
    private val entry = EntryEntity(
        1, "feed/1", "Fixture", "", "https://example.org/article", 1,
        "<p>RSS text</p>", "", false, false, null,
    )

    @Test
    fun translatesTheSelectedSourceInBlocksAndRestoresSpacingAroundCode() = runBlocking<Unit> {
        val source = """<div>Opening <em>context</em>.<p>Run <a href="https://example.org/help">the examples</a> and <code>printf "&lt;svg&gt;"</code> once.</p>Closing context.</div><pre><code>println("&lt;svg&gt;")</code></pre>"""
        val reader = BergamotArticleReader { pair ->
            assertThat(pair).isEqualTo("enru")
            BergamotEngine { segments ->
                assertThat(segments.map { it.html }).containsExactly(false, true, true, false).inOrder()
                assertThat(segments[0].text).isEqualTo("Fixture")
                assertThat(segments[1].text).contains("Opening <em>context</em>")
                assertThat(segments[2].text).contains("translate=\"no\"")
                assertThat(segments[2].text).contains("the examples")
                assertThat(segments[3].text).isEqualTo("Closing context.")
                listOf(
                    "Пример", "Начало <em>контекста</em>.",
                    """Запустите <a href="https://example.org/help">примеры</a> и <code>printf "&lt;svg&gt;"</code>Один раз.""",
                    "Конец контекста.",
                )
            }
        }

        val reply = reader.translate(entry.copy(fullContent = source), fullText = true)

        assertThat(reply.title).isEqualTo("Пример")
        assertThat(reply.sourceHash).isEqualTo(TranslationReader.fingerprint(entry.title, source))
        assertThat(Jsoup.parseBodyFragment(reply.content).selectFirst("p")!!.wholeText()).contains("printf \"<svg>\" Один раз")
        assertThat(reply.content).contains("""<pre><code>println("&lt;svg&gt;")</code></pre>""")
        assertThat(articleMarkupIdentity(reply.content)).isEqualTo(articleMarkupIdentity(source))
    }

    @Test
    fun acceptsLinkFragmentsFromTheTailscaleChangelogTranslation() = runBlocking<Unit> {
        val url = "https://tailscale.com/docs/reference/derp-servers"
        val original = entry.copy(
            title = "DERP server decommission for Honolulu",
            content = """<ul><li>Changed: The Honolulu <a href="$url">DERP servers</a> have been decommissioned. DERP region 24 is no longer in service.</li></ul>""",
        )
        // Captured from the bundled worker and the pinned English→Russian model.
        val translatedTitle = "Вывод сервера DERP для Гонолулу"
        val translatedBody = """Изменено: <a href="$url">Серверы</a> Honolulu <a href="$url">DERP</a> были выведены из эксплуатации. DERP Region 24 больше не работает."""
        val reader = BergamotArticleReader { pair ->
            assertThat(pair).isEqualTo("enru")
            BergamotEngine { segments ->
                assertThat(segments).containsExactly(
                    BergamotSegment(original.title, false),
                    BergamotSegment(Jsoup.parseBodyFragment(original.content).selectFirst("li")!!.html(), true),
                ).inOrder()
                listOf(translatedTitle, translatedBody)
            }
        }

        val reply = reader.translate(original, fullText = false, language = "ru")
        assertThat(reply.title).isEqualTo(translatedTitle)
        val paragraph = Jsoup.parseBodyFragment(reply.content).selectFirst("li")!!
        assertThat(paragraph.text()).contains("больше не работает")
        assertThat(paragraph.select("a").map { it.attr("href") }).containsExactly(url, url).inOrder()
    }

    @Test
    fun rejectsIncompleteOrChangedResults() = runBlocking<Unit> {
        val linked = entry.copy(content = """<p><a href="https://example.org/help">Help us find a quiet place to read this book.</a></p>""")
        for (result in listOf(emptyList(), listOf("Пример", """<a href="https://example.org/other">Помощь</a>"""))) {
            val read = BergamotArticleReader { BergamotEngine { result } }
            assertThat(runCatching { read.translate(linked, false) }.exceptionOrNull()).isInstanceOf(IOException::class.java)
        }
    }

    @Test
    fun linkFragmentsDoNotAllowOtherProtectedMarkupChanges() = runBlocking<Unit> {
        val first = """<a href="https://example.org/first">first link</a>"""
        val second = """<a href="https://example.org/second">second link</a>"""
        val image = """<img src="https://example.org/image.png">"""
        val code = "<code>original()</code>"
        val body = "Please read the $first and the $second, then run $code to see the illustration. $image"
        val source = entry.copy(content = "<p>$body</p>")
        val changes = mapOf(
            "changed target" to body.replace("example.org/first", "example.org/new"),
            "added target" to "$body <a href=\"https://example.org/new\">extra link</a>",
            "missing target" to body.replace(second, "second link"),
            "reordered targets" to body.replace(first, "LINK").replace(second, first).replace("LINK", second),
            "duplicated image" to body.replace(image, "$image$image"),
            "changed code" to body.replace("original()", "changed()"),
        )
        for ((change, result) in changes) {
            val reader = BergamotArticleReader { BergamotEngine { listOf("Пример", result) } }
            val failure = runCatching { reader.translate(source, fullText = false) }.exceptionOrNull()
            assertThat("$change: ${failure?.message}").isEqualTo("$change: Offline translation changed protected article content")
        }
    }
}