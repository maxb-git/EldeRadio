package com.elderadio.app.media

import android.media.MediaMetadataRetriever
import com.elderadio.app.data.BookEntity
import com.elderadio.app.data.ChapterEntity
import java.io.File

object AudioMetadataExtractor {

    val SUPPORTED_AUDIO_EXTENSIONS = setOf("mp3", "m4a", "m4b")
    val SUPPORTED_IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")

    fun isAudioFile(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in SUPPORTED_AUDIO_EXTENSIONS
    }

    fun isImageFile(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in SUPPORTED_IMAGE_EXTENSIONS
    }

    /**
     * Builds a BookEntity + ChapterEntity list for a single-file audiobook (.m4b, .m4a, .mp3).
     * Preserves existing playback progress if [existingBook] is provided.
     */
    fun extractSingleFileBook(
        bookId: String,
        audioFile: File,
        bookDirectory: File,
        driveModifiedTime: String,
        existingBook: BookEntity?
    ): Pair<BookEntity, List<ChapterEntity>> {
        val meta = readBasicMetadata(audioFile)
        val durationMs = meta.durationMs.coerceAtLeast(0L)
        val title = meta.album.ifBlank { meta.title }.ifBlank { cleanDisplayName(audioFile.nameWithoutExtension) }
        val author = meta.author

        val coverPath = saveEmbeddedArtIfNeeded(audioFile, bookDirectory)
            ?: findCoverImageInDir(bookDirectory)

        val ext = audioFile.extension.lowercase()
        val rawChapters = when (ext) {
            "m4b", "m4a" -> Mp4ChapterParser.parseChapters(audioFile)
            "mp3" -> Mp3ChapterParser.parseChapters(audioFile)
            else -> emptyList()
        }

        val chapters = if (rawChapters.isNotEmpty()) {
            rawChapters.mapIndexed { idx, parsed ->
                val nextStart = rawChapters.getOrNull(idx + 1)?.startMs ?: durationMs
                val endMs = (parsed.endMs ?: nextStart).coerceAtLeast(parsed.startMs)
                val chapterDuration = (endMs - parsed.startMs).coerceAtLeast(0L)
                ChapterEntity(
                    bookId = bookId,
                    chapterIndex = idx,
                    title = parsed.title,
                    filePath = audioFile.absolutePath,
                    startMs = parsed.startMs,
                    durationMs = chapterDuration
                )
            }
        } else {
            listOf(
                ChapterEntity(
                    bookId = bookId,
                    chapterIndex = 0,
                    title = title,
                    filePath = audioFile.absolutePath,
                    startMs = 0L,
                    durationMs = durationMs
                )
            )
        }

        val safeChapterIdx = (existingBook?.currentChapterIndex ?: 0).coerceIn(0, (chapters.size - 1).coerceAtLeast(0))
        val book = BookEntity(
            id = bookId,
            title = title,
            author = author,
            isMultiFile = false,
            localDirectoryPath = bookDirectory.absolutePath,
            coverImagePath = coverPath,
            totalDurationMs = durationMs,
            currentChapterIndex = safeChapterIdx,
            positionInChapterMs = existingBook?.positionInChapterMs ?: 0L,
            lastPlayedAt = existingBook?.lastPlayedAt ?: 0L,
            isFinished = existingBook?.isFinished ?: false,
            driveModifiedTime = driveModifiedTime,
            addedAt = existingBook?.addedAt ?: System.currentTimeMillis()
        )
        return book to chapters
    }

