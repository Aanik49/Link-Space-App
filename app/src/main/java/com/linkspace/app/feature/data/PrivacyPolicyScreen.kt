package com.linkspace.app.feature.data

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.linkspace.app.R
import com.linkspace.app.core.designsystem.components.LsCard
import com.linkspace.app.core.designsystem.theme.Spacing

private val sections = listOf(
    R.string.privacy_h_summary to R.string.privacy_b_summary,
    R.string.privacy_h_local to R.string.privacy_b_local,
    R.string.privacy_h_guest to R.string.privacy_b_guest,
    R.string.privacy_h_signin to R.string.privacy_b_signin,
    R.string.privacy_h_web to R.string.privacy_b_web,
    R.string.privacy_h_crash to R.string.privacy_b_crash,
    R.string.privacy_h_permissions to R.string.privacy_b_permissions,
    R.string.privacy_h_export to R.string.privacy_b_export,
    R.string.privacy_h_delete to R.string.privacy_b_delete,
    R.string.privacy_h_sharing to R.string.privacy_b_sharing,
)

/** The policy text lives in strings.xml so it ships with the app and works offline. */
@Composable
fun PrivacyPolicyScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize()) {
        SubScreenBar(stringResource(R.string.privacy_title), onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Spacing.screen).padding(bottom = Spacing.xxl),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Text(stringResource(R.string.privacy_updated), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            sections.forEach { (titleRes, bodyRes) ->
                LsCard {
                    Text(stringResource(titleRes), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.semantics { heading() })
                    Text(stringResource(bodyRes), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = Spacing.sm))
                }
            }
        }
    }
}
