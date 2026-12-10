package com.linkspace.app.feature.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.linkspace.app.R
import com.linkspace.app.data.repository.ItemRepository
import com.linkspace.app.data.preferences.UserPreferencesRepository
import com.linkspace.app.data.repository.LibraryRepository
import com.linkspace.app.data.repository.ReminderRepository
import com.linkspace.app.data.repository.SaveRepository
import com.linkspace.app.domain.model.CollectionSummary
import com.linkspace.app.domain.model.ItemDetail
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface DetailState {
    data object Loading : DetailState
    data object Missing : DetailState
    data class Ready(val detail: ItemDetail, val collections: List<CollectionSummary>, val tagNames: List<String>) : DetailState
}

@HiltViewModel
class ItemDetailViewModel @Inject constructor(
    handle: SavedStateHandle,
    library: LibraryRepository,
    private val items: ItemRepository,
    private val saveRepository: SaveRepository,
    private val reminders: ReminderRepository,
    preferences: UserPreferencesRepository,
) : ViewModel() {
    val id: String = checkNotNull(handle.get<String>("id"))

    private val _messages = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val messages = _messages.asSharedFlow()

    // The pickers need these lists only when opened, so the page must not wait for them.
    private val collections = library.observeCollections().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val tagNames = library.observeTagNames().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val state: StateFlow<DetailState> = combine(library.observeItem(id), collections, tagNames) { d, c, t ->
        if (d == null) DetailState.Missing else DetailState.Ready(d, c, t)
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        library.peek(id)?.let { DetailState.Ready(ItemDetail(it, emptyList()), emptyList(), emptyList()) } ?: DetailState.Loading,
    )

    val reminderMinute: StateFlow<Int> = preferences.preferences.map { it.reminderMinute }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 9 * 60)
    val notificationsEnabled: StateFlow<Boolean> = preferences.preferences.map { it.notificationsEnabled }
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    init {
        // Opening the page counts as opening the item. The repository ignores repeats within a minute.
        markOpened()
    }

    fun setReminder(at: Long) {
        viewModelScope.launch {
            val ok = try { reminders.set(id, at) } catch (e: CancellationException) { throw e } catch (_: Exception) { false }
            _messages.tryEmit(if (ok) R.string.reminder_saved else R.string.reminder_past)
        }
    }
    fun cancelReminder(reminderId: String) = guarded {
        reminders.cancel(reminderId)
        _messages.tryEmit(R.string.reminder_cancelled)
    }
    fun completeReminder(reminderId: String) = guarded { reminders.markDone(reminderId) }

    fun setFavorite(value: Boolean) = guarded { items.setFavorite(listOf(id), value) }
    fun setArchived(value: Boolean) = guarded { items.setArchived(listOf(id), value) }
    fun updateTitle(title: String) = guarded { items.updateTitle(id, title) }
    fun updateNote(note: String) = guarded { items.updateNote(id, note) }
    fun setCollections(ids: Set<String>) = guarded { items.setCollections(id, ids) }
    fun updateTags(add: List<String>, remove: List<String>) = guarded {
        if (add.isNotEmpty()) items.addTags(listOf(id), add)
        if (remove.isNotEmpty()) items.removeTags(listOf(id), remove)
    }
    fun setReadStatus(status: com.linkspace.app.domain.model.ReadStatus) = guarded { items.setReadStatus(listOf(id), status) }
    fun setQueued(queued: Boolean) = guarded { items.setQueued(listOf(id), queued) }
    fun markOpened() = guarded { items.markOpened(id) }
    fun delete(onDone: () -> Unit) = guarded {
        items.moveToTrash(listOf(id))
        onDone()
    }

    fun createCollection(name: String, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            val created = runCatching { saveRepository.createCollection(name) }.getOrNull()
            if (created != null) onCreated(created) else _messages.tryEmit(R.string.action_failed)
        }
    }

    private fun guarded(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _messages.tryEmit(R.string.action_failed)
            }
        }
    }
}
