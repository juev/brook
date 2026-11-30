package org.evsyukov.brook.data.translation

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.evsyukov.brook.data.remote.await
import java.io.File
import java.io.IOException
import java.security.MessageDigest

internal class BergamotDownloadFailed(cause: IOException) : IOException(cause)

internal class BergamotModelStore(
    private val directory: File,
    private val http: OkHttpClient,
    private val artifacts: List<Artifact>,
) {
    internal data class Artifact(val name: String, val url: String, val size: Long, val sha256: String)

    private val lock = Mutex()

    fun contains(name: String) = artifacts.any { it.name == name }

    fun open(name: String) = artifacts.firstOrNull { it.name == name }?.let { installedFile(it).inputStream() }

    suspend fun prepare(onProgress: suspend (Int) -> Unit) = lock.withLock {
        withContext(Dispatchers.IO) {
            val missing = artifacts.filter { installedFile(it).length() != it.size }
            if (missing.isEmpty()) return@withContext
            val total = artifacts.sumOf { it.size }
            var received = total - missing.sumOf { it.size }
            var percent = -1
            suspend fun report() {
                val next = (received * 100 / total).toInt()
                if (next != percent) {
                    percent = next
                    onProgress(percent)
                }
            }

            report()
            try {
                if (!directory.mkdirs() && !directory.isDirectory) throw IOException("Cannot create model directory")
                for (artifact in missing) {
                    download(artifact) { bytes ->
                        received += bytes
                        report()
                    }
                }
            } catch (error: IOException) {
                // A cancelled HTTP call may surface as IOException during a body read.
                currentCoroutineContext().ensureActive()
                throw BergamotDownloadFailed(error)
            }
        }
    }

    private fun installedFile(artifact: Artifact) = File(directory, "${artifact.sha256}-${artifact.name}")

    private suspend fun download(artifact: Artifact, progress: suspend (Int) -> Unit) = coroutineScope {
        val call = http.newCall(Request.Builder().url(artifact.url).build())
        val temporary = File.createTempFile("model-", ".part", directory)
        val cancelCall = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                call.cancel()
            }
        }
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var received = 0L
            call.await().use { response ->
                if (!response.isSuccessful) throw IOException("Model download HTTP ${response.code}")
                response.body.byteStream().use { input ->
                    temporary.outputStream().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            received += count
                            if (received > artifact.size) throw IOException("Model exceeds its expected size")
                            digest.update(buffer, 0, count)
                            output.write(buffer, 0, count)
                            progress(count)
                        }
                    }
                }
            }
            currentCoroutineContext().ensureActive()
            if (received != artifact.size || digest.digest().toHexString() != artifact.sha256) {
                throw IOException("Model failed its SHA-256 or size check")
            }
            if (!temporary.renameTo(installedFile(artifact))) throw IOException("Cannot install the model file")
        } finally {
            cancelCall.cancel()
            temporary.delete()
        }
    }
}
