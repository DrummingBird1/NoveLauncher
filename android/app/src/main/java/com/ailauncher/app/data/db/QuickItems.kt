package com.ailauncher.app.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import com.ailauncher.app.domain.notes.QuickItem
import com.ailauncher.app.domain.notes.QuickItems
import com.ailauncher.app.domain.notes.missingFrom
import kotlinx.coroutines.flow.Flow

/** v11: a free-text note from the Personal Zone card. User-created data, not a cache. */
@Entity(tableName = "quick_note")
data class QuickNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    val updatedAt: Long,
)

/** v11: a checkable task from the Personal Zone card. User-created data, not a cache. */
@Entity(tableName = "quick_task")
data class QuickTaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    val done: Boolean = false,
    val createdAt: Long,
)

@Dao
interface QuickItemsDao {
    @Query("SELECT * FROM quick_note ORDER BY updatedAt DESC")
    fun notesFlow(): Flow<List<QuickNoteEntity>>

    @Insert
    suspend fun insertNote(note: QuickNoteEntity)

    @Query("DELETE FROM quick_note WHERE id = :id")
    suspend fun deleteNote(id: Long)

    // Open tasks first, newest first inside each group.
    @Query("SELECT * FROM quick_task ORDER BY done ASC, createdAt DESC")
    fun tasksFlow(): Flow<List<QuickTaskEntity>>

    @Insert
    suspend fun insertTask(task: QuickTaskEntity)

    @Query("UPDATE quick_task SET done = :done WHERE id = :id")
    suspend fun setTaskDone(
        id: Long,
        done: Boolean,
    )

    @Query("DELETE FROM quick_task WHERE id = :id")
    suspend fun deleteTask(id: Long)

    @Query("DELETE FROM quick_task WHERE done = 1")
    suspend fun clearDoneTasks()

    @Query("SELECT * FROM quick_note")
    suspend fun notes(): List<QuickNoteEntity>

    @Query("SELECT * FROM quick_task")
    suspend fun tasks(): List<QuickTaskEntity>

    @Insert
    suspend fun insertNotes(notes: List<QuickNoteEntity>)

    @Insert
    suspend fun insertTasks(tasks: List<QuickTaskEntity>)

    /** v20: everything, as a backup holds it. */
    @Transaction
    suspend fun forBackup(): QuickItems =
        QuickItems(
            notes = notes().map { QuickItem(it.text, it.updatedAt) },
            tasks = tasks().map { QuickItem(it.text, it.createdAt, it.done) },
        )

    /** v20: adds what a backup has and this phone doesn't. Nothing here is changed or deleted. */
    @Transaction
    suspend fun restore(backup: QuickItems) {
        val here = forBackup()
        insertNotes(backup.notes.missingFrom(here.notes).map { QuickNoteEntity(text = it.text, updatedAt = it.time) })
        insertTasks(backup.tasks.missingFrom(here.tasks).map { QuickTaskEntity(text = it.text, done = it.done, createdAt = it.time) })
    }
}
