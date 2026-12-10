package com.linkspace.app.feature.data

import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.linkspace.app.R
import com.linkspace.app.data.backup.BackupException
import com.linkspace.app.data.backup.BackupFormat
import com.linkspace.app.data.backup.BackupProblem
import com.linkspace.app.data.backup.BackupRepository
import com.linkspace.app.data.backup.ExportFormat
import com.linkspace.app.data.backup.ExportReport
import com.linkspace.app.data.backup.ImportPreview
import com.linkspace.app.data.backup.ImportStats
import com.linkspace.app.data.backup.LocalDataRepository
import com.linkspace.app.data.backup.StorageUsage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

sealed interface ExportUi {
    data object Idle : ExportUi
    data class Running(val format: ExportFormat, val done: Int, val total: Int) : ExportUi
    data class Done(val format: ExportFormat, val report: ExportReport) : ExportUi
    data object Failed : ExportUi
}

sealed interface ImportUi {
    data object Idle : ImportUi
    data object Reading : ImportUi
    data class Preview(val preview: ImportPreview) : ImportUi
    data object Importing : ImportUi
    data class Done(val stats: ImportStats) : ImportUi
    data class Failed(@StringRes val reason: Int, val arg: Int? = null) : ImportUi
}

data class UiMessage(@StringRes val res: Int, val text: String? = null)

data class DataUiState(
    val usage: StorageUsage? = null,
    val export: ExportUi = ExportUi.Idle,
    val import: ImportUi = ImportUi.Idle,
    val deleting: Boolean = false,
    val message: UiMessage? = null,
)

@HiltViewModel
class DataManagementViewModel @Inject constructor(
    private val backup: BackupRepository,
    private val local: LocalDataRepository,
    items: com.linkspace.app.data.repository.ItemRepository,
    duplicates: com.linkspace.app.data.repository.DuplicateRepository,
) : ViewModel() {
    val duplicateCount: StateFlow<Int> = duplicates.observeGroupCount().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val trashCount: StateFlow<Int> = items.trashCount.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    private val _state = MutableStateFlow(DataUiState())
    val state: StateFlow<DataUiState> = _state.asStateFlow()
    private var exportJob: Job? = null

    init { refresh() }

    fun refresh() {
        viewModelScope.launch { _state.update { it.copy(usage = local.usage()) } }
    }

    fun messageShown() = _state.update { it.copy(message = null) }

    // ---------- export ----------

    fun export(target: Uri, format: ExportFormat) {
        if (exportJob?.isActive == true) return
        exportJob = viewModelScope.launch {
            _state.update { it.copy(export = ExportUi.Running(format, 0, 0)) }
            try {
                val report = backup.export(target, format) { p ->
                    _state.update { s -> s.copy(export = ExportUi.Running(format, p.done, p.total)) }
                }
                _state.update { it.copy(export = ExportUi.Done(format, report)) }
            } catch (e: CancellationException) {
                _state.update { it.copy(export = ExportUi.Idle, message = UiMessage(R.string.export_cancelled)) }
                throw e
            } catch (_: Exception) {
                _state.update { it.copy(export = ExportUi.Failed) }
            }
        }
    }

    fun cancelExport() { exportJob?.cancel() }
    fun exportSeen() = _state.update { it.copy(export = ExportUi.Idle) }

    // ---------- import ----------

    fun readBackup(source: Uri) {
        viewModelScope.launch {
            _state.update { it.copy(import = ImportUi.Reading) }
            val next = try {
                ImportUi.Preview(backup.preview(source))
            } catch (e: BackupException) {
                failure(e.problem)
            } catch (_: Exception) {
                ImportUi.Failed(R.string.import_err_unreadable)
            }
            _state.update { it.copy(import = next) }
        }
    }

    fun confirmImport() {
        val shown = (_state.value.import as? ImportUi.Preview) ?: return
        viewModelScope.launch {
            _state.update { it.copy(import = ImportUi.Importing) }
            val next = try {
                ImportUi.Done(backup.import(shown.preview.backup))
            } catch (_: Exception) {
                // One transaction: nothing was written.
                ImportUi.Failed(R.string.import_failed_unchanged)
            }
            _state.update { it.copy(import = next) }
            refresh()
        }
    }

    fun importSeen() = _state.update { it.copy(import = ImportUi.Idle) }

    private fun failure(problem: BackupProblem) = when (problem) {
        BackupProblem.NOT_A_BACKUP -> ImportUi.Failed(R.string.import_err_not_backup)
        BackupProblem.TOO_LARGE -> ImportUi.Failed(R.string.import_err_too_large, (BackupFormat.MAX_BYTES / (1024 * 1024)).toInt())
        BackupProblem.BAD_ENCODING -> ImportUi.Failed(R.string.import_err_encoding)
        BackupProblem.NEWER_VERSION -> ImportUi.Failed(R.string.import_err_newer)
        BackupProblem.UNSUPPORTED_VERSION -> ImportUi.Failed(R.string.import_err_old)
        BackupProblem.INCOMPLETE -> ImportUi.Failed(R.string.import_err_incomplete)
        BackupProblem.TOO_MANY_RECORDS -> ImportUi.Failed(R.string.import_err_many)
        BackupProblem.UNREADABLE -> ImportUi.Failed(R.string.import_err_unreadable)
    }

    // ---------- cleanup and delete ----------

    fun clearThumbnails() = cleanup { local.clearThumbnails() }
    fun clearTemporary() = cleanup { local.clearTemporary() }

    private fun cleanup(block: suspend () -> Long) {
        viewModelScope.launch {
            val freed = block()
            _state.update { it.copy(message = if (freed > 0) UiMessage(R.string.data_cleared, freed.toString()) else UiMessage(R.string.data_nothing_to_clear)) }
            refresh()
        }
    }

    fun deleteLibrary() {
        viewModelScope.launch {
            _state.update { it.copy(deleting = true) }
            val ok = try { local.deleteLibrary(); true } catch (_: Exception) { false }
            _state.update { it.copy(deleting = false, message = UiMessage(if (ok) R.string.delete_lib_done else R.string.delete_lib_failed)) }
            refresh()
        }
    }
}
