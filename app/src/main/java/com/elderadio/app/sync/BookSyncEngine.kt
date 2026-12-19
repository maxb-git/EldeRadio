package com.elderadio.app.sync

import android.content.Context
import com.elderadio.app.data.BookDao
import com.elderadio.app.data.SettingsRepository
import com.elderadio.app.data.SyncedFileEntity
import com.elderadio.app.media.AudioMetadataExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

data class SyncProgress(
    val isSyncing: Boolean = false,
    val statusMessage: String = "",
    val filesCompleted: Int = 0,
    val filesTotal: Int = 0,
    val currentFilePercent: Int = -1
)

data class SyncResult(
    val success: Boolean,
    val booksSynced: Int = 0,
    val filesDownloaded: Int = 0,
    val booksRemoved: Int = 0,
    val summary: String
)

/**
 * Pure diffing helper for deciding whether a remote Drive file needs downloading
 * and which local books should be removed.
 */
object SyncDiffPlanner {
    fun needsDownload(
        remote: DriveFileItem,
        existingSynced: SyncedFileEntity?,
        localFileExists: Boolean
    ): Boolean {
        if (existingSynced == null || !localFileExists) return true
        val remoteMd5 = remote.md5Checksum.orEmpty()
        if (remoteMd5.isNotBlank() && existingSynced.md5Checksum.isNotBlank()) {
            return !remoteMd5.equals(existingSynced.md5Checksum, ignoreCase = true)
        }
        return existingSynced.sizeBytes != remote.sizeBytes ||
            existingSynced.modifiedTime != remote.modifiedTime
    }

    fun findBooksToRemove(
        localBookIds: Set<String>,
        remoteBookIds: Set<String>,
        activePlayingBookId: String?
    ): Set<String> {
        return localBookIds.filter { localId ->
            !localId.startsWith(PodcastSyncEngine.PODCAST_BOOK_PREFIX) &&
                localId !in remoteBookIds &&
                localId != activePlayingBookId
        }.toSet()
    }

    fun sanitizeFileName(raw: String): String {
        val cleaned = raw.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()
        return cleaned.ifBlank { "file" }
    }
}

