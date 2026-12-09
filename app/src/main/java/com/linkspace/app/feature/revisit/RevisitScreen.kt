package com.linkspace.app.feature.revisit

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.linkspace.app.R
import com.linkspace.app.core.designsystem.components.LsEmptyState
import com.linkspace.app.core.designsystem.components.LsScreenHeader
import com.linkspace.app.core.designsystem.theme.Spacing

/** Revisit has no data source until items can be opened, so it is empty by definition. */
@Composable
fun RevisitScreen(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().padding(Spacing.screen)) {
        LsScreenHeader(
            title = stringResource(R.string.revisit_title),
            subtitle = stringResource(R.string.revisit_subtitle),
        )
        LsEmptyState(
            icon = Icons.Outlined.History,
            title = stringResource(R.string.revisit_empty_title),
            message = stringResource(R.string.revisit_empty_body),
        )
    }
}
