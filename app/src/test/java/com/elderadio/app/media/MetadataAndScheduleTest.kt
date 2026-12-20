package com.elderadio.app.media

import com.elderadio.app.sync.DailySyncSchedule
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.time.LocalDateTime

class MetadataAndScheduleTest {

    @Test
    fun singleFileTitle_prefersBookTitleOverSeriesAlbum() {
        val title = AudioMetadataExtractor.chooseSingleFileTitle(
            metaTitle = "HP2 - The Chamber of Secrets",
            metaAlbum = "Harry Potter (Stephen Fry)",
            fileNameWithoutExt = "harry-potter-and-the-chamber-of-secrets-book-2"
        )
        assertEquals("HP2 - The Chamber of Secrets", title)
    }

    @Test
    fun singleFileTitle_fallsBackToAlbumWhenTitleIsGenericTrackNumber() {
        val title = AudioMetadataExtractor.chooseSingleFileTitle(
            metaTitle = "Track 01",
            metaAlbum = "The Murder Room",
            fileNameWithoutExt = "01_murder_room"
        )
        assertEquals("The Murder Room", title)
    }

    @Test
    fun displayAuthor_combinesDistinctAuthorAndNarrator() {
        assertEquals(
            "J.K. Rowling • Stephen Fry",
            AudioMetadataExtractor.chooseDisplayAuthor(
                artist = "J.K. Rowling",
                albumArtist = "Stephen Fry",
                author = ""
            )
        )
        assertEquals(
            "Anthony Horowitz",
            AudioMetadataExtractor.chooseDisplayAuthor(
                artist = "Anthony Horowitz",
                albumArtist = "Anthony Horowitz",
                author = ""
            )
        )
    }

    @Test
    fun mp4CoverArtExtractor_readsCovrAtomDirectly() {
        val fakeJpeg = ByteArray(64) { i -> (0xFF - i).toByte() }
        val dataPayload = ByteArray(8) + fakeJpeg // 8-byte data header + image bytes
        val dataBox = wrapBox("data", dataPayload)
        val covrBox = wrapBox("covr", dataBox)
        val ilstBox = wrapBox("ilst", covrBox)
        val metaBox = wrapBox("meta", ByteArray(4) + ilstBox) // FullBox 4-byte version/flags
        val udtaBox = wrapBox("udta", metaBox)
        val moovBox = wrapBox("moov", udtaBox)

        val tempFile = File.createTempFile("test_cover", ".m4b")
        try {
            tempFile.writeBytes(moovBox)
            val extracted = Mp4ChapterParser.extractCoverArt(tempFile)
            assertNotNull(extracted)
            assertArrayEquals(fakeJpeg, extracted)
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun dailySyncSchedule_targetsNext2AmCorrectly() {
        // 10:00 PM -> 4 hours until 2:00 AM next day
        val delayFrom10Pm = DailySyncSchedule.computeInitialDelayMs(
            now = LocalDateTime.of(2026, 12, 20, 22, 0),
            targetHour = 2,
            targetMinute = 0
        )
        assertEquals(4L * 60L * 60L * 1000L, delayFrom10Pm)

        // 3:00 AM -> 23 hours until 2:00 AM tomorrow
        val delayFrom3Am = DailySyncSchedule.computeInitialDelayMs(
            now = LocalDateTime.of(2026, 12, 20, 3, 0),
            targetHour = 2,
            targetMinute = 0
        )
        assertEquals(23L * 60L * 60L * 1000L, delayFrom3Am)
    }

    private fun wrapBox(type: String, payload: ByteArray): ByteArray {
        val size = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(8 + payload.size).array()
        return size + type.toByteArray(StandardCharsets.ISO_8859_1) + payload
    }
}
