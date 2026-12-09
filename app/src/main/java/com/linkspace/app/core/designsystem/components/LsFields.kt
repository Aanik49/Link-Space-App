package com.linkspace.app.core.designsystem.components

import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import com.linkspace.app.core.designsystem.theme.LinkSpaceTheme

@Composable
fun lsFieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = MaterialTheme.colorScheme.surface,
    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
    disabledContainerColor = MaterialTheme.colorScheme.surface,
    focusedIndicatorColor = MaterialTheme.colorScheme.primary,
    unfocusedIndicatorColor = LinkSpaceTheme.colors.border,
)

@Composable
fun lsChipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = LinkSpaceTheme.colors.elevated,
    selectedLabelColor = MaterialTheme.colorScheme.primary,
)
