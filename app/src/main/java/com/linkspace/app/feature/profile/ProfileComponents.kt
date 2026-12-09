package com.linkspace.app.feature.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.linkspace.app.core.designsystem.components.LsCard
import com.linkspace.app.core.designsystem.theme.LinkSpaceTheme
import com.linkspace.app.core.designsystem.theme.Spacing

@Composable
internal fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = Spacing.xs, top = Spacing.sm),
    )
}

/** Round avatar: the Google photo when there is one, otherwise the first letter, otherwise a person icon. */
@Composable
internal fun Avatar(photoUrl: String?, initial: Char?, modifier: Modifier = Modifier) {
    val ring = MaterialTheme.colorScheme.primary
    Box(
        modifier.size(76.dp).clip(CircleShape).background(ring.copy(alpha = 0.18f)),
        contentAlignment = Alignment.Center,
    ) {
        when {
            photoUrl != null -> AsyncImage(photoUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(76.dp))
            initial != null -> Text(initial.uppercase(), style = MaterialTheme.typography.headlineMedium, color = ring, fontWeight = FontWeight.SemiBold)
            else -> Icon(Icons.Outlined.Person, contentDescription = null, tint = ring, modifier = Modifier.size(38.dp))
        }
    }
}

@Composable
internal fun StatusChip(text: String, tint: Color, modifier: Modifier = Modifier) {
    Surface(modifier, shape = CircleShape, color = tint.copy(alpha = 0.16f)) {
        Row(Modifier.padding(horizontal = Spacing.md, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(tint))
            Text(text, style = MaterialTheme.typography.labelLarge, color = tint)
        }
    }
}

@Composable
internal fun StatTile(value: Int, label: String, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.primary) {
    LsCard(modifier, contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = Spacing.lg, horizontal = Spacing.md)) {
        Text(value.toString(), style = MaterialTheme.typography.headlineSmall, color = tint, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Icon, title, optional line of detail and an optional control on the right. The whole row is the tap target when [onClick] is set. */
@Composable
internal fun SettingRow(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    tint: Color = MaterialTheme.colorScheme.primary,
    titleColor: Color = MaterialTheme.colorScheme.onSurface,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val tap = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    Row(
        modifier.fillMaxWidth().then(tap).heightIn(min = 64.dp).padding(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(tint.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = titleColor)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        when {
            trailing != null -> trailing()
            onClick != null -> Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A card holding rows separated by thin dividers. */
@Composable
internal fun SettingGroup(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    LsCard(modifier, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
        Column { content() }
    }
}

@Composable
internal fun RowDivider() = HorizontalDivider(Modifier.padding(start = 68.dp), color = LinkSpaceTheme.colors.border)

/** A selectable card with a small preview on top and a label under it. The selected one gets an accent border and a check. */
@Composable
internal fun OptionTile(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    preview: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.semantics { this.selected = selected; role = androidx.compose.ui.semantics.Role.RadioButton },
        shape = shape,
        color = if (selected) accent.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(if (selected) 2.dp else 1.dp, if (selected) accent else LinkSpaceTheme.colors.border),
    ) {
        Column(Modifier.padding(Spacing.sm), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Box(Modifier.fillMaxWidth().height(64.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp)), content = preview)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (selected) Icon(androidx.compose.material.icons.Icons.Filled.CheckCircle, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                Text(label, style = MaterialTheme.typography.labelLarge, color = if (selected) accent else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

/** Little app mock-up in one theme: a bar and two cards. */
@Composable
internal fun androidx.compose.foundation.layout.BoxScope.ThemeSwatch(background: Color, card: Color, text: Color) {
    Box(Modifier.matchParentSize().background(background))
    Column(Modifier.matchParentSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.fillMaxWidth(0.5f).height(6.dp).clip(CircleShape).background(text))
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.weight(1f)) {
            repeat(2) { Box(Modifier.weight(1f).fillMaxHeight().clip(androidx.compose.foundation.shape.RoundedCornerShape(4.dp)).background(card)) }
        }
    }
}

@Composable
internal fun androidx.compose.foundation.layout.BoxScope.LayoutSwatch(grid: Boolean) {
    val tint = MaterialTheme.colorScheme.primary
    Box(Modifier.matchParentSize().background(LinkSpaceTheme.colors.elevated))
    if (grid) {
        Column(Modifier.matchParentSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            repeat(2) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    repeat(2) { Box(Modifier.weight(1f).fillMaxHeight().clip(androidx.compose.foundation.shape.RoundedCornerShape(4.dp)).background(tint.copy(alpha = 0.55f))) }
                }
            }
        }
    } else {
        Column(Modifier.matchParentSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            repeat(3) { Box(Modifier.fillMaxWidth().weight(1f).clip(androidx.compose.foundation.shape.RoundedCornerShape(4.dp)).background(tint.copy(alpha = 0.55f))) }
        }
    }
}
