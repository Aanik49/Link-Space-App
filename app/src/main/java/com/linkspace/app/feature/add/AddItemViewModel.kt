package com.linkspace.app.feature.add

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.linkspace.app.R
import com.linkspace.app.core.util.newId
import com.linkspace.app.data.files.FileCandidate
import com.linkspace.app.data.files.FileImporter
import com.linkspace.app.data.repository.SaveRepository
import com.linkspace.app.data.work.MetadataScheduler
import com.linkspace.app.domain.model.CollectionSummary
import com.linkspace.app.domain.model.ItemType
import com.linkspace.app.domain.model.MetadataStatus
import com.linkspace.app.domain.model.NewItem
import com.linkspace.app.domain.model.SaveOptions
import com.linkspace.app.domain.model.SavedItem
import com.linkspace.app.domain.share.ShareTextParser
import com.linkspace.app.domain.share.SourceClassifier
import com.linkspace.app.domain.share.UrlNormalizer
import com.linkspace.app.feature.library.addTagTo
import com.linkspace.app.feature.library.tagSuggestions
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class AddMode { LINK, NOTE, FILE }

data class AddState(
    val mode: AddMode = AddMode.LINK,
    val url: String = "",
    val title: String = "",
    val description: String = "",
    val noteContent: String = "",
    val files: List<FileCandidate> = emptyList(),
    val skippedFiles: Int = 0,
    val selectedCollectionIds: Set<String> = emptySet(),
    val tags: List<String> = emptyList(),
    val tagInput: String = "",
    val creatingCollection: Boolean = false,
    val newCollectionName: String = "",
    val urlInvalid: Boolean = false,
    val duplicate: SavedItem? = null,
    val saving: Boolean = false,
    /** String resource for a failure, or null. */
    val error: Int? = null,
    val saved: Boolean = false,
)

data class AddUi(val state: AddState, val collections: List<CollectionSummary>, val tagSuggestions: List<String>)

