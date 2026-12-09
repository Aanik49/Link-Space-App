package com.linkspace.app.feature.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.linkspace.app.BuildConfig
import com.linkspace.app.R
import com.linkspace.app.core.designsystem.components.LsCard
import com.linkspace.app.core.designsystem.components.LsScreenHeader
import com.linkspace.app.core.designsystem.theme.LinkSpaceTheme
import com.linkspace.app.core.designsystem.theme.AccentAmber
import com.linkspace.app.core.designsystem.theme.AccentBlue
import com.linkspace.app.core.designsystem.theme.DayBackground
import com.linkspace.app.core.designsystem.theme.DaySurface
import com.linkspace.app.core.designsystem.theme.DayTextSecondary
import com.linkspace.app.core.designsystem.theme.NightBackground
import com.linkspace.app.core.designsystem.theme.NightSurface
import com.linkspace.app.core.designsystem.theme.NightTextSecondary
import com.linkspace.app.core.designsystem.theme.Spacing
import com.linkspace.app.domain.model.ThemeMode
import com.linkspace.app.domain.model.ViewMode

@Composable
fun ProfileScreen(onOpenSettings: () -> Unit, onOpenData: () -> Unit, onOpenPrivacy: () -> Unit, modifier: Modifier = Modifier, viewModel: ProfileViewModel = hiltViewModel()) {
    val prefs by viewModel.uiState.collectAsStateWithLifecycle()
    val stats by viewModel.stats.collectAsStateWithLifecycle()
    var confirm by remember { mutableStateOf<Confirm?>(null) }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Spacing.screen),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        LsScreenHeader(title = stringResource(R.string.profile_title))

        AccountHero()

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
            StatTile(stats.items, stringResource(R.string.profile_stat_saved), Modifier.weight(1f), AccentBlue)
            StatTile(stats.collections, stringResource(R.string.profile_stat_collections), Modifier.weight(1f), LinkSpaceTheme.colors.success)
            StatTile(stats.tags, stringResource(R.string.profile_stat_tags), Modifier.weight(1f), AccentAmber)
        }

        SectionLabel(stringResource(R.string.profile_section_appearance))
        LsCard {
            Text(stringResource(R.string.profile_theme), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Row(Modifier.fillMaxWidth().padding(top = Spacing.md), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                OptionTile(prefs.themeMode == ThemeMode.DARK, stringResource(R.string.theme_dark), { viewModel.setThemeMode(ThemeMode.DARK) }, Modifier.weight(1f)) {
                    ThemeSwatch(NightBackground, NightSurface, NightTextSecondary)
                }
                OptionTile(prefs.themeMode == ThemeMode.LIGHT, stringResource(R.string.theme_light), { viewModel.setThemeMode(ThemeMode.LIGHT) }, Modifier.weight(1f)) {
                    ThemeSwatch(DayBackground, DaySurface, DayTextSecondary)
                }
                OptionTile(prefs.themeMode == ThemeMode.SYSTEM, stringResource(R.string.theme_system), { viewModel.setThemeMode(ThemeMode.SYSTEM) }, Modifier.weight(1f)) {
                    Row(Modifier.matchParentSize()) {
                        Box(Modifier.weight(1f).fillMaxHeight()) { ThemeSwatch(NightBackground, NightSurface, NightTextSecondary) }
                        Box(Modifier.weight(1f).fillMaxHeight()) { ThemeSwatch(DayBackground, DaySurface, DayTextSecondary) }
                    }
                }
            }
            Text(
                stringResource(R.string.profile_layout),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = Spacing.xl),
            )
            Row(Modifier.fillMaxWidth().padding(top = Spacing.md), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                OptionTile(prefs.viewMode == ViewMode.GRID, stringResource(R.string.view_grid), { viewModel.setViewMode(ViewMode.GRID) }, Modifier.weight(1f)) { LayoutSwatch(grid = true) }
                OptionTile(prefs.viewMode == ViewMode.LIST, stringResource(R.string.view_list), { viewModel.setViewMode(ViewMode.LIST) }, Modifier.weight(1f)) { LayoutSwatch(grid = false) }
            }
        }

        SectionLabel(stringResource(R.string.profile_section_notifications))
        SettingGroup {
            SettingRow(
                Icons.Outlined.NotificationsActive, stringResource(R.string.profile_reminders_entry),
                subtitle = stringResource(R.string.profile_reminders_entry_body), onClick = onOpenSettings, tint = AccentAmber,
            )
        }

        SectionLabel(stringResource(R.string.profile_section_privacy))
        SettingGroup {
            SettingRow(
                Icons.Outlined.Storage, stringResource(R.string.data_title), subtitle = stringResource(R.string.data_entry_body),
                onClick = onOpenData, tint = AccentBlue,
            )
            RowDivider()
            SettingRow(
                Icons.Outlined.PrivacyTip, stringResource(R.string.data_privacy_policy), subtitle = stringResource(R.string.data_privacy_policy_body),
                onClick = onOpenPrivacy, tint = LinkSpaceTheme.colors.success,
            )
            RowDivider()
            CrashReportsRow()
        }

        AccountActions(onConfirm = { confirm = it })

        SectionLabel(stringResource(R.string.profile_section_about))
        SettingGroup {
            SettingRow(Icons.Outlined.Info, stringResource(R.string.app_name), subtitle = stringResource(R.string.profile_version, BuildConfig.VERSION_NAME), tint = LinkSpaceTheme.colors.success)
        }
    }

    AccountDialogs(confirm = confirm, onDismiss = { confirm = null })
}
