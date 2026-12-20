package com.elderadio.app.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(tableName = "books")
data class BookEntity(
    @PrimaryKey
    val id: String,
    val title: String,
    val author: String = "",
    val isMultiFile: Boolean = false,
    val localDirectoryPath: String,
    val coverImagePath: String? = null,
    val totalDurationMs: Long = 0L,
    val currentChapterIndex: Int = 0,
    /** Playback position relative to the start of [currentChapterIndex]. */
    val positionInChapterMs: Long = 0L,
    val lastPlayedAt: Long = 0L,
    val isFinished: Boolean = false,
    val driveModifiedTime: String = "",
    val addedAt: Long = System.currentTimeMillis()
) {
    val isPodcast: Boolean
        get() = id.startsWith("rss_")
}

@Entity(
    tableName = "chapters",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["bookId"])]
)
data class ChapterEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val bookId: String,
    val chapterIndex: Int,
    val title: String,
    val filePath: String,
    /** Start offset in ms within [filePath]. Always 0 for multi-file chapter books. */
    val startMs: Long = 0L,
    val durationMs: Long = 0L
)

@Entity(
    tableName = "synced_files",
    indices = [Index(value = ["bookId"])]
)
data class SyncedFileEntity(
    @PrimaryKey
    val driveFileId: String,
    val bookId: String,
    val fileName: String,
    val localPath: String,
    val md5Checksum: String = "",
    val sizeBytes: Long = 0L,
    val modifiedTime: String = ""
)

data class BookWithChapters(
    @Embedded val book: BookEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "bookId"
    )
    val chapters: List<ChapterEntity>
) {
    val sortedChapters: List<ChapterEntity>
        get() = chapters.sortedBy { it.chapterIndex }

    val currentChapter: ChapterEntity?
        get() = sortedChapters.getOrNull(book.currentChapterIndex) ?: sortedChapters.firstOrNull()

    fun overallPositionMs(): Long {
        val list = sortedChapters
        if (list.isEmpty()) return 0L
        val idx = book.currentChapterIndex.coerceIn(0, list.lastIndex)
        return if (!book.isMultiFile) {
            (list[idx].startMs + book.positionInChapterMs).coerceIn(0L, book.totalDurationMs.coerceAtLeast(1L))
        } else {
            val priorMs = list.take(idx).sumOf { it.durationMs.coerceAtLeast(0L) }
            (priorMs + book.positionInChapterMs).coerceIn(0L, book.totalDurationMs.coerceAtLeast(1L))
        }
    }

    fun progressFraction(): Float {
        if (book.isFinished) return 1f
        val total = book.totalDurationMs
        if (total <= 0L) return 0f
        return (overallPositionMs().toFloat() / total.toFloat()).coerceIn(0f, 1f)
    }
}
