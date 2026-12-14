package com.elderadio.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {
    @Transaction
    @Query("SELECT * FROM books ORDER BY lastPlayedAt DESC, addedAt DESC")
    fun observeBooksWithChapters(): Flow<List<BookWithChapters>>

    @Transaction
    @Query("SELECT * FROM books WHERE id = :bookId")
    fun observeBookWithChapters(bookId: String): Flow<BookWithChapters?>

    @Transaction
    @Query("SELECT * FROM books WHERE id = :bookId")
    suspend fun getBookWithChapters(bookId: String): BookWithChapters?

    @Query("SELECT * FROM books")
    suspend fun getAllBooks(): List<BookEntity>

    @Query("SELECT * FROM books WHERE id = :bookId")
    suspend fun getBook(bookId: String): BookEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBook(book: BookEntity)

    @Query("DELETE FROM chapters WHERE bookId = :bookId")
    suspend fun deleteChaptersForBook(bookId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChapters(chapters: List<ChapterEntity>)

    @Transaction
    suspend fun upsertBookAndChapters(book: BookEntity, chapters: List<ChapterEntity>) {
        upsertBook(book)
        deleteChaptersForBook(book.id)
        if (chapters.isNotEmpty()) {
            insertChapters(chapters)
        }
    }

    @Query(
        """
        UPDATE books
        SET currentChapterIndex = :chapterIndex,
            positionInChapterMs = :positionInChapterMs,
            lastPlayedAt = :lastPlayedAt,
            isFinished = :isFinished
        WHERE id = :bookId
        """
    )
    suspend fun updatePlaybackProgress(
        bookId: String,
        chapterIndex: Int,
        positionInChapterMs: Long,
        lastPlayedAt: Long,
        isFinished: Boolean
    )

    @Query("DELETE FROM books WHERE id = :bookId")
    suspend fun deleteBookById(bookId: String)

    // Synced files tracking
    @Query("SELECT * FROM synced_files")
    suspend fun getAllSyncedFiles(): List<SyncedFileEntity>

    @Query("SELECT * FROM synced_files WHERE bookId = :bookId")
    suspend fun getSyncedFilesForBook(bookId: String): List<SyncedFileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSyncedFile(file: SyncedFileEntity)

    @Query("DELETE FROM synced_files WHERE driveFileId = :driveFileId")
    suspend fun deleteSyncedFile(driveFileId: String)

    @Query("DELETE FROM synced_files WHERE bookId = :bookId")
    suspend fun deleteSyncedFilesForBook(bookId: String)
}
