package com.linkspace.app.feature.trash

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.linkspace.app.core.util.nowMillis
import com.linkspace.app.data.repository.ItemRepository
import com.linkspace.app.domain.model.ItemType
import com.linkspace.app.domain.model.TrashPolicy
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class TrashEntry(val id: String, val type: ItemType, val title: String, val domain: String?, val deletedAt: Long, val daysLeft: Int)

/** null while loading. */
@HiltViewModel
class TrashViewModel @Inject constructor(private val items: ItemRepository) : ViewModel() {
    val entries: StateFlow<List<TrashEntry>?> = items.trash.map { list ->
        val now = nowMillis()
        list.map { TrashEntry(it.id, it.type, it.title, it.domain, it.deletedAt ?: now, TrashPolicy.daysLeft(it.deletedAt ?: now, now)) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _messages = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val messages = _messages.asSharedFlow()

    fun restore(id: String) = run(com.linkspace.app.R.string.trash_restored) { items.restore(listOf(id)) }
    fun deleteForever(id: String) = run(null) { items.delete(listOf(id)) }
    fun emptyTrash() = run(com.linkspace.app.R.string.trash_emptied) { items.emptyTrash() }

    private fun run(message: Int?, block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
                message?.let { _messages.tryEmit(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _messages.tryEmit(com.linkspace.app.R.string.action_failed)
            }
        }
    }
}
