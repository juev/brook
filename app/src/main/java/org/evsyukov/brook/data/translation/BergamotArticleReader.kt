package org.evsyukov.brook.data.translation

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.evsyukov.brook.data.db.EntryEntity
import org.evsyukov.brook.data.remote.TranslationReply
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import java.io.IOException

internal class BergamotLanguageUnknown : IOException()
internal class BergamotPairUnavailable : IOException()

internal class BergamotArticleReader(private val engine: (String) -> BergamotEngine?) {
    suspend fun translate(
        entry: EntryEntity,
        fullText: Boolean,
        language: String = DEFAULT_OFFLINE_LANGUAGE,
        onDownload: suspend (Int?) -> Unit = {},
    ): TranslationReply = withContext(Dispatchers.Default) {
        val html = if (fullText) entry.fullContent.orEmpty() else entry.content
        val original = sanitizeTranslationHtml(html, entry.url)
        val document = Jsoup.parseBodyFragment(original)
        val source = articleLanguage(document.body(), entry.title) ?: throw BergamotLanguageUnknown()
        val hash = TranslationReader.fingerprint(entry.title, html)
        if (source == language) return@withContext TranslationReply(
            id = entry.id.toString(), language = language, sourceHash = hash,
            sameLanguage = true, title = entry.title, content = original,
        )
        val engines = offlineRoute(source, language)?.map { engine(it) ?: throw BergamotPairUnavailable() }
            ?: throw BergamotPairUnavailable()
        document.outputSettings().prettyPrint(false)
        val codeSpacing = document.select("code").map { code ->
            val before = (code.previousSibling() as? TextNode)?.getWholeText()?.lastOrNull()?.isWhitespace() == true
            val after = (code.nextSibling() as? TextNode)?.getWholeText()?.firstOrNull()?.isWhitespace() == true
            before to after
        }
        val chunks = mutableListOf<Chunk>()
        collect(document.body(), chunks)
        val title = entry.title.takeUnless(String::isBlank)?.let { BergamotSegment(it, false) }
        val segments = listOfNotNull(title) + chunks.map { it.segment() }
        var translations = segments.map { it.text }
        if (segments.isNotEmpty()) {
            if (segments.sumOf { it.text.length.toLong() } > BERGAMOT_MAX_INPUT_CHARS) throw BergamotInputTooLarge()
            engines.forEach { stage -> stage.prepare { onDownload(it) } }
            onDownload(null)
            for (stage in engines) {
                translations = stage.translate(segments.zip(translations) { segment, text -> segment.copy(text = text) })
                if (translations.size != segments.size || translations.any(String::isBlank)) {
                    throw IOException("Incomplete offline translation")
                }
            }
        }
        val offset = if (title == null) 0 else 1
        for ((index, chunk) in chunks.withIndex()) {
            val target = translations[index + offset]
            if (segments[index + offset].html) chunk.element.html(target) else chunk.element.text(target)
            if (chunk.temporary) chunk.element.unwrap()
        }

        val renderedCode = document.select("code")
        if (codeSpacing.size == renderedCode.size) {
            for ((index, target) in renderedCode.withIndex()) {
                if (target.closest("pre") != null) continue
                val (before, after) = codeSpacing[index]
                if (before) restoreSpace(target.previousSibling(), left = true)
                if (after) restoreSpace(target.nextSibling(), left = false)
            }
        }
        val content = sanitizeTranslationHtml(document.body().html(), entry.url)
        if (!preservesBergamotMarkup(original, content) ||
            (original.isNotBlank() && content.isBlank())
        ) throw IOException("Offline translation changed protected article content")

        TranslationReply(
            id = entry.id.toString(),
            language = language,
            sourceHash = hash,
            exists = true,
            complete = true,
            title = if (title == null) entry.title else translations.first(),
            content = content,
        )
    }

    private data class Chunk(val element: Element, val temporary: Boolean = false) {
        fun segment(): BergamotSegment {
            val copy = element.clone()
            copy.ownerDocument()?.outputSettings()?.prettyPrint(false)
            copy.select("code").attr("translate", "no")
            val html = copy.childrenSize() > 0 || copy.html() != copy.wholeText()
            return BergamotSegment(if (html) copy.html() else copy.wholeText(), html)
        }
    }

    private fun collect(element: Element, chunks: MutableList<Chunk>) {
        if (element.tagName() in PROTECTED) return
        val children = element.childNodes().toList()
        if (children.none(::containsBlock)) {
            if (hasProse(element)) chunks += Chunk(element)
            return
        }

        val inline = mutableListOf<Node>()
        fun addInline() {
            if (inline.isEmpty()) return
            val run = Element("span")
            inline.first().before(run)
            inline.forEach { run.appendChild(it) }
            if (hasProse(run)) chunks += Chunk(run, temporary = true) else run.unwrap()
            inline.clear()
        }

        for (child in children) {
            if (child is Element && containsBlock(child)) {
                addInline()
                collect(child, chunks)
            } else inline += child
        }
        addInline()
    }

    private fun containsBlock(node: Node): Boolean =
        node is Element && node.getAllElements().any { it.tag().isBlock }

    private fun hasProse(element: Element): Boolean {
        val copy = element.clone()
        copy.select("pre, code").remove()
        // Bergamot returns no text for a block that contains only whitespace and format marks.
        return copy.text().any { !it.isWhitespace() && it.category != CharCategory.FORMAT }
    }

    private fun restoreSpace(target: Node?, left: Boolean) {
        if (target !is TextNode) return
        val text = target.getWholeText()
        val boundary = if (left) text.lastOrNull() else text.firstOrNull()
        if (boundary?.isLetterOrDigit() == true) target.text(if (left) "$text " else " $text")
    }

    private companion object {
        val PROTECTED = setOf("pre", "code")
    }
}

private fun preservesBergamotMarkup(original: String, translated: String): Boolean {
    val expected = articleMarkupIdentity(original)
    var matched = 0
    // Bergamot can split one anchor into multiple fragments with the same destination.
    for (marker in articleMarkupIdentity(translated)) {
        if (marker == expected.getOrNull(matched)) {
            matched++
        } else if (marker.first() != "a" || marker != expected.getOrNull(matched - 1)) {
            return false
        }
    }
    return matched == expected.size
}
