package org.evsyukov.brook.data.translation

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

class BergamotModelStoreTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun reportsFirstDownloadAndReopensVerifiedFilesWithoutAnotherRequest() = runBlocking {
        val directory = temporary.newFolder()
        MockWebServer().use { server ->
            server.start()
            val artifacts = listOf(server.artifact("weights", "one"), server.artifact("vocab", "two"))
            server.respond("one")
            server.respond("two")
            val progress = mutableListOf<Int>()
            val store = BergamotModelStore(directory, OkHttpClient(), artifacts)
            store.prepare { progress.add(it) }
            assertThat(progress).containsExactly(0, 50, 100).inOrder()
            assertThat(store.open("weights")?.bufferedReader()?.use { it.readText() }).isEqualTo("one")
            assertThat(store.open("vocab")?.bufferedReader()?.use { it.readText() }).isEqualTo("two")
            assertThat(server.requestCount).isEqualTo(2)
            assertThat(server.takeRequest().method).isEqualTo("GET")
        }

        val offlineStore = BergamotModelStore(directory, OkHttpClient(), listOf(
            artifact("weights", "http://127.0.0.1:1/weights", "one"),
            artifact("vocab", "http://127.0.0.1:1/vocab", "two"),
        ))
        offlineStore.prepare { error("A saved model must not download again") }
        assertThat(offlineStore.open("vocab")?.bufferedReader()?.use { it.readText() }).isEqualTo("two")
    }

    @Test fun packsInTheSameDirectoryOnlyServeAndDownloadTheirOwnFiles() = runBlocking {
        val directory = temporary.newFolder()
        val client = OkHttpClient()
        MockWebServer().use { server ->
            server.start()
            val russian = server.artifact("vocab.enru.spm", "one")
            val german = server.artifact("vocab.ende.spm", "two")
            val ru = BergamotModelStore(directory, client, listOf(russian))
            val de = BergamotModelStore(directory, client, listOf(german))
            server.respond("one")
            ru.prepare { }
            server.respond("two")
            de.prepare { }
            assertThat(server.requestCount).isEqualTo(2)
            val paths = List(2) { checkNotNull(server.takeRequest(5, TimeUnit.SECONDS)).url.encodedPath }
            assertThat(paths).containsExactly("/${russian.name}", "/${german.name}").inOrder()
            assertThat(ru.contains(german.name)).isFalse()
            assertThat(de.open(russian.name)).isNull()
            assertThat(ru.open(russian.name)?.bufferedReader()?.use { it.readText() }).isEqualTo("one")
            assertThat(de.open(german.name)?.bufferedReader()?.use { it.readText() }).isEqualTo("two")
        }
    }

    @Test fun discardsCorruptBytesAndCanRetry() = runBlocking {
        val directory = temporary.newFolder()
        MockWebServer().use { server ->
            server.start()
            val artifact = server.artifact("weights", "good")
            val store = BergamotModelStore(directory, OkHttpClient(), listOf(artifact))
            server.respond("evil")

            val failure = runCatching { store.prepare {} }.exceptionOrNull()
            assertThat(failure).isInstanceOf(BergamotDownloadFailed::class.java)
            assertThat(directory.listFiles()?.asList()).isEmpty()

            server.respond("good")
            store.prepare {}
            assertThat(store.open("weights")?.bufferedReader()?.use { it.readText() }).isEqualTo("good")
        }
    }

    @Test fun cancellationClosesTheDownloadAndDiscardsTheTemporaryFile() = runBlocking {
        val directory = temporary.newFolder()
        MockWebServer().use { server ->
            server.start()
            val artifact = server.artifact("weights", "good")
            val store = BergamotModelStore(directory, OkHttpClient(), listOf(artifact))
            server.enqueue(MockResponse.Builder().body("good").bodyDelay(10, TimeUnit.SECONDS).build())
            val download = async { store.prepare {} }
            withContext(Dispatchers.IO) { checkNotNull(server.takeRequest(5, TimeUnit.SECONDS)) }

            withTimeout(5_000) { download.cancelAndJoin() }
            assertThat(directory.listFiles()?.asList()).isEmpty()
        }
    }

    private fun MockWebServer.respond(body: String) = enqueue(MockResponse.Builder().body(body).build())

    private fun MockWebServer.artifact(name: String, body: String) = artifact(name, url("/$name").toString(), body)

    private fun artifact(name: String, url: String, body: String): BergamotModelStore.Artifact {
        val data = body.toByteArray()
        val hash = MessageDigest.getInstance("SHA-256").digest(data).toHexString()
        return BergamotModelStore.Artifact(name, url, data.size.toLong(), hash)
    }
}
