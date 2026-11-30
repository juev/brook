package org.evsyukov.brook.data.translation

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.evsyukov.brook.data.account.TokenCipher
import org.evsyukov.brook.data.db.EntryEntity
import org.evsyukov.brook.data.remote.LibreTranslateApi
import org.evsyukov.brook.data.remote.TranslationReply
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.IOException
import java.security.GeneralSecurityException
import java.util.Locale

class LibreTranslationReader(
    private val api: LibreTranslateApi,
    private val cipher: TokenCipher,
    private val cache: TranslationCache,
) {
    suspend fun translate(entry: EntryEntity, fullText: Boolean, language: String, connection: LibreTranslateConnection): TranslationReply =
        withContext(Dispatchers.IO) {
            val body = if (fullText) entry.fullContent.orEmpty() else entry.content
            val hash = TranslationReader.fingerprint(entry.title, body)
            cache.read(entry.id, fullText, hash, language, connection)?.let { return@withContext it }
            val key = try {
                connection.sealedKey?.let(cipher::decrypt)
            } catch (_: GeneralSecurityException) {
                throw IOException("Cannot open LibreTranslate API key")
            }
            val target = Locale.forLanguageTag(language).language
            val sourceHtml = sanitizeTranslationHtml(body, entry.url)
            val content = if (sourceHtml.isBlank()) "" else {
                val document = Jsoup.parseBodyFragment(sourceHtml)
                document.outputSettings().prettyPrint(false)
                val blocks = codeBlocks(document)
                val originals = blocks.map { it.clone() }
                // LibreTranslate can unescape HTML entities, including literals inside code.
                blocks.forEachIndexed { index, block ->
                    block.empty().attr("translate", "no").text(codeMarker(index))
                }
                val translated = Jsoup.parseBodyFragment(
                    api.translate(connection.server, key, document.body().html(), target, html = true),
                    entry.url,
                )
                translated.outputSettings().prettyPrint(false)
                val returned = codeBlocks(translated)
                if (returned.size != originals.size) throw IOException("LibreTranslate changed code markers")
                returned.forEachIndexed { index, block ->
                    if (block.tagName() != originals[index].tagName() || block.childrenSize() != 0 ||
                        block.wholeText().trim() != codeMarker(index)
                    ) throw IOException("LibreTranslate changed code markers")
                    block.replaceWith(originals[index])
                }
                sanitizeTranslationHtml(translated.body().html(), entry.url)
            }
            if ((sourceHtml.isNotBlank() && content.isBlank()) || articleMarkupIdentity(sourceHtml) != articleMarkupIdentity(content)) {
                throw IOException("LibreTranslate changed protected article content")
            }
            val title = if (entry.title.isBlank()) entry.title else api.translate(
                connection.server, key, entry.title, target, html = false,
            )
            if (entry.title.isNotBlank() && title.isBlank()) throw IOException("LibreTranslate returned an empty title")
            val reply = TranslationReply(
                id = entry.id.toString(), language = language, sourceHash = hash,
                exists = true, complete = true, title = title, content = content,
            )
            currentCoroutineContext().ensureActive()
            cache.save(entry.id, fullText, reply, connection)
            reply
        }

    private fun codeBlocks(document: Document) = document.select("pre, code").filter { block ->
        block.parents().none { it.tagName() == "pre" || it.tagName() == "code" }
    }

    private fun codeMarker(index: Int) = "brook-protected-code-$index"
}
