package com.ailauncher.app.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ailauncher.app.data.db.QuickItemsDao
import com.ailauncher.app.data.db.QuickNoteEntity
import com.ailauncher.app.data.db.QuickTaskEntity
import com.ailauncher.app.domain.notes.sanitizeQuickItemText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class QuickItemsViewModel
    @Inject
    constructor(
        private val dao: QuickItemsDao,
    ) : ViewModel() {
        val notes: StateFlow<List<QuickNoteEntity>> =
            dao.notesFlow().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        val tasks: StateFlow<List<QuickTaskEntity>> =
            dao.tasksFlow().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        /** What is being typed. Kept here, because the zone leaves the screen when it locks. */
        var draft by mutableStateOf("")

        /** v20: which list is open, and so what [draft] will be. The card is rebuilt when the phone is turned. */
        var showTasks by mutableStateOf(true)

        fun addNote(raw: String) {
            val text = sanitizeQuickItemText(raw) ?: return
            viewModelScope.launch { dao.insertNote(QuickNoteEntity(text = text, updatedAt = System.currentTimeMillis())) }
        }

        fun deleteNote(id: Long) {
            viewModelScope.launch { dao.deleteNote(id) }
        }

        fun addTask(raw: String) {
            val text = sanitizeQuickItemText(raw) ?: return
            viewModelScope.launch { dao.insertTask(QuickTaskEntity(text = text, createdAt = System.currentTimeMillis())) }
        }

        fun setTaskDone(
            id: Long,
            done: Boolean,
        ) {
            viewModelScope.launch { dao.setTaskDone(id, done) }
        }

        fun deleteTask(id: Long) {
            viewModelScope.launch { dao.deleteTask(id) }
        }

        fun clearDoneTasks() {
            viewModelScope.launch { dao.clearDoneTasks() }
        }
    }
