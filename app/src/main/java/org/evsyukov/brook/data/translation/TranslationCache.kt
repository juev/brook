package org.evsyukov.brook.data.translation

import androidx.room.withTransaction
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.evsyukov.brook.data.db.BrookDatabase
import org.evsyukov.brook.data.db.TranslationEntity
import org.evsyukov.brook.data.db.TranslationPreferencesEntity
import org.evsyukov.brook.data.remote.TranslationReply
import java.util.Locale

data class LibreTranslateConnection(val server: HttpUrl, internal val sealedKey: String?) {
    val hasKey: Boolean get() = sealedKey != null
}

internal fun libreTranslateServer(input: String): HttpUrl? =
    input.trim().trimEnd('/').toHttpUrlOrNull()?.takeIf {
        it.isHttps && it.username.isEmpty() && it.password.isEmpty() && it.query == null && it.fragment == null
    }

internal fun validTranslationLanguage(input: String): Boolean =
    input.length <= 64 && Regex("[a-zA-Z]{2,8}(-[a-zA-Z0-9]{1,8})*").matches(input) && Locale.forLanguageTag(input).language.isNotEmpty()

data class TranslationPreferences(
    val language: String = "",
    val consent: Boolean = false,
    val libre: LibreTranslateConnection? = null,
)

class TranslationCache(private val db: BrookDatabase) {
    private val dao = db.translationDao()

    suspend fun preferences(): TranslationPreferences {
        val prefs = dao.preferences() ?: return TranslationPreferences()
        val libre = prefs.libreServer?.let(::libreTranslateServer)?.let { LibreTranslateConnection(it, prefs.libreKey) }
        return TranslationPreferences(prefs.language, prefs.consent, libre)
    }

    suspend fun configure(language: String, consent: Boolean) {
        db.withTransaction {
            val current = dao.preferences() ?: emptyPreferences()
            dao.configure(current.copy(language = language, consent = if (current.libreServer == null) consent else current.consent))
        }
    }

    suspend fun configureLibre(server: HttpUrl?, language: String, sealedKey: String?, keepKey: Boolean) {
        db.withTransaction {
            val current = dao.preferences() ?: emptyPreferences()
            val address = server?.toString()
            val key = if (keepKey && current.libreServer == address) current.libreKey else sealedKey
            dao.configure(current.copy(
                language = if (server == null) current.language else language,
                libreServer = address,
                libreKey = key.takeIf { server != null },
            ))
        }
    }

    suspend fun clear() = dao.clear()

    suspend fun save(entryId: Long, fullText: Boolean, reply: TranslationReply, libre: LibreTranslateConnection? = null) {
        db.withTransaction {
            if (db.entryDao().entryNow(entryId) != null && (libre == null || preferences().libre == libre)) {
                dao.put(TranslationEntity(
                    entryId, fullText, reply.language, format = if (libre == null) 1 else 2,
                    sourceHash = cacheHash(reply.sourceHash, libre), reply = Json.encodeToString(reply),
                ))
            }
        }
    }

    suspend fun read(entryId: Long, fullText: Boolean, sourceHash: String, language: String, libre: LibreTranslateConnection? = null): TranslationReply? =
        dao.read(entryId, fullText, cacheHash(sourceHash, libre), language, if (libre == null) 1 else 2)
            ?.let { Json.decodeFromString<TranslationReply>(it) }

    private fun cacheHash(hash: String, libre: LibreTranslateConnection?): String =
        if (libre == null) hash else TranslationReader.fingerprint(libre.server.toString(), "${libre.sealedKey.orEmpty()}:$hash")

    private fun emptyPreferences() = TranslationPreferencesEntity(language = "", consent = false)
}
