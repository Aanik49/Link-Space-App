package com.linkspace.app.feature.library

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Article
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.ui.graphics.vector.ImageVector
import com.linkspace.app.R
import com.linkspace.app.domain.model.ItemType

fun iconFor(type: ItemType): ImageVector = when (type) {
    ItemType.LINK -> Icons.Outlined.Language
    ItemType.ARTICLE -> Icons.Outlined.Article
    ItemType.YOUTUBE -> Icons.Outlined.PlayCircleOutline
    ItemType.SOCIAL -> Icons.Outlined.Tag
    ItemType.IMAGE -> Icons.Outlined.Image
    ItemType.PDF -> Icons.Outlined.PictureAsPdf
    ItemType.FILE -> Icons.Outlined.InsertDriveFile
    ItemType.NOTE -> Icons.Outlined.StickyNote2
}

@StringRes
fun labelFor(type: ItemType): Int = when (type) {
    ItemType.LINK -> R.string.item_type_link
    ItemType.ARTICLE -> R.string.item_type_article
    ItemType.YOUTUBE -> R.string.item_type_youtube
    ItemType.SOCIAL -> R.string.item_type_social
    ItemType.IMAGE -> R.string.item_type_image
    ItemType.PDF -> R.string.item_type_pdf
    ItemType.FILE -> R.string.item_type_file
    ItemType.NOTE -> R.string.item_type_note
}

@StringRes
fun labelFor(filter: com.linkspace.app.domain.library.ContentFilter): Int = when (filter) {
    com.linkspace.app.domain.library.ContentFilter.ALL -> R.string.filter_all
    com.linkspace.app.domain.library.ContentFilter.LINKS -> R.string.filter_links
    com.linkspace.app.domain.library.ContentFilter.VIDEOS -> R.string.filter_videos
    com.linkspace.app.domain.library.ContentFilter.IMAGES -> R.string.filter_images
    com.linkspace.app.domain.library.ContentFilter.ARTICLES -> R.string.filter_articles
    com.linkspace.app.domain.library.ContentFilter.PDFS -> R.string.filter_pdfs
    com.linkspace.app.domain.library.ContentFilter.NOTES -> R.string.filter_notes
}

@StringRes
fun labelFor(sort: com.linkspace.app.domain.library.SortOrder): Int = when (sort) {
    com.linkspace.app.domain.library.SortOrder.RECENTLY_SAVED -> R.string.sort_recently_saved
    com.linkspace.app.domain.library.SortOrder.OLDEST -> R.string.sort_oldest
    com.linkspace.app.domain.library.SortOrder.ALPHABETICAL -> R.string.sort_alphabetical
    com.linkspace.app.domain.library.SortOrder.RECENTLY_OPENED -> R.string.sort_recently_opened
    com.linkspace.app.domain.library.SortOrder.RECENTLY_MODIFIED -> R.string.sort_recently_modified
}

@StringRes
fun titleFor(scope: com.linkspace.app.domain.model.LibraryScope): Int = when (scope) {
    com.linkspace.app.domain.model.LibraryScope.All -> R.string.scope_all
    com.linkspace.app.domain.model.LibraryScope.Favorites -> R.string.scope_favorites
    com.linkspace.app.domain.model.LibraryScope.Recent -> R.string.scope_recent
    com.linkspace.app.domain.model.LibraryScope.Unorganized -> R.string.scope_unorganized
    com.linkspace.app.domain.model.LibraryScope.Archived -> R.string.scope_archived
    is com.linkspace.app.domain.model.LibraryScope.Collection -> R.string.collection_edit
}
