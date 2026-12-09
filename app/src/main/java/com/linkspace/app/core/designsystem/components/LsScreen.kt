package com.linkspace.app.core.designsystem.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.linkspace.app.core.designsystem.theme.Spacing
import com.linkspace.app.core.ui.ListUiState

@Composable
fun LsScreenHeader(title: String, modifier: Modifier = Modifier, subtitle: String? = null) {
    Column(modifier = modifier.padding(bottom = Spacing.lg)) {
        Text(
            title,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.semantics { heading() },
        )
        if (subtitle != null) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Spacing.xs),
            )
        }
    }
}

/** Standard screen body: header, then loading / empty / error / content. */
@Composable
fun <T> LsListScreen(
    title: String,
    state: ListUiState<T>,
    onRetry: () -> Unit,
    empty: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    content: @Composable (items: List<T>) -> Unit,
) {
    Column(modifier.fillMaxSize().padding(horizontal = Spacing.screen).padding(top = Spacing.screen)) {
        LsScreenHeader(title = title, subtitle = subtitle)
        when (state) {
            ListUiState.Loading -> LsLoadingState()
            ListUiState.Empty -> empty()
            ListUiState.Error -> LsErrorState(onRetry = onRetry)
            is ListUiState.Content -> content(state.items)
        }
    }
}