    /**
     * Builds a BookEntity + ChapterEntity list for a multi-file audiobook folder.
     */
    fun extractFolderBook(
        bookId: String,
        folderDisplayName: String,
        audioFiles: List<File>,
        bookDirectory: File,
        driveModifiedTime: String,
        existingBook: BookEntity?
    ): Pair<BookEntity, List<ChapterEntity>> {
        val sortedFiles = audioFiles.sortedWith(compareBy(NaturalSortComparator) { it.name })
        if (sortedFiles.size == 1) {
            // Single audio file inside a folder: parse embedded chapters, use folder name/cover if better
            val (singleBook, singleChapters) = extractSingleFileBook(
                bookId = bookId,
                audioFile = sortedFiles.first(),
                bookDirectory = bookDirectory,
                driveModifiedTime = driveModifiedTime,
                existingBook = existingBook
            )
            val folderCover = findCoverImageInDir(bookDirectory) ?: singleBook.coverImagePath
            return singleBook.copy(
                title = cleanDisplayName(folderDisplayName).ifBlank { singleBook.title },
                coverImagePath = folderCover
            ) to singleChapters
        }

        var firstAuthor = ""
        var totalDurationMs = 0L
        val chapters = sortedFiles.mapIndexed { idx, file ->
            val meta = readBasicMetadata(file)
            if (firstAuthor.isBlank() && meta.author.isNotBlank()) {
                firstAuthor = meta.author
            }
            val dur = meta.durationMs.coerceAtLeast(0L)
            totalDurationMs += dur
            val chapterTitle = meta.title.ifBlank { cleanDisplayName(file.nameWithoutExtension) }
                .ifBlank { "Chapter ${idx + 1}" }
            ChapterEntity(
                bookId = bookId,
                chapterIndex = idx,
                title = chapterTitle,
                filePath = file.absolutePath,
                startMs = 0L,
                durationMs = dur
            )
        }

        val coverPath = findCoverImageInDir(bookDirectory)
            ?: sortedFiles.firstOrNull()?.let { saveEmbeddedArtIfNeeded(it, bookDirectory) }

        val safeChapterIdx = (existingBook?.currentChapterIndex ?: 0).coerceIn(0, (chapters.size - 1).coerceAtLeast(0))
        val book = BookEntity(
            id = bookId,
            title = cleanDisplayName(folderDisplayName),
            author = firstAuthor,
            isMultiFile = true,
            localDirectoryPath = bookDirectory.absolutePath,
            coverImagePath = coverPath,
            totalDurationMs = totalDurationMs,
            currentChapterIndex = safeChapterIdx,
            positionInChapterMs = existingBook?.positionInChapterMs ?: 0L,
            lastPlayedAt = existingBook?.lastPlayedAt ?: 0L,
            isFinished = existingBook?.isFinished ?: false,
            driveModifiedTime = driveModifiedTime,
            addedAt = existingBook?.addedAt ?: System.currentTimeMillis()
        )
        return book to chapters
    }

    private data class BasicAudioMeta(
        val title: String = "",
        val album: String = "",
        val author: String = "",
        val durationMs: Long = 0L
    )

    private fun readBasicMetadata(file: File): BasicAudioMeta {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty().trim()
            val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty().trim()
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_AUTHOR)
                ?: ""
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            BasicAudioMeta(title = title, album = album, author = artist.trim(), durationMs = duration)
        } catch (_: Exception) {
            BasicAudioMeta()
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun saveEmbeddedArtIfNeeded(audioFile: File, bookDirectory: File): String? {
        val existingCover = File(bookDirectory, "_embedded_cover.jpg")
        if (existingCover.exists() && existingCover.length() > 0) return existingCover.absolutePath

        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(audioFile.absolutePath)
            val pic = retriever.embeddedPicture ?: return null
            if (pic.isEmpty()) return null
            bookDirectory.mkdirs()
            existingCover.writeBytes(pic)
            existingCover.absolutePath
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun findCoverImageInDir(dir: File): String? {
        val images = dir.listFiles()?.filter { it.isFile && isImageFile(it.name) && !it.name.startsWith("_") }
            ?: return null
        if (images.isEmpty()) return null
        return (images.firstOrNull { it.nameWithoutExtension.equals("cover", ignoreCase = true) }
            ?: images.firstOrNull { it.nameWithoutExtension.equals("folder", ignoreCase = true) }
            ?: images.first()).absolutePath
    }

    fun cleanDisplayName(raw: String): String {
        return raw.replace('_', ' ').replace(Regex("\\s+"), " ").trim()
    }
}
