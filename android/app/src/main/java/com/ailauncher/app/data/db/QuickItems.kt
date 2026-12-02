package com.ailauncher.app.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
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
}
