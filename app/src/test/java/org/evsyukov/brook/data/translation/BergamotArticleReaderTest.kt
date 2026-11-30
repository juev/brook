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
    fun rejectsIncompleteOrChangedResults() = runBlocking<Unit> {
        val linked = entry.copy(content = """<p><a href="https://example.org/help">Help us find a quiet place to read this book.</a></p>""")
        for (result in listOf(emptyList(), listOf("Пример", """<a href="https://example.org/other">Помощь</a>"""))) {
            val read = BergamotArticleReader { BergamotEngine { result } }
            assertThat(runCatching { read.translate(linked, false) }.exceptionOrNull()).isInstanceOf(IOException::class.java)
        }
    }
}