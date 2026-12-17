package com.elderadio.app.media

import com.elderadio.app.data.ChapterEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class BookProgressLocatorTest {

    @Test
    fun singleFileBook_resolve50Percent_landsInCorrectChapter() {
        val chapters = listOf(
            ChapterEntity(bookId = "b1", chapterIndex = 0, title = "Part 1", filePath = "/a.m4b", startMs = 0L, durationMs = 300_000L),
            ChapterEntity(bookId = "b1", chapterIndex = 1, title = "Part 2", filePath = "/a.m4b", startMs = 300_000L, durationMs = 300_000L),
            ChapterEntity(bookId = "b1", chapterIndex = 2, title = "Part 3", filePath = "/a.m4b", startMs = 600_000L, durationMs = 400_000L)
        )
        // 50% of 1,000,000 ms = 500,000 ms -> Chapter 1 (Part 2) at 200,000 ms
        val target = BookProgressLocator.resolveOverallPosition(
            chapters = chapters,
            isMultiFile = false,
            storedBookDurationMs = 1_000_000L,
            targetOverallMs = 500_000L
        )
        assertEquals(1, target.chapterIndex)
        assertEquals(200_000L, target.positionInChapterMs)
        assertEquals(500_000L, target.overallPositionMs)
        assertEquals("Part 2", target.chapterTitle)

        // Round-trip back to overall ms
        val overall = BookProgressLocator.computeOverallPositionMs(
            chapters = chapters,
            isMultiFile = false,
            chapterIndex = target.chapterIndex,
            positionInChapterMs = target.positionInChapterMs
        )
        assertEquals(500_000L, overall)
    }

    @Test
    fun multiFileBook_resolve50Percent_landsInCorrectChapter() {
        val chapters = listOf(
            ChapterEntity(bookId = "b2", chapterIndex = 0, title = "Ch 1", filePath = "/1.mp3", startMs = 0L, durationMs = 200_000L),
            ChapterEntity(bookId = "b2", chapterIndex = 1, title = "Ch 2", filePath = "/2.mp3", startMs = 0L, durationMs = 200_000L),
            ChapterEntity(bookId = "b2", chapterIndex = 2, title = "Ch 3", filePath = "/3.mp3", startMs = 0L, durationMs = 600_000L)
        )
        // 50% of 1,000,000 ms = 500,000 ms -> Chapter 2 (Ch 3) at 100,000 ms
        val target = BookProgressLocator.resolveOverallPosition(
            chapters = chapters,
            isMultiFile = true,
            storedBookDurationMs = 1_000_000L,
            targetOverallMs = 500_000L
        )
        assertEquals(2, target.chapterIndex)
        assertEquals(100_000L, target.positionInChapterMs)
        assertEquals(500_000L, target.overallPositionMs)
        assertEquals("Ch 3", target.chapterTitle)

        val overall = BookProgressLocator.computeOverallPositionMs(
            chapters = chapters,
            isMultiFile = true,
            chapterIndex = target.chapterIndex,
            positionInChapterMs = target.positionInChapterMs
        )
        assertEquals(500_000L, overall)
    }
}
