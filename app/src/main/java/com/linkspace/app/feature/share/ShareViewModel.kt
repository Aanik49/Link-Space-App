package com.linkspace.app.feature.share

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.linkspace.app.core.util.newId
import com.linkspace.app.data.files.FileImporter
import com.linkspace.app.data.network.FetchResult
import com.linkspace.app.data.network.MetadataFetcher
import com.linkspace.app.data.network.PageMetadata
import com.linkspace.app.data.preferences.UserPreferencesRepository
import com.linkspace.app.data.repository.SaveRepository
import com.linkspace.app.data.work.MetadataScheduler
import com.linkspace.app.domain.model.ItemType
import com.linkspace.app.domain.model.MetadataStatus
import com.linkspace.app.domain.model.NewItem
import com.linkspace.app.domain.model.SaveOptions
import com.linkspace.app.domain.model.ThemeMode
import com.linkspace.app.domain.share.ShareTextParser
import com.linkspace.app.domain.share.SourceClassifier
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

private enum class FetchState { Idle, Loading, Done, Transient, Permanent }

@HiltViewModel
class ShareViewModel @Inject constructor(
    private val repository: SaveRepository,
    private val fileImporter: FileImporter,
    private val fetcher: MetadataFetcher,
    private val scheduler: MetadataScheduler,
    preferences: UserPreferencesRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(ShareUiState())
    val state: StateFlow<ShareUiState> = _state.asStateFlow()

    val themeMode: StateFlow<ThemeMode> = preferences.preferences.map { it.themeMode }
        .stateIn(viewModelScope, SharingStarted.Eagerly, ThemeMode.DARK)

    private var started = false
    private var fetchJob: Job? = null
    private var fetchState = FetchState.Idle
    private var fetched: PageMetadata? = null
    private var titleIsFallback = true
    private var allTags: List<String> = emptyList()

    init {
        viewModelScope.launch {
            repository.observeCollections().collect { list ->
                _state.update { s ->
                    // Drop a selection whose collection has disappeared.
                    s.copy(collections = list, selectedCollectionIds = s.selectedCollectionIds.filter { id -> list.any { it.id == id } }.toSet())
                }
            }
        }
        viewModelScope.launch {
            repository.observeTagNames().collect { names ->
                allTags = names
                _state.update { it.copy(tagSuggestions = suggestions(it.tags, it.tagInput)) }
            }
        }
    }

    fun start(input: ShareInput) {
        if (started) return
        started = true
        viewModelScope.launch {
            if (input.streams.isNotEmpty()) startFiles(input) else startText(input)
        }
    }

    // ---- intake ----------------------------------------------------------------------------

    private suspend fun startText(input: ShareInput) {
        val text = input.text?.trim().orEmpty()
        if (text.isEmpty()) return fail(ShareError.NOTHING_TO_SAVE)
        when (val parsed = ShareTextParser.parse(text)) {
            is ShareTextParser.Parsed.Link -> {
                val n = parsed.normalized
                val source = SourceClassifier.classify(n.host)
                val domain = SourceClassifier.displayDomain(n.host)
                val subject = ShareTextParser.cleanTitle(input.subject)
                titleIsFallback = subject == null && parsed.hint == null
                val duplicate = repository.findDuplicate(n.dedupeKey)
                _state.update {
                    it.copy(
                        stage = ShareStage.Ready,
                        draft = ShareDraft.Link(n, source.type, source.siteName),
                        title = subject ?: parsed.hint ?: domain,
                        domain = domain,
                        duplicate = duplicate,
                    )
                }
                startFetch(n.url)
            }
            is ShareTextParser.Parsed.Plain -> _state.update {
                it.copy(
                    stage = ShareStage.Ready,
                    draft = ShareDraft.Note,
                    title = ShareTextParser.cleanTitle(parsed.text, NOTE_TITLE_MAX).orEmpty(),
                    note = parsed.text,
                )
            }
        }
    }

    private suspend fun startFiles(input: ShareInput) {
        val candidates = ArrayList<com.linkspace.app.data.files.FileCandidate>()
        var skipped = (input.streams.size - MAX_FILES).coerceAtLeast(0)
        for (uri in input.streams.take(MAX_FILES)) {
            fileImporter.inspect(uri, input.mimeHint).fold({ candidates += it }, { skipped++ })
        }
        if (candidates.isEmpty()) return fail(ShareError.NOTHING_TO_SAVE)
        _state.update {
            it.copy(
                stage = ShareStage.Ready,
                draft = ShareDraft.Files(candidates, skipped),
                title = if (candidates.size == 1) candidates[0].displayName.substringBeforeLast('.') else "",
            )
        }
    }

    private fun startFetch(url: String) {
        fetchState = FetchState.Loading
        _state.update { it.copy(metadataLoading = true) }
        fetchJob = viewModelScope.launch {
            when (val result = fetcher.fetch(url)) {
                is FetchResult.Success -> {
                    fetched = result.metadata
                    fetchState = FetchState.Done
                    _state.update { s ->
                        val meta = result.metadata
                        s.copy(
                            metadataLoading = false,
                            title = if (titleIsFallback && meta.title != null) meta.title else s.title,
                            description = meta.description,
                            thumbnail = meta.imageUrl,
                        )
                    }
                }
                is FetchResult.Transient -> {
                    fetchState = FetchState.Transient
                    _state.update { it.copy(metadataLoading = false, metadataOffline = true) }
                }
                is FetchResult.Permanent -> {
                    fetchState = FetchState.Permanent
                    _state.update { it.copy(metadataLoading = false) }
                }
            }
        }
    }

    // ---- editing ---------------------------------------------------------------------------

    fun onTitleChange(value: String) {
        titleIsFallback = false
        _state.update { it.copy(title = value.take(MAX_TITLE)) }
    }

    fun onNoteChange(value: String) = _state.update { it.copy(note = value.take(MAX_NOTE)) }

    fun onFavoriteChange(value: Boolean) = _state.update { it.copy(favorite = value) }

    fun toggleCollection(id: String) = _state.update {
        val next = if (id in it.selectedCollectionIds) it.selectedCollectionIds - id else it.selectedCollectionIds + id
        it.copy(selectedCollectionIds = next)
    }

    fun clearCollections() = _state.update { it.copy(selectedCollectionIds = emptySet()) }

    fun startNewCollection() = _state.update { it.copy(creatingCollection = true) }

    fun cancelNewCollection() = _state.update { it.copy(creatingCollection = false, newCollectionName = "") }

    fun onNewCollectionName(value: String) = _state.update { it.copy(newCollectionName = value.take(SaveRepository.MAX_NAME)) }

    fun submitNewCollection() {
        val name = _state.value.newCollectionName
        viewModelScope.launch {
            val id = try {
                repository.createCollection(name)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            _state.update {
                it.copy(
                    creatingCollection = id == null,
                    newCollectionName = if (id == null) it.newCollectionName else "",
                    selectedCollectionIds = if (id == null) it.selectedCollectionIds else it.selectedCollectionIds + id,
                )
            }
        }
    }

    fun onTagInput(value: String) {
        if (value.endsWith(',') || value.endsWith('\n')) {
            _state.update { it.copy(tagInput = value.dropLast(1)) }
            commitTag()
        } else {
            _state.update { it.copy(tagInput = value.take(SaveRepository.MAX_TAG_LENGTH), tagSuggestions = suggestions(it.tags, value)) }
        }
    }

    fun commitTag() = _state.update { s -> addTag(s, s.tagInput) }

    fun addSuggestedTag(tag: String) = _state.update { addTag(it, tag) }

    fun removeTag(tag: String) = _state.update {
        val next = it.tags - tag
        it.copy(tags = next, tagSuggestions = suggestions(next, it.tagInput))
    }

    fun saveAsSeparateCopy() = _state.update { it.copy(duplicate = null) }

    /** Back to the form after a failed save, keeping everything the user typed. */
    fun dismissError() = _state.update { it.copy(stage = ShareStage.Ready, error = null) }

    private fun addTag(s: ShareUiState, raw: String): ShareUiState {
        val tag = SaveRepository.cleanTag(raw)
        val tags = when {
            tag == null || s.tags.any { it.equals(tag, ignoreCase = true) } || s.tags.size >= SaveRepository.MAX_TAGS -> s.tags
            else -> s.tags + tag
        }
        return s.copy(tags = tags, tagInput = "", tagSuggestions = suggestions(tags, ""))
    }

    private fun suggestions(chosen: List<String>, input: String): List<String> {
        val q = input.trim().trimStart('#').lowercase()
        return allTags
            .filter { tag -> chosen.none { it.equals(tag, true) } && (q.isEmpty() || tag.lowercase().contains(q)) }
            .take(MAX_SUGGESTIONS)
    }

    // ---- saving ----------------------------------------------------------------------------

    fun save() {
        val s = _state.value
        if (!s.canSave) return
        // A tag typed but not confirmed still counts.
        val pending = SaveRepository.cleanTag(s.tagInput)
        val tags = if (pending != null && s.tags.none { it.equals(pending, true) }) s.tags + pending else s.tags
        _state.update { it.copy(stage = ShareStage.Saving, tags = tags, tagInput = "") }
        viewModelScope.launch {
            try {
                performSave(_state.value)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update { it.copy(stage = ShareStage.Failed, error = ShareError.SAVE_FAILED) }
            }
        }
    }

    private suspend fun performSave(s: ShareUiState) {
        val options = SaveOptions(
            collectionIds = s.selectedCollectionIds,
            tags = s.tags,
            note = if (s.draft is ShareDraft.Note) null else s.note,
            favorite = s.favorite,
        )
        val collectionNames = s.collections.filter { it.id in s.selectedCollectionIds }.map { it.name }
        when (val draft = s.draft) {
            is ShareDraft.Link -> saveLink(s, draft, options, collectionNames)
            ShareDraft.Note -> {
                val note = s.note.trim()
                val title = s.title.trim().ifEmpty { ShareTextParser.cleanTitle(note, NOTE_TITLE_MAX).orEmpty() }
                repository.save(listOf(NewItem(id = newId(), type = ItemType.NOTE, title = title, content = note)), options)
                finishSaved(SaveSummary(1, 0, false, collectionNames))
            }
            is ShareDraft.Files -> saveFiles(s, draft, options, collectionNames)
            null -> _state.update { it.copy(stage = ShareStage.Failed, error = ShareError.NOTHING_TO_SAVE) }
        }
    }

    private suspend fun saveLink(s: ShareUiState, draft: ShareDraft.Link, options: SaveOptions, names: List<String>) {
        val duplicate = s.duplicate
        if (duplicate != null) {
            repository.updateExisting(duplicate.id, options)
            return finishSaved(SaveSummary(1, 0, true, names))
        }
        // The save never waits for page details. Whatever has arrived is stored; the rest is queued.
        fetchJob?.cancel()
        val meta = fetched
        val status = when (fetchState) {
            FetchState.Done -> MetadataStatus.DONE
            FetchState.Permanent -> MetadataStatus.FAILED
            else -> MetadataStatus.PENDING
        }
        val domain = s.domain
        val title = s.title.trim().ifEmpty { domain.orEmpty() }
        repository.save(
            listOf(
                NewItem(
                    id = newId(),
                    type = if (draft.type == ItemType.LINK && meta?.isArticle == true) ItemType.ARTICLE else draft.type,
                    title = title,
                    url = draft.normalized.url,
                    normalizedUrl = draft.normalized.dedupeKey,
                    domain = domain,
                    siteName = meta?.siteName ?: draft.siteName,
                    description = meta?.description,
                    thumbnailUri = meta?.imageUrl,
                    metadataStatus = status,
                ),
            ),
            options,
        )
        if (status == MetadataStatus.PENDING) scheduler.schedule()
        finishSaved(SaveSummary(1, 0, false, names))
    }

    private suspend fun saveFiles(s: ShareUiState, draft: ShareDraft.Files, options: SaveOptions, names: List<String>) {
        val result = repository.saveFiles(draft.files, s.title.trim().ifEmpty { null }, options)
        if (result.saved == 0) {
            _state.update { it.copy(stage = ShareStage.Failed, error = ShareError.FILES_UNREADABLE) }
        } else {
            finishSaved(SaveSummary(result.saved, draft.skipped + result.failed, false, names))
        }
    }

    private fun finishSaved(summary: SaveSummary) =
        _state.update { it.copy(stage = ShareStage.Saved, summary = summary) }

    private fun fail(error: ShareError) =
        _state.update { it.copy(stage = ShareStage.Failed, error = error) }

    private companion object {
        const val MAX_FILES = 30
        const val MAX_TITLE = 200
        const val MAX_NOTE = 10_000
        const val NOTE_TITLE_MAX = 80
        const val MAX_SUGGESTIONS = 8
    }
}
