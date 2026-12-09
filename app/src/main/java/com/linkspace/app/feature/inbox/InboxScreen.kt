package com.linkspace.app.feature.inbox

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.linkspace.app.R
import com.linkspace.app.feature.browser.BrowserScreen

/** The Inbox is the browser over every saved item (scope "all"). */
@Composable
fun InboxScreen(onOpenItem: (String) -> Unit, modifier: Modifier = Modifier) {
    BrowserScreen(
        title = stringResource(R.string.inbox_title),
        subtitle = stringResource(R.string.inbox_subtitle),
        onOpenItem = onOpenItem,
        onLeave = {},
        modifier = modifier,
    )
}