class BookSyncEngine(
    private val context: Context,
    private val bookDao: BookDao,
    private val settingsRepository: SettingsRepository,
    private val driveClient: GoogleDriveClient = GoogleDriveClient()
) {
    private val syncMutex = Mutex()

    private val _progress = MutableStateFlow(SyncProgress())
    val progress: StateFlow<SyncProgress> = _progress.asStateFlow()

    fun updateExternalProgress(progress: SyncProgress) {
        _progress.value = progress
    }

    private val booksRootDir: File
        get() = File(context.filesDir, "books").apply { mkdirs() }

    suspend fun syncNow(activePlayingBookId: String? = null): SyncResult = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            val settings = settingsRepository.getSettings()
            if (!settings.isDriveConfigured) {
                val msg = "Google Drive Folder ID or API Key not set yet."
                return@withContext SyncResult(success = false, summary = msg)
            }

            _progress.value = SyncProgress(
                isSyncing = true,
                statusMessage = "Checking Google Drive for audiobooks..."
            )

            try {
                val rootItems = driveClient.listChildren(settings.driveFolderId, settings.driveApiKey)
                val syncedFilesById = bookDao.getAllSyncedFiles().associateBy { it.driveFileId }
                val remoteBookIds = mutableSetOf<String>()

                // Discover all books: top-level audio files + top-level subfolders
                val topAudioFiles = rootItems.filter { !it.isFolder && AudioMetadataExtractor.isAudioFile(it.name) }
                val topFolders = rootItems.filter { it.isFolder && !it.name.startsWith("_") }

                data class PendingBook(
                    val bookId: String,
                    val displayName: String,
                    val isFolder: Boolean,
                    val modifiedTime: String,
                    val files: List<DriveFileItem>
                )

                val pendingBooks = mutableListOf<PendingBook>()
                for (audio in topAudioFiles) {
                    remoteBookIds.add(audio.id)
                    pendingBooks.add(
                        PendingBook(
                            bookId = audio.id,
                            displayName = audio.name.substringBeforeLast('.'),
                            isFolder = false,
                            modifiedTime = audio.modifiedTime,
                            files = listOf(audio)
                        )
                    )
                }

                for (folder in topFolders) {
                    _progress.value = _progress.value.copy(statusMessage = "Checking folder: ${folder.name}")
                    val children = driveClient.listChildren(folder.id, settings.driveApiKey)
                    val relevant = children.filter {
                        !it.isFolder && (AudioMetadataExtractor.isAudioFile(it.name) || AudioMetadataExtractor.isImageFile(it.name))
                    }
                    val hasAudio = relevant.any { AudioMetadataExtractor.isAudioFile(it.name) }
                    if (hasAudio) {
                        remoteBookIds.add(folder.id)
                        pendingBooks.add(
                            PendingBook(
                                bookId = folder.id,
                                displayName = folder.name,
                                isFolder = true,
                                modifiedTime = folder.modifiedTime,
                                files = relevant
                            )
                        )
                    }
                }

                // Count files that actually need downloading
                val filesNeedingDownload = pendingBooks.sumOf { pb ->
                    val bookDir = File(booksRootDir, pb.bookId)
                    pb.files.count { item ->
                        val localFile = File(bookDir, SyncDiffPlanner.sanitizeFileName(item.name))
                        SyncDiffPlanner.needsDownload(item, syncedFilesById[item.id], localFile.exists())
                    }
                }

                var downloadedCount = 0
                var syncedBookCount = 0

                for (pb in pendingBooks) {
                    val bookDir = File(booksRootDir, pb.bookId).apply { mkdirs() }
                    var bookChanged = false
                    val expectedFileIds = pb.files.map { it.id }.toSet()

                    for (item in pb.files) {
                        val safeName = SyncDiffPlanner.sanitizeFileName(item.name)
                        val destFile = File(bookDir, safeName)
                        val existingRecord = syncedFilesById[item.id]
                        if (SyncDiffPlanner.needsDownload(item, existingRecord, destFile.exists())) {
                            _progress.value = SyncProgress(
                                isSyncing = true,
                                statusMessage = "Downloading ${item.name}...",
                                filesCompleted = downloadedCount,
                                filesTotal = filesNeedingDownload,
                                currentFilePercent = 0
                            )
                            downloadWithRetries(
                                fileId = item.id,
                                apiKey = settings.driveApiKey,
                                destinationFile = destFile,
                                expectedSizeBytes = item.sizeBytes,
                                displayName = item.name,
                                filesCompleted = downloadedCount,
                                filesTotal = filesNeedingDownload
                            )
                            bookDao.upsertSyncedFile(
                                SyncedFileEntity(
                                    driveFileId = item.id,
                                    bookId = pb.bookId,
                                    fileName = safeName,
                                    localPath = destFile.absolutePath,
                                    md5Checksum = item.md5Checksum.orEmpty(),
                                    sizeBytes = destFile.length(),
                                    modifiedTime = item.modifiedTime
                                )
                            )
                            downloadedCount++
                            bookChanged = true
                        }
                    }

                    // Remove any old files inside this book folder that were deleted from Drive
                    val previousBookFiles = bookDao.getSyncedFilesForBook(pb.bookId)
                    for (old in previousBookFiles) {
                        if (old.driveFileId !in expectedFileIds) {
                            File(old.localPath).delete()
                            bookDao.deleteSyncedFile(old.driveFileId)
                            bookChanged = true
                        }
                    }

                    val existingBook = bookDao.getBook(pb.bookId)
                    val existingChapters = bookDao.getBookWithChapters(pb.bookId)?.chapters.orEmpty()
                    if (bookChanged || existingBook == null || existingChapters.isEmpty()) {
                        _progress.value = _progress.value.copy(statusMessage = "Indexing ${pb.displayName}...")
                        val localAudioFiles = pb.files
                            .filter { AudioMetadataExtractor.isAudioFile(it.name) }
                            .map { File(bookDir, SyncDiffPlanner.sanitizeFileName(it.name)) }
                            .filter { it.exists() }

                        if (localAudioFiles.isNotEmpty()) {
                            val (bookEntity, chapterEntities) = if (!pb.isFolder && localAudioFiles.size == 1) {
                                AudioMetadataExtractor.extractSingleFileBook(
                                    bookId = pb.bookId,
                                    audioFile = localAudioFiles.first(),
                                    bookDirectory = bookDir,
                                    driveModifiedTime = pb.modifiedTime,
                                    existingBook = existingBook
                                )
                            } else {
                                AudioMetadataExtractor.extractFolderBook(
                                    bookId = pb.bookId,
                                    folderDisplayName = pb.displayName,
                                    audioFiles = localAudioFiles,
                                    bookDirectory = bookDir,
                                    driveModifiedTime = pb.modifiedTime,
                                    existingBook = existingBook
                                )
                            }
                            bookDao.upsertBookAndChapters(bookEntity, chapterEntities)
                        }
                    }
                    syncedBookCount++
                }

                // Optionally remove books deleted from Google Drive
                var removedCount = 0
                if (settings.deleteRemovedBooks) {
                    val localBooks = bookDao.getAllBooks()
                    val toRemove = SyncDiffPlanner.findBooksToRemove(
                        localBookIds = localBooks.map { it.id }.toSet(),
                        remoteBookIds = remoteBookIds,
                        activePlayingBookId = activePlayingBookId
                    )
                    for (removeId in toRemove) {
                        val book = localBooks.firstOrNull { it.id == removeId }
                        if (book != null) {
                            File(book.localDirectoryPath).deleteRecursively()
                        }
                        bookDao.deleteSyncedFilesForBook(removeId)
                        bookDao.deleteBookById(removeId)
                        removedCount++
                    }
                }

                val summary = buildString {
                    append("$syncedBookCount book(s) in library")
                    if (downloadedCount > 0) append(", downloaded $downloadedCount new file(s)")
                    if (removedCount > 0) append(", removed $removedCount old book(s)")
                    if (downloadedCount == 0 && removedCount == 0) append(" — already up to date")
                }

                settingsRepository.recordSyncResult(System.currentTimeMillis(), summary)
                settingsRepository.setLastIndexedParserVersion(SettingsRepository.CURRENT_CHAPTER_PARSER_VERSION)
                SyncResult(
                    success = true,
                    booksSynced = syncedBookCount,
                    filesDownloaded = downloadedCount,
                    booksRemoved = removedCount,
                    summary = summary
                )
            } catch (e: Exception) {
                val msg = e.message ?: "Sync failed unexpectedly"
                settingsRepository.recordSyncResult(System.currentTimeMillis(), "Error: $msg")
                SyncResult(success = false, summary = msg)
            } finally {
                _progress.value = SyncProgress(isSyncing = false)
            }
        }
    }

    private suspend fun downloadWithRetries(
        fileId: String,
        apiKey: String,
        destinationFile: File,
        expectedSizeBytes: Long,
        displayName: String,
        filesCompleted: Int,
        filesTotal: Int
    ) {
        var attempt = 0
        val maxAttempts = 3
        while (true) {
            attempt++
            try {
                driveClient.downloadFile(
                    fileId = fileId,
                    apiKey = apiKey,
                    destinationFile = destinationFile,
                    expectedSizeBytes = expectedSizeBytes,
                    onProgress = { downloaded, total ->
                        val pct = if (total > 0L) {
                            ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                        } else {
                            -1
                        }
                        val statusText = if (pct >= 0) {
                            "Downloading $displayName ($pct%)"
                        } else {
                            "Downloading $displayName..."
                        }
                        _progress.value = SyncProgress(
                            isSyncing = true,
                            statusMessage = statusText,
                            filesCompleted = filesCompleted,
                            filesTotal = filesTotal,
                            currentFilePercent = pct
                        )
                    }
                )
                return
            } catch (e: DriveApiException) {
                throw e
            } catch (e: Exception) {
                if (attempt >= maxAttempts) throw e
                _progress.value = SyncProgress(
                    isSyncing = true,
                    statusMessage = "Connection interrupted — resuming $displayName...",
                    filesCompleted = filesCompleted,
                    filesTotal = filesTotal,
                    currentFilePercent = _progress.value.currentFilePercent
                )
                delay(attempt * 2_000L)
            }
        }
    }

    /**
     * Re-parses chapters and metadata for all already-downloaded books without
     * re-downloading anything from Google Drive, preserving exact playback positions.
     */
    suspend fun rescanLocalBooks(): Int = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            val allBooks = bookDao.getAllBooks().filterNot { it.id.startsWith(PodcastSyncEngine.PODCAST_BOOK_PREFIX) }
            var rescanned = 0
            for (existing in allBooks) {
                val bookDir = File(existing.localDirectoryPath)
                if (!bookDir.exists() || !bookDir.isDirectory) continue
                val audioFiles = bookDir.listFiles()
                    ?.filter { it.isFile && AudioMetadataExtractor.isAudioFile(it.name) }
                    .orEmpty()
                if (audioFiles.isEmpty()) continue

                val existingWithChapters = bookDao.getBookWithChapters(existing.id)
                val previousOverallMs = existingWithChapters?.overallPositionMs() ?: existing.positionInChapterMs

                val (updatedBook, updatedChapters) = if (!existing.isMultiFile && audioFiles.size == 1) {
                    AudioMetadataExtractor.extractSingleFileBook(
                        bookId = existing.id,
                        audioFile = audioFiles.first(),
                        bookDirectory = bookDir,
                        driveModifiedTime = existing.driveModifiedTime,
                        existingBook = existing
                    )
                } else {
                    AudioMetadataExtractor.extractFolderBook(
                        bookId = existing.id,
                        folderDisplayName = existing.title,
                        audioFiles = audioFiles,
                        bookDirectory = bookDir,
                        driveModifiedTime = existing.driveModifiedTime,
                        existingBook = existing
                    )
                }

                // Remap previous absolute position to the newly parsed chapter list
                val remappedBook = if (!updatedBook.isMultiFile && updatedChapters.isNotEmpty()) {
                    val newIdx = updatedChapters.indexOfLast { it.startMs <= previousOverallMs }.coerceAtLeast(0)
                    val relPos = (previousOverallMs - updatedChapters[newIdx].startMs).coerceAtLeast(0L)
                    updatedBook.copy(currentChapterIndex = newIdx, positionInChapterMs = relPos)
                } else {
                    updatedBook
                }

                bookDao.upsertBookAndChapters(remappedBook, updatedChapters)
                rescanned++
            }
            settingsRepository.setLastIndexedParserVersion(SettingsRepository.CURRENT_CHAPTER_PARSER_VERSION)
            rescanned
        }
    }
}
