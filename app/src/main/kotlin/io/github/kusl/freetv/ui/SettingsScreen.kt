package io.github.kusl.freetv.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.kusl.freetv.AppContainer
import io.github.kusl.freetv.BuildConfig
import io.github.kusl.freetv.R
import io.github.kusl.freetv.data.Settings
import io.github.kusl.freetv.data.ThemeMode
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(container: AppContainer, onBack: () -> Unit, onOpenLogs: () -> Unit) {
    val settings by container.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    fun update(next: Settings) {
        scope.launch { container.settingsRepository.update(next) }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = { IconAction(R.drawable.ic_arrow_left, R.string.navigate_up, onBack) },
            )
        },
    ) { padding ->
        Column(Modifier.verticalScroll(rememberScrollState()).padding(padding)) {
            SectionTitle(R.string.theme)
            Row(Modifier.padding(horizontal = PagePadding), Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { mode ->
                    FilterChip(
                        selected = settings.theme == mode,
                        onClick = { update(settings.copy(theme = mode)) },
                        label = { Text(stringResource(mode.label)) },
                    )
                }
            }
            SectionTitle(R.string.playback)
            SwitchRow(R.string.background_playback, R.string.background_playback_text, settings.backgroundPlayback) {
                update(settings.copy(backgroundPlayback = it))
            }
            if (container.castAvailable) {
                SwitchRow(R.string.always_relay, R.string.always_relay_text, settings.alwaysRelay) {
                    update(settings.copy(alwaysRelay = it))
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            LinkRow(R.string.logs, R.string.logs_text, onOpenLogs)
            SectionTitle(R.string.text_about)
            About()
        }
    }
}

private val ThemeMode.label: Int
    get() = when (this) {
        ThemeMode.System -> R.string.theme_system
        ThemeMode.Light -> R.string.theme_light
        ThemeMode.Dark -> R.string.theme_dark
    }

@Composable
private fun About() {
    val links = LocalUriHandler.current
    val source = "https://github.com/kusl/freetv"
    ListItem(
        content = { Text(stringResource(R.string.app_name)) },
        supportingContent = { Text(BuildConfig.VERSION_NAME) },
    )
    Text(
        stringResource(R.string.about_credit),
        Modifier.padding(horizontal = PagePadding, vertical = 8.dp),
        style = MaterialTheme.typography.bodyMedium,
    )
    LinkRow(R.string.source_code, null) { links.openUri(source) }
    LinkRow(R.string.license, null) { links.openUri("$source/blob/master/LICENSE") }
    LinkRow(R.string.about2, null) { links.openUri("$source/issues/new") }
    LinkRow(R.string.report_channel, null) { links.openUri("https://github.com/iptv-org/iptv/issues/new/choose") }
}

@Composable
private fun SectionTitle(@StringRes title: Int) {
    Text(
        stringResource(title),
        Modifier.padding(PagePadding, PagePadding, PagePadding, 8.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun SwitchRow(@StringRes title: Int, @StringRes text: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        modifier = Modifier.toggleable(checked, role = Role.Switch, onValueChange = onChange),
        content = { Text(stringResource(title)) },
        supportingContent = { Text(stringResource(text)) },
        trailingContent = { Switch(checked, onCheckedChange = null) },
    )
}

@Composable
private fun LinkRow(@StringRes title: Int, @StringRes text: Int?, onClick: () -> Unit) {
    ListItem(
        onClick = onClick,
        content = { Text(stringResource(title)) },
        supportingContent = text?.let { { Text(stringResource(it)) } },
    )
}
