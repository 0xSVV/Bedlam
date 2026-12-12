package ru.shapovalov.bedlam.feature.appselection.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.tooling.preview.Preview
import ru.shapovalov.bedlam.core.appfilter.domain.model.AppFilterMode
import ru.shapovalov.bedlam.core.appfilter.domain.model.InstalledApp
import ru.shapovalov.bedlam.ui.theme.BedlamTheme
import ru.shapovalov.bedlam.ui.theme.spacing

@Preview(name = "Light", showBackground = true, widthDp = 360)
@Preview(
    name = "Dark",
    showBackground = true,
    widthDp = 360,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
private annotation class AppSelectionPartPreviews

@Preview(name = "Light", showBackground = true, widthDp = 360, heightDp = 320)
@Preview(
    name = "Dark",
    showBackground = true,
    widthDp = 360,
    heightDp = 320,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
private annotation class AppSelectionBodyPreviews

@Composable
private fun AppSelectionPreview(content: @Composable () -> Unit) {
    BedlamTheme {
        Surface(color = MaterialTheme.colorScheme.background, content = content)
    }
}

@Composable
private fun TopBarPreview(searchVisible: Boolean, query: String, showSearchButton: Boolean) {
    AppSelectionPreview {
        AppSelectionTopBar(
            searchVisible = searchVisible,
            query = query,
            onQueryChange = {},
            onToggleSearch = {},
            onCloseSearch = {},
            onBack = {},
            showSearchButton = showSearchButton,
            focusRequester = remember { FocusRequester() },
        )
    }
}

@AppSelectionPartPreviews
@Composable
private fun AppSelectionTopBarPreview() {
    TopBarPreview(searchVisible = false, query = "", showSearchButton = true)
}

@AppSelectionPartPreviews
@Composable
private fun AppSelectionTopBarSearchPreview() {
    TopBarPreview(searchVisible = true, query = "browser", showSearchButton = true)
}

@Composable
private fun ModeChoicesPreview(selected: AppFilterMode?) {
    AppSelectionPreview {
        ModeChoices(
            selected = selected,
            onSelect = {},
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = MaterialTheme.spacing.large,
                    vertical = MaterialTheme.spacing.small,
                ),
        )
    }
}

@AppSelectionPartPreviews
@Composable
private fun ModeChoicesLoadingPreview() {
    ModeChoicesPreview(selected = null)
}

@AppSelectionPartPreviews
@Composable
private fun ModeChoicesAllowlistPreview() {
    ModeChoicesPreview(selected = AppFilterMode.Allowlist)
}

@AppSelectionBodyPreviews
@Composable
private fun AppSelectionLoadingPreview() {
    AppSelectionPreview { LoadingBox() }
}

@AppSelectionPartPreviews
@Composable
private fun AppsListSectionPreview() {
    val spacing = MaterialTheme.spacing
    val apps = listOf(
        InstalledApp(packageName = "org.mozilla.firefox", label = "Firefox", isSystem = false),
        InstalledApp(packageName = "org.telegram.messenger", label = "Telegram", isSystem = false),
        InstalledApp(packageName = "com.spotify.music", label = "Spotify", isSystem = false),
    )
    AppSelectionPreview {
        Column(modifier = Modifier.fillMaxWidth()) {
            AppsSectionHeader(
                selectedCount = 1,
                selectedOnly = false,
                onToggleSelectedOnly = {},
                onClear = {},
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.large, vertical = spacing.xSmall),
            )
            apps.forEachIndexed { index, app ->
                AppListRow(
                    app = app,
                    icon = null,
                    isSelected = index == 0,
                    onToggle = {},
                )
            }
        }
    }
}
