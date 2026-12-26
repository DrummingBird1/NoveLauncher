package com.ailauncher.app.ui.nova

import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ailauncher.app.R
import com.ailauncher.app.data.nova.NovaBackupReader
import com.ailauncher.app.data.nova.NovaFileException
import com.ailauncher.app.domain.home.nova.NovaBackup
import com.ailauncher.app.domain.home.nova.NovaPhone
import com.ailauncher.app.domain.home.nova.NovaPlan
import com.ailauncher.app.domain.home.nova.planNovaImport
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import timber.log.Timber
import javax.inject.Inject

sealed interface NovaImportState {
    data class Start(
        @param:StringRes val error: Int? = null,
    ) : NovaImportState

    data object Reading : NovaImportState

    data class Preview(
        val backup: NovaBackup,
        val phone: NovaPhone,
        val mirror: Boolean,
        val plan: NovaPlan,
        val isLocked: Boolean,
        val isAdding: Boolean = false,
    ) : NovaImportState

    data class Done(
        val added: AddedLayout,
        val hasWidgets: Boolean,
    ) : NovaImportState
}

/** v20: Settings → Import from Nova. Nothing on the phone changes before [add]. */
@HiltViewModel
class NovaImportViewModel
    @Inject
    constructor(
        private val reader: NovaBackupReader,
        private val importer: NovaImporter,
    ) : ViewModel() {
        private val _state = MutableStateFlow<NovaImportState>(NovaImportState.Start())
        val state: StateFlow<NovaImportState> = _state.asStateFlow()
        private var reading: Job? = null

        fun canPin(): Boolean = importer.canPin()

        /** [mirror]: whether to start with left and right turned around, see planNovaImport. */
        fun open(
            file: Uri,
            mirror: Boolean,
        ) {
            reading?.cancel()
            _state.value = NovaImportState.Reading
            reading =
                viewModelScope.launch {
                    // On its own, so that a file provider that hangs can't hold up the time limit or the cancel button.
                    val rows = viewModelScope.async { reader.read(file) }
                    _state.value =
                        try {
                            val backup = withTimeout(READ_LIMIT_MS) { rows.await() }
                            val phone = importer.phone()
                            val plan = plan(backup, phone, mirror)
                            if (plan.isEmpty) {
                                NovaImportState.Start(R.string.nova_error_empty)
                            } else {
                                NovaImportState.Preview(backup, phone, mirror, plan, importer.isLocked())
                            }
                        } catch (e: TimeoutCancellationException) {
                            Timber.w("Nova import: out of time")
                            NovaImportState.Start(R.string.nova_error_file)
                        } catch (e: NovaFileException) {
                            Timber.w("Nova import: %s", e.message)
                            NovaImportState.Start(R.string.nova_error_file)
                        } finally {
                            rows.cancel()
                        }
                }
        }

        /** Back to the first screen, from wherever it is. A file that is being read is dropped. */
        fun startOver() {
            reading?.cancel()
            _state.value = NovaImportState.Start()
        }

        fun swapSides() {
            val shown = _state.value as? NovaImportState.Preview ?: return
            viewModelScope.launch {
                val plan = plan(shown.backup, shown.phone, !shown.mirror)
                _state.compareAndSet(shown, shown.copy(mirror = !shown.mirror, plan = plan))
            }
        }

        fun add() {
            val shown = _state.value as? NovaImportState.Preview ?: return
            if (shown.isAdding || shown.isLocked) return
            _state.value = shown.copy(isAdding = true)
            viewModelScope.launch {
                val added = importer.add(shown.plan)
                _state.value =
                    if (added == null) {
                        NovaImportState.Start(R.string.nova_error_add)
                    } else {
                        NovaImportState.Done(added, shown.plan.report.widgets > 0)
                    }
            }
        }

        fun undo() {
            val done = _state.value as? NovaImportState.Done ?: return
            viewModelScope.launch { if (importer.undo(done.added)) _state.compareAndSet(done, NovaImportState.Start()) }
        }

        private suspend fun plan(
            backup: NovaBackup,
            phone: NovaPhone,
            mirror: Boolean,
        ) = withContext(Dispatchers.Default) { planNovaImport(backup, phone, mirror) }

        private companion object {
            const val READ_LIMIT_MS = 30_000L
        }
    }
