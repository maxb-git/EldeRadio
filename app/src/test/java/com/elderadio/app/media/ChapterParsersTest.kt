package com.elderadio.app.media

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

class ChapterParsersTest {

    @Test
    fun naturalSort_ordersNumericChaptersCorrectly() {
        val input = listOf(
            "Chapter 10.mp3",
            "Chapter 2.mp3",
            "Chapter 1.mp3",
            "Chapter 20.mp3",
            "Chapter 3.mp3"
        )
        val sorted = input.sortedWith(NaturalSortComparator)
        assertEquals(
            listOf("Chapter 1.mp3", "Chapter 2.mp3", "Chapter 3.mp3", "Chapter 10.mp3", "Chapter 20.mp3"),
            sorted
        )
    }

    @Test
    fun mp4NeroChplParser_extractsChapters() {
        // Build synthetic MP4 file: moov -> udta -> chpl (v1)
        val chplPayload = ByteArrayOutputStream().apply {
            write(1) // version 1
            write(byteArrayOf(0, 0, 0)) // flags
            write(0) // reserved
            write(intToBe(2)) // 2 chapters

            // Chapter 1 at 0 ms
            write(longToBe(0L))
            val t1 = "Prologue".toByteArray(StandardCharsets.UTF_8)
            write(t1.size)
            write(t1)

            // Chapter 2 at 90,000 ms (90_000 * 10_000 = 900_000_000 in 100ns units)
            write(longToBe(90_000L * 10_000L))
            val t2 = "The Arrival".toByteArray(StandardCharsets.UTF_8)
            write(t2.size)
            write(t2)
        }.toByteArray()

        val chplBox = wrapBox("chpl", chplPayload)
        val udtaBox = wrapBox("udta", chplBox)
        val moovBox = wrapBox("moov", udtaBox)

        val tempFile = File.createTempFile("test_book", ".m4b")
        try {
            tempFile.writeBytes(moovBox)
            val chapters = Mp4ChapterParser.parseChapters(tempFile)
            assertEquals(2, chapters.size)
            assertEquals("Prologue", chapters[0].title)
            assertEquals(0L, chapters[0].startMs)
            assertEquals("The Arrival", chapters[1].title)
            assertEquals(90_000L, chapters[1].startMs)
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun mp3Id3ChapParser_extractsChapters() {
        // Build synthetic ID3v2.3 tag with two CHAP frames containing TIT2 subframes
        val chap1 = buildId3v23ChapFrame("ch1", 0, 60_000, "Opening")
        val chap2 = buildId3v23ChapFrame("ch2", 60_000, 180_000, "Chapter Two")
        val tagBody = chap1 + chap2

        val header = ByteArrayOutputStream().apply {
            write("ID3".toByteArray(StandardCharsets.ISO_8859_1))
            write(3) // major v2.3
            write(0) // minor
            write(0) // flags
            write(toSynchsafe(tagBody.size))
        }.toByteArray()

        val tempFile = File.createTempFile("test_book", ".mp3")
        try {
            tempFile.writeBytes(header + tagBody)
            val chapters = Mp3ChapterParser.parseChapters(tempFile)
            assertEquals(2, chapters.size)
            assertEquals("Opening", chapters[0].title)
            assertEquals(0L, chapters[0].startMs)
            assertEquals(60_000L, chapters[0].endMs)
            assertEquals("Chapter Two", chapters[1].title)
            assertEquals(60_000L, chapters[1].startMs)
            assertEquals(180_000L, chapters[1].endMs)
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun timestampChapterParser_extractsPodcastShowNoteChapters() {
        val showNotes = """
            Episode summary here.
            00:00 Intro & overview
            (05:30) Zone 2 cardio basics
            [1:02:15] - VO2 max intervals
        """.trimIndent()

        val chapters = TimestampChapterParser.parseFromText(showNotes)
        assertEquals(3, chapters.size)
        assertEquals("Intro & overview", chapters[0].title)
        assertEquals(0L, chapters[0].startMs)
        assertEquals("Zone 2 cardio basics", chapters[1].title)
        assertEquals((5 * 60 + 30) * 1000L, chapters[1].startMs)
        assertEquals("VO2 max intervals", chapters[2].title)
        assertEquals((3600 + 2 * 60 + 15) * 1000L, chapters[2].startMs)
    }

    @Test
    fun mp3CommFrameFallback_extractsTimestampChaptersWhenNoChapFrames() {
        val commentText = "00:00 Start\n10:00 Main Discussion\n25:30 Closing"
        val commPayload = byteArrayOf(3) + // UTF-8
            "eng".toByteArray(StandardCharsets.ISO_8859_1) +
            byteArrayOf(0) + // empty short description
            commentText.toByteArray(StandardCharsets.UTF_8)
        val commFrame = "COMM".toByteArray(StandardCharsets.ISO_8859_1) +
            intToBe(commPayload.size) + byteArrayOf(0, 0) + commPayload

        val header = ByteArrayOutputStream().apply {
            write("ID3".toByteArray(StandardCharsets.ISO_8859_1))
            write(3)
            write(0)
            write(0)
            write(toSynchsafe(commFrame.size))
        }.toByteArray()

        val tempFile = File.createTempFile("test_podcast", ".mp3")
        try {
            tempFile.writeBytes(header + commFrame)
            val chapters = Mp3ChapterParser.parseChapters(tempFile)
            assertEquals(3, chapters.size)
            assertEquals("Start", chapters[0].title)
            assertEquals(0L, chapters[0].startMs)
            assertEquals("Main Discussion", chapters[1].title)
            assertEquals(600_000L, chapters[1].startMs)
            assertEquals("Closing", chapters[2].title)
            assertEquals(1_530_000L, chapters[2].startMs)
        } finally {
            tempFile.delete()
        }
    }

    private fun buildId3v23ChapFrame(id: String, startMs: Int, endMs: Int, title: String): ByteArray {
        val titleBytes = title.toByteArray(StandardCharsets.UTF_8)
        val tit2Payload = byteArrayOf(3) + titleBytes // encoding 3 = UTF-8
        val tit2Frame = "TIT2".toByteArray(StandardCharsets.ISO_8859_1) +
            intToBe(tit2Payload.size) + byteArrayOf(0, 0) + tit2Payload

        val chapPayload = id.toByteArray(StandardCharsets.ISO_8859_1) + byteArrayOf(0) +
            intToBe(startMs) + intToBe(endMs) + intToBe(-1) + intToBe(-1) + tit2Frame

        return "CHAP".toByteArray(StandardCharsets.ISO_8859_1) +
            intToBe(chapPayload.size) + byteArrayOf(0, 0) + chapPayload
    }

    private fun wrapBox(type: String, payload: ByteArray): ByteArray {
        return intToBe(8 + payload.size) + type.toByteArray(StandardCharsets.ISO_8859_1) + payload
    }

    private fun intToBe(v: Int): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(v).array()

    private fun longToBe(v: Long): ByteArray =
        ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putLong(v).array()

    private fun toSynchsafe(size: Int): ByteArray = byteArrayOf(
        ((size shr 21) and 0x7F).toByte(),
        ((size shr 14) and 0x7F).toByte(),
        ((size shr 7) and 0x7F).toByte(),
        (size and 0x7F).toByte()
    )
}
