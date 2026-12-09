package com.linkspace.app.core.designsystem.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.linkspace.app.core.designsystem.theme.LinkSpaceTheme
import com.linkspace.app.core.designsystem.theme.Spacing

/** Bordered surface card. Pass [onClick] to make it tappable; the ripple stays inside the shape. */
@Composable
fun LsCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    elevated: Boolean = false,
    contentPadding: androidx.compose.foundation.layout.PaddingValues = androidx.compose.foundation.layout.PaddingValues(Spacing.lg),
    content: @Composable ColumnScope.() -> Unit,
) {
    val color = if (elevated) LinkSpaceTheme.colors.elevated else MaterialTheme.colorScheme.surface
    val border = BorderStroke(1.dp, LinkSpaceTheme.colors.border)
    val inner: @Composable () -> Unit = {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = MaterialTheme.shapes.medium,
            color = color,
            border = border,
            shadowElevation = 2.dp,
            content = inner,
        )
    } else {
        Surface(
            modifier = modifier,
            shape = MaterialTheme.shapes.medium,
            color = color,
            border = border,
            shadowElevation = 2.dp,
            content = inner,
        )
    }
}
