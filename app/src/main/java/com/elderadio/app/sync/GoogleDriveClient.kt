package com.elderadio.app.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

@Serializable
data class DriveFileItem(
    val id: String,
    val name: String,
    val mimeType: String = "",
    val size: String? = null,
    val md5Checksum: String? = null,
    val modifiedTime: String = ""
) {
    val isFolder: Boolean
        get() = mimeType == FOLDER_MIME_TYPE

    val sizeBytes: Long
        get() = size?.toLongOrNull() ?: 0L

    companion object {
        const val FOLDER_MIME_TYPE = "application/vnd.google-apps.folder"
    }
}

@Serializable
private data class DriveFileListResponse(
    val nextPageToken: String? = null,
    val files: List<DriveFileItem> = emptyList()
)

class DriveApiException(message: String) : IOException(message)

class GoogleDriveClient(
    private val okHttpClient: OkHttpClient = defaultHttpClient()
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun listChildren(folderId: String, apiKey: String): List<DriveFileItem> =
        withContext(Dispatchers.IO) {
            val allItems = mutableListOf<DriveFileItem>()
            var pageToken: String? = null
            val safeFolderId = folderId.replace("'", "\\'")

            do {
                val urlBuilder = "https://www.googleapis.com/drive/v3/files".toHttpUrl().newBuilder()
                    .addQueryParameter("q", "'$safeFolderId' in parents and trashed = false")
                    .addQueryParameter(
                        "fields",
                        "nextPageToken,files(id,name,mimeType,size,md5Checksum,modifiedTime)"
                    )
                    .addQueryParameter("pageSize", "200")
                    .addQueryParameter("supportsAllDrives", "true")
                    .addQueryParameter("includeItemsFromAllDrives", "true")
                    .addQueryParameter("key", apiKey)

                if (!pageToken.isNullOrBlank()) {
                    urlBuilder.addQueryParameter("pageToken", pageToken)
                }

                val request = Request.Builder()
                    .url(urlBuilder.build())
                    .get()
                    .build()

                okHttpClient.newCall(request).execute().use { response ->
                    val bodyText = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val hint = when (response.code) {
                            400, 403 -> "Check that your Google Drive API key is valid, Drive API is enabled, and the folder is shared as 'Anyone with the link -> Viewer'."
                            404 -> "Google Drive folder not found. Double-check the Folder ID."
                            else -> "Google Drive returned HTTP ${response.code}."
                        }
                        throw DriveApiException(hint)
                    }
                    val parsed = json.decodeFromString<DriveFileListResponse>(bodyText)
                    allItems.addAll(parsed.files)
                    pageToken = parsed.nextPageToken
                }
            } while (!pageToken.isNullOrBlank())

            allItems
        }

    /**
     * Downloads a Google Drive file cleanly with automatic HTTP Range resume if a partial `.tmp`
     * file already exists from an interrupted download, reporting live progress via [onProgress].
     */
    suspend fun downloadFile(
        fileId: String,
        apiKey: String,
        destinationFile: File,
        expectedSizeBytes: Long = 0L,
        onProgress: ((downloadedBytes: Long, totalBytes: Long) -> Unit)? = null
    ): Unit = withContext(Dispatchers.IO) {
        destinationFile.parentFile?.mkdirs()
        val tempFile = File(destinationFile.parentFile, "${destinationFile.name}.tmp")

        // If a leftover partial file is larger than expected, start fresh
        if (tempFile.exists() && expectedSizeBytes > 0L && tempFile.length() > expectedSizeBytes) {
            tempFile.delete()
        }

        // If temp file already has the exact expected bytes, just finalize it
        if (tempFile.exists() && expectedSizeBytes > 0L && tempFile.length() == expectedSizeBytes) {
            finalizeTempFile(tempFile, destinationFile)
            onProgress?.invoke(expectedSizeBytes, expectedSizeBytes)
            return@withContext
        }

        val existingPartialBytes = if (tempFile.exists()) tempFile.length() else 0L

        val url = "https://www.googleapis.com/drive/v3/files/$fileId".toHttpUrl().newBuilder()
            .addQueryParameter("alt", "media")
            .addQueryParameter("acknowledgeAbuse", "true")
            .addQueryParameter("supportsAllDrives", "true")
            .addQueryParameter("key", apiKey)
            .build()

        val reqBuilder = Request.Builder().url(url).get()
        if (existingPartialBytes > 0L) {
            reqBuilder.header("Range", "bytes=$existingPartialBytes-")
        }

        okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
            if (response.code == 416) {
                // Range not satisfiable (stale partial file) -> clear and retry cleanly from byte 0
                tempFile.delete()
                downloadFile(fileId, apiKey, destinationFile, expectedSizeBytes, onProgress)
                return@withContext
            }

            if (!response.isSuccessful) {
                if (response.code in 400..499) {
                    tempFile.delete()
                }
                throw DriveApiException("Download failed (HTTP ${response.code}) for file $fileId")
            }

            val contentType = response.header("Content-Type").orEmpty().lowercase()
            if (contentType.contains("text/html")) {
                tempFile.delete()
                throw DriveApiException("Google Drive returned a webpage instead of the audio file. Verify folder sharing permissions.")
            }

            val isResumed = response.code == 206 && existingPartialBytes > 0L
            val baseOffset = if (isResumed) existingPartialBytes else 0L
            val body = response.body ?: throw DriveApiException("Empty download response")
            val contentLength = body.contentLength()
            val totalBytes = when {
                expectedSizeBytes > 0L -> expectedSizeBytes
                contentLength > 0L -> baseOffset + contentLength
                else -> 0L
            }

            body.byteStream().use { input ->
                FileOutputStream(tempFile, isResumed).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var downloaded = baseOffset
                    var lastReportedBytes = downloaded
                    onProgress?.invoke(downloaded, totalBytes)

                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        // Report progress roughly every 256 KB to keep UI & notification responsive
                        if (downloaded - lastReportedBytes >= 256 * 1024) {
                            onProgress?.invoke(downloaded, totalBytes)
                            lastReportedBytes = downloaded
                        }
                    }
                    output.flush()
                    onProgress?.invoke(downloaded, totalBytes)
                }
            }
        }

        finalizeTempFile(tempFile, destinationFile)
    }

    private fun finalizeTempFile(tempFile: File, destinationFile: File) {
        if (destinationFile.exists()) destinationFile.delete()
        if (!tempFile.renameTo(destinationFile)) {
            tempFile.copyTo(destinationFile, overwrite = true)
            tempFile.delete()
        }
    }

    companion object {
        fun defaultHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(120, TimeUnit.SECONDS)
                .writeTimeout(60, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .followRedirects(true)
                .build()
        }
    }
}
