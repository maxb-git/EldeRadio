package com.elderadio.app.sync

import com.elderadio.app.data.SettingsRepository
import com.elderadio.app.data.SyncedFileEntity
import com.elderadio.app.update.VersionComparator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncAndUpdateLogicTest {

    @Test
    fun extractFolderId_handlesRawIdAndFullUrls() {
        assertEquals(
            "1AbCdEfGhIjKlMnOpQrStUvWxYz",
            SettingsRepository.extractFolderId("1AbCdEfGhIjKlMnOpQrStUvWxYz")
        )
        assertEquals(
            "1AbCdEfGhIjKlMnOpQrStUvWxYz",
            SettingsRepository.extractFolderId("https://drive.google.com/drive/folders/1AbCdEfGhIjKlMnOpQrStUvWxYz?usp=sharing")
        )
        assertEquals(
            "1AbCdEfGhIjKlMnOpQrStUvWxYz",
            SettingsRepository.extractFolderId("https://drive.google.com/open?id=1AbCdEfGhIjKlMnOpQrStUvWxYz")
        )
    }

    @Test
    fun syncDiffPlanner_detectsUnchangedAndChangedFiles() {
        val remote = DriveFileItem(
            id = "file1",
            name = "Book.m4b",
            size = "1024",
            md5Checksum = "abc123",
            modifiedTime = "2026-12-01T10:00:00Z"
        )
        val synced = SyncedFileEntity(
            driveFileId = "file1",
            bookId = "file1",
            fileName = "Book.m4b",
            localPath = "/tmp/Book.m4b",
            md5Checksum = "abc123",
            sizeBytes = 1024L,
            modifiedTime = "2026-12-01T10:00:00Z"
        )

        assertFalse(SyncDiffPlanner.needsDownload(remote, synced, localFileExists = true))
        assertTrue(SyncDiffPlanner.needsDownload(remote, synced, localFileExists = false))
        assertTrue(SyncDiffPlanner.needsDownload(remote.copy(md5Checksum = "different"), synced, localFileExists = true))
        assertTrue(SyncDiffPlanner.needsDownload(remote, null, localFileExists = true))
    }

    @Test
    fun syncDiffPlanner_neverDeletesCurrentlyPlayingBook() {
        val toRemove = SyncDiffPlanner.findBooksToRemove(
            localBookIds = setOf("book1", "book2", "book3"),
            remoteBookIds = setOf("book1"),
            activePlayingBookId = "book2"
        )
        assertEquals(setOf("book3"), toRemove)
    }

    @Test
    fun versionComparator_comparesSemVerProperly() {
        assertTrue(VersionComparator.isNewer("v1.0.1", "1.0.0"))
        assertTrue(VersionComparator.isNewer("v1.10.0", "1.2.0"))
        assertTrue(VersionComparator.isNewer("2.0.0", "1.9.9"))
        assertFalse(VersionComparator.isNewer("v1.0.0", "1.0.0"))
        assertFalse(VersionComparator.isNewer("v0.9.9", "1.0.0"))

        assertEquals(10000, VersionComparator.toVersionCode("1.0.0"))
        assertEquals(10205, VersionComparator.toVersionCode("v1.2.5"))
    }
}
