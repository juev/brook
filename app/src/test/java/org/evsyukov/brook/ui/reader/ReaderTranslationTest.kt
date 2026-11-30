package org.evsyukov.brook.ui.reader

import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.*
import kotlinx.serialization.json.Json
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okio.Buffer
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.evsyukov.brook.data.account.TokenCipher
import java.util.concurrent.CopyOnWriteArrayList
import org.evsyukov.brook.data.EntryActions
import org.evsyukov.brook.data.TreeEditor
import org.evsyukov.brook.data.account.Account
import org.evsyukov.brook.data.account.AccountSession
import org.evsyukov.brook.data.db.BrookDatabase
import org.evsyukov.brook.data.db.EntryEntity
import org.evsyukov.brook.data.fulltext.FullTextExtractor
import org.evsyukov.brook.data.images.ImageCache
import org.evsyukov.brook.data.remote.*
import org.evsyukov.brook.data.translation.*
import org.evsyukov.brook.sync.SyncEngine
import org.jsoup.Jsoup
import org.junit.*
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class ReaderTranslationTest {
    @get:Rule val folder = TemporaryFolder()
    private val server = MockWebServer()
    private lateinit var db: BrookDatabase
    private lateinit var vm: ReaderViewModel
    private lateinit var session: AccountSession
    private val entry = EntryEntity(1,"feed/1","Original","","https://example.org",1,"<p>Original</p>","",true,false,1)
    private lateinit var collector: Job
    private val mainDispatcher = UnconfinedTestDispatcher()
    private val libreRequests = CopyOnWriteArrayList<Request>()
    private val offlineInputs = CopyOnWriteArrayList<BergamotSegment>()
    private val offlineLanguages = CopyOnWriteArrayList<String>()
    private val modelReady = CompletableDeferred<Unit>()
    private var offlineDelegate: BergamotEngine? = null
    private val cipher = object : TokenCipher {
        override fun encrypt(plain: String) = "sealed:$plain"
        override fun decrypt(sealed: String) = sealed.removePrefix("sealed:")
    }
    @Volatile private var corruptLibreLink = false
    @Volatile private var removeLibreCodeMarker = false

    private fun Request.formValue(key: String): String? {
        val encoded = Buffer().apply { checkNotNull(body).writeTo(this) }.readUtf8()
        return url.newBuilder().encodedQuery(encoded).build().queryParameter(key)
    }

    @Before fun setup() = runBlocking<Unit> {
        Dispatchers.setMain(mainDispatcher)
        server.start()
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<android.content.Context>(),BrookDatabase::class.java).allowMainThreadQueries().build()
        val http = OkHttpClient()
        val api = GReaderClient(http,server.url("/api/greader.php"),"fixture")
        session = AccountSession(Account("a",api.apiBase.toString(),"alice"),db,api,SyncEngine(db,api),EntryActions(db),TreeEditor(db,api),ImageCache(folder.newFolder(),http),FullTextExtractor(http),TranslationApi(http,api))
        db.entryDao().insertIgnore(listOf(entry,entry.copy(id=2,title="Other")))
        TranslationCache(db).configure("ru",true)
        val libreHttp = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            libreRequests.add(request)
            val translation = if (request.formValue("format") == "html") {
                val link = if (corruptLibreLink) "https://example.org/changed" else "https://example.org/source"
                val requested = Jsoup.parseBodyFragment(checkNotNull(request.formValue("q")))
                val code = if (removeLibreCodeMarker) "" else requested.selectFirst("p > code")?.outerHtml().orEmpty()
                val pre = requested.selectFirst("pre")?.outerHtml().orEmpty().replace("&lt;svg&gt;", "<svg>")
                "<p>Полная статья <a href='$link'>ссылка</a> $code</p>$pre"
            } else "Заголовок"
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(Json.encodeToString(mapOf("translatedText" to translation)).toResponseBody()).build()
        }.build()
        val localEngine = object : BergamotEngine {
            override suspend fun prepare(onDownload: suspend (Int) -> Unit) {
                onDownload(42)
                modelReady.await()
            }

            override suspend fun translate(segments: List<BergamotSegment>): List<String> {
                offlineInputs.addAll(segments)
                offlineDelegate?.let { return it.translate(segments) }
                // The packaged Bergamot worker returns an empty string for a zero-width spacer.
                return segments.mapIndexed { i, segment ->
                    when {
                        segment.text == "\ufeff" -> ""
                        i == 0 -> "Локальный заголовок"
                        else -> "Полный перевод"
                    }
                }
            }
        }
        vm = ReaderViewModel(session, LibreTranslateApi(libreHttp), cipher) { language ->
            offlineLanguages += language
            localEngine
        }
        collector = CoroutineScope(Dispatchers.Main).launch { vm.state.collect {} }
        vm.show(1)
        withTimeout(5_000) { vm.state.first { it.entry?.id == 1L } }
    }

    @After fun cleanup() = runBlocking<Unit> {
        session.translationLifetime.cancelAndJoin()
        vm.viewModelScope.coroutineContext[Job]?.cancelAndJoin()
        collector.cancelAndJoin()
        server.close(); db.close(); Dispatchers.resetMain()
    }

    private fun answers(delay: Boolean = false) {
        val source = TranslationReply("1","ru",sourceHash=TranslationReader.fingerprint(entry.title,entry.content),revision="a".repeat(64))
        server.enqueue(MockResponse.Builder().body("""{"version":1,"enabled":true}""").build())
        server.enqueue(MockResponse.Builder().body(Json.encodeToString(source)).build())
        server.enqueue(MockResponse.Builder().body(Json.encodeToString(source.copy(exists=true,complete=true,title="Перевод",content="<p>Текст</p>",done=1,total=1))).bodyDelay(if (delay) 1 else 0,java.util.concurrent.TimeUnit.SECONDS).build())
    }

    @Test fun libreTranslateSendsTheSelectedFullTextAndReusesOnlyItsOwnCache() = runBlocking<Unit> {
        val html = "<p>Full article <a href='https://example.org/source'>source</a> <code>git status</code></p>" +
            "<pre><code>println(&quot;&lt;svg&gt;&quot;)</code></pre>"
        db.entryDao().setFullContent(1, html)
        withTimeout(5_000) { vm.state.first { it.showFullText } }
        val cache = TranslationCache(db)
        cache.configure("ru", false)
        val serverUrl = checkNotNull(libreTranslateServer("https://translate.example.test/engine/"))
        val hash = TranslationReader.fingerprint(entry.title, html)
        val freshgoResult = TranslationReply("1", "ru", sourceHash = hash, exists = true, complete = true, title = "Freshgo")
        cache.save(1, true, freshgoResult)
        cache.configure("ru", false, TranslationProvider.LIBRE_TRANSLATE, serverUrl, cipher.encrypt("fixture-key"))

        vm.translate().join()
        val translated = withTimeout(5_000) { vm.state.first { it.translation != null } }
        assertThat(translated.displayTitle).isEqualTo("Заголовок")
        assertThat(translated.displayBody).contains("git status")
        assertThat(Jsoup.parseBodyFragment(translated.displayBody).selectFirst("pre code")?.wholeText())
            .isEqualTo("println(\"<svg>\")")
        assertThat(libreRequests).hasSize(2)
        val body = libreRequests.first()
        assertThat(body.url.toString()).isEqualTo("https://translate.example.test/engine/translate")
        assertThat(body.formValue("q")).contains("Full article")
        assertThat(body.formValue("q")).doesNotContain("Original</p>")
        assertThat(body.formValue("q")).doesNotContain("git status")
        assertThat(body.formValue("q")).doesNotContain("svg")
        assertThat(body.formValue("api_key")).isEqualTo("fixture-key")
        assertThat(body.header("Authorization")).isNull()
        assertThat(server.requestCount).isEqualTo(0)

        vm.showOriginal()
        withTimeout(5_000) { vm.state.first { it.translation == null } }
        assertThat(vm.state.value.entry?.fullContent).isEqualTo(html)
        vm.translate().join()
        assertThat(libreRequests).hasSize(2)

        cache.configure(
            "ru", false, TranslationProvider.LIBRE_TRANSLATE,
            checkNotNull(libreTranslateServer("https://other.example.test")), keepKey = true,
        )
        vm.translate().join()
        assertThat(libreRequests).hasSize(4)
        assertThat(libreRequests.last().formValue("api_key")).isNull()
        assertThat(cache.read(1, true, hash, "ru")).isEqualTo(freshgoResult)
    }

    @Test fun libreTranslateRejectsChangedLinksWithoutFallingBack() = runBlocking<Unit> {
        db.entryDao().setFullContent(1, "<p>Full article <a href='https://example.org/source'>source</a> <code>git status</code></p>")
        withTimeout(5_000) { vm.state.first { it.showFullText } }
        TranslationCache(db).configure("ru", false, TranslationProvider.LIBRE_TRANSLATE, libreTranslateServer("https://translate.example.test"))
        corruptLibreLink = true
        val notice = async(Dispatchers.Unconfined) { withTimeout(5_000) { vm.translationNotices.first() } }

        vm.translate().join()

        assertThat(notice.await()).isEqualTo(org.evsyukov.brook.R.string.translation_libre_failed)
        assertThat(vm.state.value.translation).isNull()
        assertThat(libreRequests).hasSize(1)
        assertThat(server.requestCount).isEqualTo(0)
    }

    @Test fun libreTranslateRejectsMissingCodeMarkers() = runBlocking<Unit> {
        db.entryDao().setFullContent(1, "<p>Full article <a href='https://example.org/source'>source</a> <code>git status</code></p>")
        withTimeout(5_000) { vm.state.first { it.showFullText } }
        TranslationCache(db).configure("ru", false, TranslationProvider.LIBRE_TRANSLATE, libreTranslateServer("https://translate.example.test"))
        removeLibreCodeMarker = true
        val notice = async(Dispatchers.Unconfined) { withTimeout(5_000) { vm.translationNotices.first() } }

        vm.translate().join()

        assertThat(notice.await()).isEqualTo(org.evsyukov.brook.R.string.translation_libre_failed)
        assertThat(vm.state.value.displayBody).contains("git status")
        assertThat(vm.state.value.translation).isNull()
        assertThat(libreRequests).hasSize(1)
    }

    @Test fun automaticFullTextSourceChangeCancelsInflightTranslation() = runBlocking<Unit> {
        answers(delay=true)
        val job=vm.translate()
        withContext(Dispatchers.IO) { repeat(3) { requireNotNull(server.takeRequest(5,java.util.concurrent.TimeUnit.SECONDS)) } }
        db.entryDao().setFullContent(1,"<p>Full article</p>")
        withTimeout(5_000) { vm.state.first { it.showFullText } }
        job.join()
        assertThat(job.isCancelled).isTrue()
        assertThat(vm.state.value.translation).isNull()
    }

    @Test fun terminalSameLanguageAndPartialResultsHaveExplicitNotices() = runBlocking<Unit> {
        val hash = TranslationReader.fingerprint(entry.title,entry.content)
        for ((reply,message) in listOf(
            TranslationReply("1","ru",sourceHash=hash,revision="a".repeat(64),exists=true,complete=true,sameLanguage=true,title=entry.title,content=entry.content) to org.evsyukov.brook.R.string.translation_same,
            TranslationReply("1","ru",sourceHash=hash,revision="a".repeat(64),exists=true,complete=true,title="Partial",content="body",done=1,total=1,failed=1) to org.evsyukov.brook.R.string.translation_partial,
        )) {
            TranslationCache(db).save(1,false,reply)
            val notice = async(Dispatchers.Unconfined) { withTimeoutOrNull(5_000) { vm.translationNotices.first() } }
            vm.translate().join()
            assertThat(notice.await()).isEqualTo(message)
        }
        assertThat(server.requestCount).isEqualTo(0)
    }

    @Test fun translateUsesTheLanguageAndConsentSavedInSettings() = runBlocking<Unit> {
        TranslationCache(db).configure("ru",true)
        answers()
        vm.translate().join()
        val shown = withTimeoutOrNull(5_000) { vm.state.first { it.translation != null } }
        assertThat(shown?.translation?.title).isEqualTo("Перевод")
    }

    @Test fun firstUseRequestsSetupWithoutContactingServer() = runBlocking<Unit> {
        TranslationCache(db).configure("",false)
        server.enqueue(MockResponse.Builder().code(404).build())
        val notice = async(Dispatchers.Unconfined) { withTimeout(5_000) { vm.translationNotices.first() } }
        vm.translate().join()
        assertThat(notice.await()).isEqualTo(org.evsyukov.brook.R.string.translation_settings_required)
        assertThat(server.requestCount).isEqualTo(0)
    }

    @Test fun theSameTranslateActionDownloadsAndUsesOnlyTheSelectedLocalProvider() = runBlocking<Unit> {
        db.entryDao().setFullContent(1, "<p>Full English article</p>")
        withTimeout(5_000) { vm.state.first { it.showFullText } }
        val cache = TranslationCache(db)
        cache.configure("de", true, TranslationProvider.LIBRE_TRANSLATE, libreTranslateServer("https://translate.example.test"))
        cache.configure("uk", false, TranslationProvider.ON_DEVICE)

        val work = vm.translate()
        val downloading = withTimeout(5_000) { vm.state.first { it.modelDownloadPercent == 42 } }
        assertThat(downloading.offlineTranslation).isTrue()
        assertThat(offlineInputs).isEmpty()
        modelReady.complete(Unit)
        work.join()
        val translated = withTimeout(5_000) { vm.state.first { it.translation != null } }
        assertThat(translated.translation?.language).isEqualTo("uk")
        assertThat(offlineLanguages).containsExactly("uk")
        assertThat(translated.displayBody).contains("Полный перевод")
        assertThat(offlineInputs.map { it.text }).containsExactly("Original", "Full English article")
        assertThat(libreRequests).isEmpty()
        assertThat(server.requestCount).isEqualTo(0)
        assertThat(cache.preferences().language).isEqualTo("de")
    }

    @Test fun changingTheTargetWhileTheModelDownloadsCannotPublishAnOldLanguage() = runBlocking<Unit> {
        val cache = TranslationCache(db)
        cache.configure("uk", false, TranslationProvider.ON_DEVICE)
        val work = vm.translate()
        withTimeout(5_000) { vm.state.first { it.modelDownloadPercent == 42 } }
        cache.configure("de", false, TranslationProvider.ON_DEVICE)
        modelReady.complete(Unit)
        withTimeout(5_000) { work.join() }
        assertThat(offlineLanguages).containsExactly("uk")
        assertThat(vm.state.value.translation).isNull()

        withTimeout(5_000) { vm.translate().join() }
        val translated = withTimeout(5_000) { vm.state.first { it.translation != null } }
        assertThat(translated.translation?.language).isEqualTo("de")
        assertThat(offlineLanguages).containsExactly("uk", "de").inOrder()
        assertThat(server.requestCount).isEqualTo(0)
    }

    @Test fun localTranslationWorksAfterDownloadingFullTextWithAnInvisibleSpacer() = runBlocking<Unit> {
        val prose = "The full article describes how animals survive winter in the north. ".repeat(5)
        server.enqueue(MockResponse.Builder().body("<article><p>$prose</p><p>&#65279;</p><p>$prose</p></article>").build())
        db.entryDao().insertIgnore(listOf(entry.copy(id = 3, url = server.url("/article").toString())))
        vm.show(3)
        withTimeout(5_000) { vm.state.first { it.entry?.id == 3L } }
        vm.toggleFullText()
        val full = withTimeout(5_000) { vm.state.first { it.showFullText } }
        assertThat(Jsoup.parseBodyFragment(full.displayBody).select("p").map { it.text() }).contains("\ufeff")
        TranslationCache(db).configure("ru", false, TranslationProvider.ON_DEVICE)
        modelReady.complete(Unit)

        withTimeout(5_000) { vm.translate().join() }

        assertThat(offlineInputs.map { it.text.trim() }).containsExactly("Original", prose.trim(), prose.trim()).inOrder()
        val translated = withTimeout(5_000) { vm.state.first { it.translation != null } }
        assertThat(translated.displayBody).contains("Полный перевод")
        assertThat(server.requestCount).isEqualTo(1)
        vm.toggleFullText()
        val excerpt = withTimeout(5_000) { vm.state.first { !it.showFullText && it.translation == null } }
        assertThat(excerpt.displayBody).isEqualTo(entry.content)
    }

    @Test fun oversizedFullTextExplainsWhyOnDeviceTranslationWasRefused() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        offlineDelegate = BergamotWebView(context)
        val full = "<p>${"A long article. ".repeat(6_251)}</p>"
        db.entryDao().setFullContent(1, full)
        withTimeout(5_000) { vm.state.first { it.showFullText } }
        TranslationCache(db).configure("ru", false, TranslationProvider.ON_DEVICE)
        modelReady.complete(Unit)

        withTimeout(5_000) { vm.translate().join() }

        val notice = withTimeout(5_000) { vm.translationNotices.first() }
        assertThat(context.resources.getResourceEntryName(notice)).isEqualTo("translation_offline_too_long")
        assertThat(vm.state.value.displayBody).isEqualTo(full)
        assertThat(server.requestCount).isEqualTo(0)
    }

    @Test fun unsupportedServerProducesActionableNoticeInsteadOfCrashing() = runBlocking<Unit> {
        server.enqueue(MockResponse.Builder().code(404).build())
        val notice = async(Dispatchers.Unconfined) { withTimeoutOrNull(5_000) { vm.translationNotices.first() } }
        vm.translate().join()
        assertThat(notice.await()).isEqualTo(org.evsyukov.brook.R.string.translation_unavailable)
        assertThat(vm.state.value.translation).isNull()
    }

    @Test fun reportsProgressWhileRequestIsInFlight() = runBlocking<Unit> {
        answers(delay=true)
        val job = vm.translate()
        withContext(Dispatchers.IO) { repeat(3) { requireNotNull(server.takeRequest(5, java.util.concurrent.TimeUnit.SECONDS)) } }
        mainDispatcher.scheduler.runCurrent()
        assertThat(vm.state.value.loadingTranslation).isTrue()
        job.join()
        withTimeout(5_000) { vm.state.first { it.translation != null && !it.loadingTranslation } }
    }

    @Test fun retiringAccountCancelsAndJoinsItsInflightTranslation() = runBlocking<Unit> {
        answers(delay=true)
        val job = vm.translate()
        withContext(Dispatchers.IO) { repeat(3) { requireNotNull(server.takeRequest(5, java.util.concurrent.TimeUnit.SECONDS)) } }
        session.translationLifetime.cancelAndJoin()
        job.join()
        assertThat(job.isCancelled).isTrue()
        assertThat(TranslationCache(db).read(1,false,TranslationReader.fingerprint(entry.title,entry.content),"ru")).isNull()
    }

    @Test fun showOriginalCancelsInflightTranslation() = runBlocking<Unit> {
        answers(delay=true)
        val job = vm.translate()
        withContext(Dispatchers.IO) { repeat(3) { requireNotNull(server.takeRequest(5, java.util.concurrent.TimeUnit.SECONDS)) } }
        vm.showOriginal()
        job.join()
        assertThat(job.isCancelled).isTrue()
        assertThat(vm.state.value.translation).isNull()
    }

    @Test fun translationDoesNotFollowNavigationOrFullTextSourceChanges() = runBlocking<Unit> {
        answers(); vm.translate().join()
        withTimeout(5_000) { vm.state.first { it.translation != null } }
        vm.show(2)
        val other = withTimeout(5_000) { vm.state.first { it.entry?.id == 2L } }
        assertThat(other.translation).isNull()
        vm.show(1)
        withTimeout(5_000) { vm.state.first { it.entry?.id == 1L } }
        vm.translate().join()
        withTimeout(5_000) { vm.state.first { it.translation != null } }
        db.entryDao().setFullContent(1,"<p>Full</p>")
        val full = withTimeout(5_000) { vm.state.first { it.showFullText } }
        assertThat(full.translation).isNull()
    }

    @Test fun translatesInPlaceAndCanShowOriginalWithoutChangingFlagsOrFullText() = runBlocking<Unit> {
        answers()
        vm.translate().join()
        val shown = withTimeoutOrNull(5_000) { vm.state.first { it.translation != null } }
        assertThat(shown?.translation?.title).isEqualTo("Перевод")
        assertThat(vm.state.value.entry?.title).isEqualTo("Original")
        vm.showOriginal()
        mainDispatcher.scheduler.runCurrent()
        assertThat(vm.state.value.translation).isNull()
        assertThat(db.entryDao().entryNow(1)?.content).isEqualTo(entry.content)
        assertThat(db.entryDao().entryNow(1)?.fullContent).isNull()
        assertThat(db.entryDao().entryNow(1)?.isStarred).isFalse()
    }
}
