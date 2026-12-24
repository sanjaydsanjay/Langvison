package com.linguavision.ai.core.workers

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.linguavision.ai.core.database.CachedDownloadEntity
import com.linguavision.ai.core.database.DownloadDao
import com.linguavision.ai.core.network.StreamingUploadRequestBody
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Shared OkHttpClient for direct presigned storage transfers (no auth header leakage). */
internal object StorageTransferHttp {
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.MINUTES)
            .writeTimeout(5, TimeUnit.MINUTES)
            .retryOnConnectionFailure(true)
            .build()
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WorkerDatabaseEntryPoint {
    fun downloadDao(): DownloadDao
}

/**
 * Streams a local video URI directly to a backend-issued presigned PUT URL.
 */
class VideoUploadWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val putUrl = inputData.getString(KEY_PUT_URL) ?: return@withContext Result.failure(
            workDataOf(KEY_ERROR to "Missing upload URL.")
        )
        val uriString = inputData.getString(KEY_VIDEO_URI) ?: return@withContext Result.failure(
            workDataOf(KEY_ERROR to "Missing local video URI.")
        )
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
            StorageTransferHttp.client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("Upload failed HTTP ${resp.code}")
            }
        }.fold(
            onSuccess = { Result.success(workDataOf(KEY_PROGRESS to 100)) },
            onFailure = { err ->
                Result.failure(workDataOf(KEY_ERROR to (err.message ?: "Upload failed")))
            }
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
 * and persists metadata in Room DownloadDao so download history survives app restarts.
 */
class MediaDownloadWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val getUrl = inputData.getString(KEY_GET_URL) ?: return@withContext Result.failure(
            workDataOf(KEY_ERROR to "Missing download URL.")
        )
        val displayName = inputData.getString(KEY_DISPLAY_NAME) ?: "linguavision_output.mp4"
        val mimeType = inputData.getString(KEY_MIME_TYPE) ?: "video/mp4"
        val downloadId = inputData.getString(KEY_DOWNLOAD_ID) ?: UUID.randomUUID().toString()
        val kind = inputData.getString(KEY_KIND) ?: when {
            mimeType.startsWith("audio/") -> "Audio"
            mimeType.startsWith("video/") -> "Video"
            else -> "Subtitles"
        }
        val formatLabel = inputData.getString(KEY_FORMAT_LABEL)
            ?: displayName.substringAfterLast('.', "MP4").uppercase()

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
            ?: return@withContext Result.failure(
                workDataOf(KEY_ERROR to "Unable to create MediaStore destination.")
            )

        var bytesWritten = 0L
        runCatching {
            val request = Request.Builder().url(getUrl).get().build()
            StorageTransferHttp.client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("Download failed HTTP ${resp.code}")
                val total = resp.body?.contentLength() ?: -1L
                val source = resp.body?.byteStream() ?: throw IOException("Empty download body")
                resolver.openOutputStream(destUri)?.use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val read = source.read(buf)
                        if (read == -1) break
                        out.write(buf, 0, read)
                        bytesWritten += read
                        if (total > 0) {
                            val pct = ((bytesWritten * 100) / total).toInt().coerceIn(0, 100)
                            setProgressAsync(workDataOf(KEY_PROGRESS to pct))
                        }
                    }
                } ?: throw IOException("Unable to open MediaStore output stream.")
            }

            val downloadDao = EntryPointAccessors.fromApplication(
                applicationContext,
                WorkerDatabaseEntryPoint::class.java
            ).downloadDao()
            downloadDao.upsert(
                CachedDownloadEntity(
                    id = downloadId,
                    title = displayName,
                    kind = kind,
                    formatLabel = formatLabel,
                    localUri = destUri.toString(),
                    sizeBytes = bytesWritten,
                    savedAtEpochMs = System.currentTimeMillis()
                )
            )
        }.fold(
            onSuccess = {
                Result.success(
                    workDataOf(
                        KEY_LOCAL_URI to destUri.toString(),
                        KEY_FILE_SIZE to bytesWritten,
                        KEY_PROGRESS to 100
                    )
                )
            },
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
        const val KEY_DOWNLOAD_ID = "download_id"
        const val KEY_KIND = "kind"
        const val KEY_FORMAT_LABEL = "format_label"
        const val KEY_PROGRESS = "progress"
        const val KEY_LOCAL_URI = "local_uri"
        const val KEY_FILE_SIZE = "file_size"
        const val KEY_ERROR = "error"
    }
}
