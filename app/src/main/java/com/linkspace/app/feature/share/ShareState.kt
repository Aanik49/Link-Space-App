package com.linkspace.app.feature.share

import android.net.Uri
import com.linkspace.app.data.files.FileCandidate
import com.linkspace.app.domain.model.CollectionSummary
import com.linkspace.app.domain.model.ItemType
import com.linkspace.app.domain.model.SavedItem
import com.linkspace.app.domain.share.UrlNormalizer

/** What the share intent carried, already pulled out of the Intent. */
data class ShareInput(
    val text: String?,
    val subject: String?,
    val streams: List<Uri>,
    /** Intent MIME type when it is specific (not a wildcard). */
    val mimeHint: String?,
)

sealed interface ShareDraft {
    data class Link(val normalized: UrlNormalizer.Normalized, val type: ItemType, val siteName: String?) : ShareDraft
    data object Note : ShareDraft
    data class Files(val files: List<FileCandidate>, val skipped: Int) : ShareDraft
}

enum class ShareStage { Loading, Ready, Saving, Saved, Failed }

enum class ShareError { NOTHING_TO_SAVE, SAVE_FAILED, FILES_UNREADABLE }

data class SaveSummary(
    val savedCount: Int,
    val skippedCount: Int,
    val updatedExisting: Boolean,
    val collectionNames: List<String>,
)

data class ShareUiState(
    val stage: ShareStage = ShareStage.Loading,
    val error: ShareError? = null,
    val draft: ShareDraft? = null,
    val title: String = "",
    val domain: String? = null,
    val description: String? = null,
    val thumbnail: String? = null,
    val metadataLoading: Boolean = false,
    /** The details lookup failed for a reason that may pass, such as no internet. */
    val metadataOffline: Boolean = false,
    val duplicate: SavedItem? = null,
    val note: String = "",
    val favorite: Boolean = false,
    val collections: List<CollectionSummary> = emptyList(),
    val selectedCollectionIds: Set<String> = emptySet(),
    val creatingCollection: Boolean = false,
    val newCollectionName: String = "",
    val tags: List<String> = emptyList(),
    val tagInput: String = "",
    val tagSuggestions: List<String> = emptyList(),
    val summary: SaveSummary? = null,
) {
    val canSave: Boolean
        get() = stage == ShareStage.Ready && (draft !is ShareDraft.Note || note.isNotBlank())
}
