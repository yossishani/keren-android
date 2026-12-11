package com.kerenarbel.app.library

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.kerenarbel.app.App
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

/**
 * Talks and episodes kept on the phone (owner: "offline browsing and talks download"). WorkManager does the
 * downloading, so it survives leaving the app and waits for a network. Files: files/audio/<sha1 of id>.mp3.
 * The player plays the local file whenever there is one (Library.localFile).
 */
object Downloads {
    private fun dir(ctx: Context) = File(ctx.filesDir, "audio").apply { mkdirs() }
    private fun fileFor(ctx: Context, id: String): File {
        val h = MessageDigest.getInstance("SHA-1").digest(id.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(dir(ctx), "$h.mp3")
    }

    fun start(ctx: Context, item: Item) {
        val url = item.audioUrl ?: return
        val lib = App.of(ctx).library
        if (lib.localFile(item.id) != null) return
        lib.setDownload(item, Download(fileFor(ctx, item.id).path, state = "queued"))
        val req = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workDataOf("id" to item.id, "url" to url, "item" to Json.encodeToString(Item.serializer(), item)))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .addTag("download")
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("dl:" + item.id, ExistingWorkPolicy.KEEP, req)
    }

    fun startAll(ctx: Context, items: List<Item>) = items.filter { it.playable }.forEach { start(ctx, it) }

    fun remove(ctx: Context, item: Item) {
        WorkManager.getInstance(ctx).cancelUniqueWork("dl:" + item.id)
        fileFor(ctx, item.id).delete()
        File(fileFor(ctx, item.id).path + ".part").delete()
        App.of(ctx).library.setDownload(item, null)
    }

    fun totalBytes(ctx: Context): Long = dir(ctx).listFiles()?.sumOf { it.length() } ?: 0
}

class DownloadWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val app = App.of(applicationContext)
        val item = runCatching { Json.decodeFromString(Item.serializer(), inputData.getString("item")!!) }.getOrNull() ?: return@withContext Result.failure()
        val url = inputData.getString("url") ?: return@withContext Result.failure()
        val target = File(app.library.state.value.downloads[item.id]?.file ?: return@withContext Result.failure())
        val part = File(target.path + ".part")
        try {
            app.api.http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                if (!r.isSuccessful) throw java.io.IOException("HTTP ${r.code}")
                val total = r.body.contentLength()
                var done = 0L
                var lastShown = 0f
                r.body.byteStream().use { input ->
                    part.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            val p = if (total > 0) done.toFloat() / total else 0f
                            if (p - lastShown > 0.02f) {
                                lastShown = p
                                app.library.setDownload(item, Download(target.path, done, "downloading", p))
                            }
                            if (isStopped) return@withContext Result.failure()
                        }
                    }
                }
                part.renameTo(target)
                app.library.setDownload(item, Download(target.path, target.length(), "done", 1f))
            }
            Result.success()
        } catch (e: Exception) {
            part.delete()
            if (runAttemptCount < 3) {
                app.library.setDownload(item, Download(target.path, 0, "queued", 0f))
                Result.retry()
            } else {
                app.library.setDownload(item, Download(target.path, 0, "failed", 0f))
                Result.failure()
            }
        }
    }
}
