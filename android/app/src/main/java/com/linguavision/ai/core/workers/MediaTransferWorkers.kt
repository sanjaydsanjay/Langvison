package com.linguavision.ai.core.workers

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.linguavision.ai.core.network.StreamingUploadRequestBody
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/**
 * Streams a local video URI directly to a backend-issued presigned S3/MinIO PUT URL.
 */
class VideoUploadWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val putUrl = inputData.getString(KEY_PUT_URL) ?: return@withContext Result.failure()
        val uriString = inputData.getString(KEY_VIDEO_URI) ?: return@withContext Result.failure()
        val mimeType = inputData.getString(KEY_MIME_TYPE) ?: "video/mp4"
        val sizeBytes = inputData.getLong(KEY_SIZE_BYTES, -1L)

        val body = StreamingUploadRequestBody(
            contentResolver = applicationContext.contentResolver,
            uri = Uri.parse(uriString),
            mimeType = mimeType,
            contentLengthBytes = sizeBytes,
            onProgress = { uploaded, total ->
                if (total > 0) {
                    val pct = ((uploaded * 100) / total).toInt().coerceIn(0, 100)
                    setProgressAsync(workDataOf(KEY_PROGRESS to pct))
                }
            }
        )

        val request = Request.Builder()
            .url(putUrl)
            .put(body)
            .header("Content-Type", mimeType)
            .build()

        runCatching {
            OkHttpClient().newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("Upload failed HTTP ${resp.code}")
            }
        }.fold(
            onSuccess = { Result.success() },
            onFailure = { err -> Result.failure(workDataOf(KEY_ERROR to (err.message ?: "Upload failed"))) }
        )
    }

    companion object {
        const val KEY_PUT_URL = "put_url"
        const val KEY_VIDEO_URI = "video_uri"
        const val KEY_MIME_TYPE = "mime_type"
        const val KEY_SIZE_BYTES = "size_bytes"
        const val KEY_PROGRESS = "progress"
        const val KEY_ERROR = "error"
    }
}

/**
 * Streams a signed GET URL directly into Android Scoped MediaStore
 * (no legacy WRITE_EXTERNAL_STORAGE permission required on API 29+).
 */
class MediaDownloadWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val getUrl = inputData.getString(KEY_GET_URL) ?: return@withContext Result.failure()
        val displayName = inputData.getString(KEY_DISPLAY_NAME) ?: "linguavision_output.mp4"
        val mimeType = inputData.getString(KEY_MIME_TYPE) ?: "video/mp4"

        val (collection, relPath) = when {
            mimeType.startsWith("audio/") ->
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI to "Music/LinguaVision AI"
            mimeType.startsWith("video/") ->
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI to "Movies/LinguaVision AI"
            else ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI to "Download/LinguaVision AI"
                } else {
                    MediaStore.Files.getContentUri("external") to "Download/LinguaVision AI"
                }
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
            }
        }

        val resolver = applicationContext.contentResolver
        val destUri = resolver.insert(collection, values)
            ?: return@withContext Result.failure(workDataOf(KEY_ERROR to "Unable to create MediaStore destination."))

        runCatching {
            val request = Request.Builder().url(getUrl).get().build()
            OkHttpClient().newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("Download failed HTTP ${resp.code}")
                val total = resp.body?.contentLength() ?: -1L
                val source = resp.body?.byteStream() ?: throw IOException("Empty download body")
                resolver.openOutputStream(destUri)?.use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val read = source.read(buf)
                        if (read == -1) break
                        out.write(buf, 0, read)
                        done += read
                        if (total > 0) {
                            setProgressAsync(workDataOf(KEY_PROGRESS to ((done * 100) / total).toInt().coerceIn(0, 100)))
                        }
                    }
                } ?: throw IOException("Unable to open MediaStore output stream.")
            }
        }.fold(
            onSuccess = { Result.success(workDataOf(KEY_LOCAL_URI to destUri.toString())) },
            onFailure = { err ->
                resolver.delete(destUri, null, null)
                Result.failure(workDataOf(KEY_ERROR to (err.message ?: "Download failed")))
            }
        )
    }

    companion object {
        const val KEY_GET_URL = "get_url"
        const val KEY_DISPLAY_NAME = "display_name"
        const val KEY_MIME_TYPE = "mime_type"
        const val KEY_PROGRESS = "progress"
        const val KEY_LOCAL_URI = "local_uri"
        const val KEY_ERROR = "error"
    }
}
