package com.elderadio.app.media

import com.elderadio.app.data.ChapterEntity

data class BookPositionTarget(
    val chapterIndex: Int,
    val positionInChapterMs: Long,
    val overallPositionMs: Long,
    val chapterTitle: String
)

data class SavedSpot(
    val bookId: String,
    val chapterIndex: Int,
    val chapterTitle: String,
    val positionInChapterMs: Long,
    val overallPositionMs: Long
)

/**
 * Pure helper for converting between whole-book timestamps (0..totalDurationMs)
 * and chapter-relative positions for both single-file (.m4b/.mp3) and multi-file books.
 */
object BookProgressLocator {

    fun effectiveTotalDurationMs(chapters: List<ChapterEntity>, storedBookDurationMs: Long): Long {
        if (storedBookDurationMs > 0L) return storedBookDurationMs
        if (chapters.isEmpty()) return 0L
        val last = chapters.last()
        val singleFileSpan = last.startMs + last.durationMs
        val sumDurations = chapters.sumOf { it.durationMs.coerceAtLeast(0L) }
        return maxOf(singleFileSpan, sumDurations)
    }

    fun computeOverallPositionMs(
        chapters: List<ChapterEntity>,
        isMultiFile: Boolean,
        chapterIndex: Int,
        positionInChapterMs: Long
    ): Long {
        if (chapters.isEmpty()) return positionInChapterMs.coerceAtLeast(0L)
        val safeIdx = chapterIndex.coerceIn(0, chapters.lastIndex)
        return if (!isMultiFile) {
            (chapters[safeIdx].startMs + positionInChapterMs).coerceAtLeast(0L)
        } else {
            val prior = chapters.take(safeIdx).sumOf { it.durationMs.coerceAtLeast(0L) }
            (prior + positionInChapterMs).coerceAtLeast(0L)
        }
    }

    fun resolveOverallPosition(
        chapters: List<ChapterEntity>,
        isMultiFile: Boolean,
        storedBookDurationMs: Long,
        targetOverallMs: Long
    ): BookPositionTarget {
        if (chapters.isEmpty()) {
            return BookPositionTarget(0, 0L, 0L, "")
        }
        val total = effectiveTotalDurationMs(chapters, storedBookDurationMs)
        val clamped = if (total > 0L) targetOverallMs.coerceIn(0L, total) else targetOverallMs.coerceAtLeast(0L)

        if (!isMultiFile) {
            val idx = chapters.indexOfLast { it.startMs <= clamped }.coerceAtLeast(0)
            val ch = chapters[idx]
            val posInCh = (clamped - ch.startMs).coerceAtLeast(0L)
            return BookPositionTarget(
                chapterIndex = idx,
                positionInChapterMs = posInCh,
                overallPositionMs = clamped,
                chapterTitle = ch.title
            )
        }

        var accumulated = 0L
        for (idx in chapters.indices) {
            val ch = chapters[idx]
            val dur = ch.durationMs.coerceAtLeast(0L)
            if (clamped < accumulated + dur || idx == chapters.lastIndex) {
                val posInCh = (clamped - accumulated).coerceIn(0L, dur.coerceAtLeast(0L))
                return BookPositionTarget(
                    chapterIndex = idx,
                    positionInChapterMs = posInCh,
                    overallPositionMs = clamped,
                    chapterTitle = ch.title
                )
            }
            accumulated += dur
        }
        val last = chapters.last()
        return BookPositionTarget(chapters.lastIndex, last.durationMs, total, last.title)
    }
}