@HiltViewModel
class AddItemViewModel @Inject constructor(
    private val repository: SaveRepository,
    private val fileImporter: FileImporter,
    private val scheduler: MetadataScheduler,
) : ViewModel() {
    private val _state = MutableStateFlow(AddState())
    val state: StateFlow<AddState> = _state.asStateFlow()

    val ui: StateFlow<AddUi> = combine(_state, repository.observeCollections(), repository.observeTagNames()) { s, c, t ->
        AddUi(s, c, tagSuggestions(t, s.tags, s.tagInput))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AddUi(AddState(), emptyList(), emptyList()))

    fun setMode(mode: AddMode) = _state.update { it.copy(mode = mode, error = null, duplicate = null) }
    fun setUrl(v: String) = _state.update { it.copy(url = v.take(MAX_URL), urlInvalid = false, duplicate = null, error = null) }
    fun setTitle(v: String) = _state.update { it.copy(title = v.take(MAX_TITLE)) }
    fun setDescription(v: String) = _state.update { it.copy(description = v.take(MAX_DESCRIPTION)) }
    fun setNote(v: String) = _state.update { it.copy(noteContent = v.take(MAX_NOTE), error = null) }

    fun toggleCollection(id: String) = _state.update {
        it.copy(selectedCollectionIds = if (id in it.selectedCollectionIds) it.selectedCollectionIds - id else it.selectedCollectionIds + id)
    }
    fun clearCollections() = _state.update { it.copy(selectedCollectionIds = emptySet()) }
    fun startNewCollection() = _state.update { it.copy(creatingCollection = true) }
    fun cancelNewCollection() = _state.update { it.copy(creatingCollection = false, newCollectionName = "") }
    fun onNewCollectionName(v: String) = _state.update { it.copy(newCollectionName = v.take(SaveRepository.MAX_NAME)) }
    fun submitNewCollection() {
        val name = _state.value.newCollectionName
        viewModelScope.launch {
            val id = runCatching { repository.createCollection(name) }.getOrNull()
            _state.update {
                if (id == null) it.copy(error = R.string.action_failed)
                else it.copy(selectedCollectionIds = it.selectedCollectionIds + id, creatingCollection = false, newCollectionName = "")
            }
        }
    }

    fun onTagInput(v: String) = _state.update { it.copy(tagInput = v.take(SaveRepository.MAX_TAG_LENGTH + 10)) }
    fun commitTag() = _state.update { it.copy(tags = addTagTo(it.tags, it.tagInput), tagInput = "") }
    fun addSuggestedTag(tag: String) = _state.update { it.copy(tags = addTagTo(it.tags, tag), tagInput = "") }
    fun removeTag(tag: String) = _state.update { it.copy(tags = it.tags - tag) }

    /** Inspects the picked documents. Unusable ones are counted and skipped. */
    fun onFilesPicked(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val ok = mutableListOf<FileCandidate>()
            var skipped = (uris.size - MAX_FILES).coerceAtLeast(0)
            for (uri in uris.take(MAX_FILES)) {
                fileImporter.inspect(uri, null).fold({ ok += it }, { skipped++ })
            }
            _state.update { it.copy(files = ok, skippedFiles = skipped, error = null) }
        }
    }

    fun save(allowDuplicate: Boolean = false) {
        val s = _state.value
        if (s.saving) return
        val options = SaveOptions(
            collectionIds = s.selectedCollectionIds,
            tags = s.tags.let { if (s.tagInput.isBlank()) it else addTagTo(it, s.tagInput) },
        )
        viewModelScope.launch {
            _state.update { it.copy(saving = true, error = null) }
            try {
                when (s.mode) {
                    AddMode.LINK -> saveLink(s, options, allowDuplicate)
                    AddMode.NOTE -> saveNote(s, options)
                    AddMode.FILE -> saveFiles(s, options)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update { it.copy(saving = false, error = R.string.add_failed) }
            }
        }
    }

    private suspend fun saveLink(s: AddState, options: SaveOptions, allowDuplicate: Boolean) {
        val normalized = UrlNormalizer.normalize(s.url)
        if (normalized == null) {
            _state.update { it.copy(saving = false, urlInvalid = true) }
            return
        }
        if (!allowDuplicate) {
            val existing = repository.findDuplicate(normalized.dedupeKey)
            if (existing != null) {
                _state.update { it.copy(saving = false, duplicate = existing) }
                return
            }
        }
        val source = SourceClassifier.classify(normalized.host)
        val domain = SourceClassifier.displayDomain(normalized.host)
        val title = s.title.trim().ifEmpty { domain }
        repository.save(
            listOf(
                NewItem(
                    id = newId(),
                    type = source.type,
                    title = title,
                    url = normalized.url,
                    normalizedUrl = normalized.dedupeKey,
                    domain = domain,
                    siteName = source.siteName,
                    description = s.description.trim().ifEmpty { null },
                    metadataStatus = MetadataStatus.PENDING,
                ),
            ),
            options,
        )
        scheduler.schedule()
        _state.update { it.copy(saving = false, saved = true) }
    }

    private suspend fun saveNote(s: AddState, options: SaveOptions) {
        val body = s.noteContent.trim()
        if (body.isEmpty()) {
            _state.update { it.copy(saving = false, error = R.string.add_note_empty) }
            return
        }
        val title = s.title.trim().ifEmpty { ShareTextParser.cleanTitle(body, NOTE_TITLE_MAX).orEmpty() }
        repository.save(listOf(NewItem(id = newId(), type = ItemType.NOTE, title = title, content = body)), options)
        _state.update { it.copy(saving = false, saved = true) }
    }

    private suspend fun saveFiles(s: AddState, options: SaveOptions) {
        if (s.files.isEmpty()) {
            _state.update { it.copy(saving = false, error = R.string.add_files_none) }
            return
        }
        val result = repository.saveFiles(s.files, s.title.trim().ifEmpty { null }, options)
        if (result.saved == 0) _state.update { it.copy(saving = false, error = R.string.add_files_unreadable) }
        else _state.update { it.copy(saving = false, saved = true) }
    }

    private companion object {
        const val MAX_URL = 2_048
        const val MAX_TITLE = 200
        const val MAX_DESCRIPTION = 1_000
        const val MAX_NOTE = 20_000
        const val NOTE_TITLE_MAX = 80
        const val MAX_FILES = 30
    }
}
