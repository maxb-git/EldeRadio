package com.elderadio.app.sync

import android.content.Context
import android.media.MediaMetadataRetriever
import com.elderadio.app.data.BookDao
import com.elderadio.app.data.BookEntity
import com.elderadio.app.data.ChapterEntity
import com.elderadio.app.data.PodcastFeedConfig
import com.elderadio.app.data.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

class PodcastSyncEngine(
    private val context: Context,
    private val bookDao: BookDao,
    private val settingsRepository: SettingsRepository,
    private val okHttpClient: OkHttpClient = GoogleDriveClient.defaultHttpClient()
) {
    private val syncMutex = Mutex()

    private val podcastsRootDir: File
        get() = File(context.filesDir, "podcasts").apply { mkdirs() }

    suspend fun syncAllFeeds(
        activePlayingBookId: String? = null,
        onProgress: ((SyncProgress) -> Unit)? = null
    ): SyncResult = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            val settings = settingsRepository.getSettings()
            val feeds = settings.podcastFeeds
            val activeFeedIds = feeds.map { it.id }.toSet()

            // Remove any unsubscribed podcast books from Room + disk
            val existingPodcastBooks = bookDao.getAllBooks().filter { it.id.startsWith(PODCAST_BOOK_PREFIX) }
            var removedCount = 0
            for (book in existingPodcastBooks) {
                if (book.id !in activeFeedIds && book.id != activePlayingBookId) {
                    File(book.localDirectoryPath).deleteRecursively()
                    bookDao.deleteBookById(book.id)
                    removedCount++
                }
            }

            if (feeds.isEmpty()) {
                return@withContext SyncResult(
                    success = true,
                    booksSynced = 0,
                    booksRemoved = removedCount,
                    summary = "No podcast feeds configured."
                )
            }

            var syncedFeeds = 0
            var downloadedEpisodes = 0
            val errors = mutableListOf<String>()

            for (feed in feeds) {
                try {
                    onProgress?.invoke(
                        SyncProgress(
                            isSyncing = true,
                            statusMessage = "Checking podcast: ${feed.customTitle.ifBlank { feed.feedUrl }}..."
                        )
                    )
                    val xml = fetchText(feed.feedUrl)
                    val parsed = RssPodcastParser.parse(xml)
                    val targetEpisodes = parsed.episodes.take(feed.maxEpisodes.coerceIn(1, 20))
                    if (targetEpisodes.isEmpty()) continue

                    val feedDir = File(podcastsRootDir, feed.id).apply { mkdirs() }
                    val coverFile = File(feedDir, "cover.jpg")
                    if (parsed.imageUrl.isNotBlank() && (!coverFile.exists() || coverFile.length() == 0L)) {
                        runCatching { downloadUrlWithResume(parsed.imageUrl, coverFile, 0L, null) }
                    }

                    val existingWithChapters = bookDao.getBookWithChapters(feed.id)
                    val existingBook = existingWithChapters?.book
                    val previousCurrentFilePath = existingWithChapters?.currentChapter?.filePath

                    val expectedFiles = mutableSetOf<String>()
                    val chapters = mutableListOf<ChapterEntity>()
                    var totalDurationMs = 0L

                    targetEpisodes.forEachIndexed { idx, ep ->
                        val ext = guessAudioExtension(ep.audioUrl, ep.mimeType)
                        val fileName = "${shortHash(ep.guid)}.$ext"
                        expectedFiles.add(fileName)
                        val destFile = File(feedDir, fileName)

                        if (!destFile.exists() || destFile.length() == 0L) {
                            onProgress?.invoke(
                                SyncProgress(
                                    isSyncing = true,
                                    statusMessage = "Downloading ${ep.title}...",
                                    filesCompleted = idx,
                                    filesTotal = targetEpisodes.size,
                                    currentFilePercent = 0
                                )
                            )
                            downloadUrlWithResume(
                                url = ep.audioUrl,
                                destinationFile = destFile,
                                expectedSizeBytes = ep.sizeBytes,
                                onProgress = { downloaded, total ->
                                    val pct = if (total > 0L) {
                                        ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                                    } else {
                                        -1
                                    }
                                    onProgress?.invoke(
                                        SyncProgress(
                                            isSyncing = true,
                                            statusMessage = if (pct >= 0) "Downloading ${ep.title} ($pct%)" else "Downloading ${ep.title}...",
                                            filesCompleted = idx,
                                            filesTotal = targetEpisodes.size,
                                            currentFilePercent = pct
                                        )
                                    )
                                }
                            )
                            downloadedEpisodes++
                        }

                        val measuredDuration = if (ep.durationMs > 0L) {
                            ep.durationMs
                        } else {
                            readAudioDurationMs(destFile)
                        }
                        totalDurationMs += measuredDuration

                        chapters.add(
                            ChapterEntity(
                                bookId = feed.id,
                                chapterIndex = idx,
                                title = ep.title,
                                filePath = destFile.absolutePath,
                                startMs = 0L,
                                durationMs = measuredDuration
                            )
                        )
                    }

                    // Prune old episode audio files beyond maxEpisodes (never deleting active file)
                    feedDir.listFiles()?.forEach { file ->
                        if (file.isFile &&
                            file.name != "cover.jpg" &&
                            !file.name.endsWith(".tmp") &&
                            file.name !in expectedFiles &&
                            file.absolutePath != previousCurrentFilePath
                        ) {
                            file.delete()
                        }
                    }

                    // Preserve exact playback position if the episode she was listening to is still present
                    val matchedChapterIdx = if (previousCurrentFilePath != null) {
                        chapters.indexOfFirst { it.filePath == previousCurrentFilePath }
                    } else {
                        -1
                    }
                    val finalChapterIdx = if (matchedChapterIdx >= 0) matchedChapterIdx else 0
                    val finalPosInChapter = if (matchedChapterIdx >= 0) {
                        existingBook?.positionInChapterMs ?: 0L
                    } else {
                        0L
                    }

                    val displayTitle = feed.customTitle.ifBlank { parsed.title }.ifBlank { "Podcast" }
                    val bookEntity = BookEntity(
                        id = feed.id,
                        title = displayTitle,
                        author = parsed.author,
                        isMultiFile = true,
                        localDirectoryPath = feedDir.absolutePath,
                        coverImagePath = coverFile.takeIf { it.exists() && it.length() > 0L }?.absolutePath,
                        totalDurationMs = totalDurationMs,
                        currentChapterIndex = finalChapterIdx,
                        positionInChapterMs = finalPosInChapter,
                        lastPlayedAt = existingBook?.lastPlayedAt ?: 0L,
                        isFinished = if (matchedChapterIdx >= 0) (existingBook?.isFinished ?: false) else false,
                        driveModifiedTime = System.currentTimeMillis().toString(),
                        addedAt = existingBook?.addedAt ?: System.currentTimeMillis()
                    )

                    bookDao.upsertBookAndChapters(bookEntity, chapters)
                    syncedFeeds++
                } catch (e: Exception) {
                    errors.add("${feed.customTitle.ifBlank { feed.feedUrl }}: ${e.message ?: "error"}")
                }
            }

            val summary = buildString {
                append("$syncedFeeds podcast(s) synced")
                if (downloadedEpisodes > 0) append(", $downloadedEpisodes new episode(s)")
                if (errors.isNotEmpty()) append(" (${errors.size} failed)")
            }
            SyncResult(
                success = errors.isEmpty(),
                booksSynced = syncedFeeds,
                filesDownloaded = downloadedEpisodes,
                booksRemoved = removedCount,
                summary = summary
            )
        }
    }

    private fun fetchText(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "EldeRadio/1.3 (Android Audiobook & Podcast Player)")
            .get()
            .build()
        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("RSS feed returned HTTP ${response.code}")
            }
            return response.body?.string().orEmpty()
        }
    }

    private fun downloadUrlWithResume(
        url: String,
        destinationFile: File,
        expectedSizeBytes: Long,
        onProgress: ((Long, Long) -> Unit)?
    ) {
        destinationFile.parentFile?.mkdirs()
        val tempFile = File(destinationFile.parentFile, "${destinationFile.name}.tmp")
        val existingBytes = if (tempFile.exists()) tempFile.length() else 0L

        val reqBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", "EldeRadio/1.3 (Android Audiobook & Podcast Player)")
            .get()
        if (existingBytes > 0L && (expectedSizeBytes == 0L || existingBytes < expectedSizeBytes)) {
            reqBuilder.header("Range", "bytes=$existingBytes-")
        }

        okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
            if (response.code == 416) {
                tempFile.delete()
                downloadUrlWithResume(url, destinationFile, expectedSizeBytes, onProgress)
                return
            }
            if (!response.isSuccessful) {
                if (response.code in 400..499) tempFile.delete()
                throw IllegalStateException("Episode download failed (HTTP ${response.code})")
            }

            val isResumed = response.code == 206 && existingBytes > 0L
            val baseOffset = if (isResumed) existingBytes else 0L
            val body = response.body ?: throw IllegalStateException("Empty episode body")
            val contentLength = body.contentLength()
            val total = when {
                expectedSizeBytes > 0L -> expectedSizeBytes
                contentLength > 0L -> baseOffset + contentLength
                else -> 0L
            }

            body.byteStream().use { input ->
                FileOutputStream(tempFile, isResumed).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var downloaded = baseOffset
                    var lastReported = downloaded
                    onProgress?.invoke(downloaded, total)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (downloaded - lastReported >= 256 * 1024) {
                            onProgress?.invoke(downloaded, total)
                            lastReported = downloaded
                        }
                    }
                    output.flush()
                    onProgress?.invoke(downloaded, total)
                }
            }
        }

        if (destinationFile.exists()) destinationFile.delete()
        if (!tempFile.renameTo(destinationFile)) {
            tempFile.copyTo(destinationFile, overwrite = true)
            tempFile.delete()
        }
    }

    private fun readAudioDurationMs(file: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun guessAudioExtension(url: String, mimeType: String): String {
        val lowerMime = mimeType.lowercase()
        return when {
            lowerMime.contains("mp4") || lowerMime.contains("m4a") || lowerMime.contains("aac") -> "m4a"
            lowerMime.contains("m4b") -> "m4b"
            url.substringBefore('?').endsWith(".m4a", ignoreCase = true) -> "m4a"
            url.substringBefore('?').endsWith(".m4b", ignoreCase = true) -> "m4b"
            else -> "mp3"
        }
    }

    companion object {
        const val PODCAST_BOOK_PREFIX = "rss_"

        fun feedIdForUrl(url: String): String = "$PODCAST_BOOK_PREFIX${shortHash(url.trim().lowercase())}"

        fun shortHash(input: String): String {
            val bytes = MessageDigest.getInstance("SHA-1").digest(input.toByteArray())
            return bytes.take(8).joinToString("") { "%02x".format(it) }
        }
    }
}
