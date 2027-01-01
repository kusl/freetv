package io.github.kusl.freetv.ui

import android.content.Context
import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.kusl.freetv.AppContainer
import io.github.kusl.freetv.R
import io.github.kusl.freetv.catalog.CatalogItem
import io.github.kusl.freetv.catalog.CatalogKind
import io.github.kusl.freetv.playlist.Channel
import java.util.Locale

private enum class HomeTab(@StringRes val title: Int, @DrawableRes val icon: Int) {
    Browse(R.string.browse, R.drawable.ic_tv),
    Favorites(R.string.favorite, R.drawable.ic_favorite),
    Links(R.string.add_link, R.drawable.ic_link),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    container: AppContainer,
    onOpenCatalog: (CatalogItem) -> Unit,
    onOpenChannel: (List<Channel>, Channel) -> Unit,
    onOpenSettings: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(HomeTab.Browse) }
    val snackbar = remember { SnackbarHostState() }
    NavigationSuiteScaffold(
        navigationSuiteItems = {
            HomeTab.entries.forEach { entry ->
                item(
                    selected = entry == tab,
                    onClick = { tab = entry },
                    icon = { Icon(painterResource(entry.icon), null, Modifier.size(24.dp)) },
                    label = { Text(stringResource(entry.title)) },
                )
            }
        },
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(if (tab == HomeTab.Browse) R.string.app_name else tab.title)) },
                    actions = {
                        CastButton(container.castAvailable)
                        IconAction(R.drawable.ic_settings, R.string.settings, onOpenSettings)
                    },
                )
            },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            Box(Modifier.padding(padding)) {
                when (tab) {
                    HomeTab.Browse -> BrowseTab(onOpenCatalog)
                    HomeTab.Favorites -> FavoritesTab(container.library, snackbar, onOpenChannel)
                    HomeTab.Links -> LinksTab(container.library, snackbar, onOpenChannel)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BrowseTab(onOpen: (CatalogItem) -> Unit) {
    var kind by rememberSaveable { mutableStateOf(CatalogKind.Country) }
    var query by rememberSaveable(kind) { mutableStateOf("") }
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val entries = remember(kind, configuration) { kind.items.map { it to searchKeys(context, it) } }
    val visible = remember(entries, query) {
        val term = searchKey(query)
        entries.filter { (_, keys) -> keys.any { term in it } }.map { it.first }
    }
    Column {
        PrimaryScrollableTabRow(selectedTabIndex = kind.ordinal, edgePadding = 8.dp) {
            CatalogKind.entries.forEach { entry ->
                Tab(
                    selected = entry == kind,
                    onClick = { kind = entry },
                    text = { Text(stringResource(entry.title)) },
                )
            }
        }
        SearchField(
            query = query,
            hint = kind.searchHint,
            onChange = { query = it },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        LazyVerticalGrid(
            columns = GridCells.Adaptive(260.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            items(visible, key = { "${it.kind}/${it.code}" }) { item ->
                ListItem(
                    content = { Text(stringResource(item.title)) },
                    leadingContent = { CatalogBadge(item) },
                    onClick = { onOpen(item) },
                )
            }
        }
    }
}

@Composable
private fun CatalogBadge(item: CatalogItem) {
    Box(Modifier.size(48.dp, 40.dp), contentAlignment = Alignment.Center) {
        if (item.icon != null) {
            Icon(painterResource(item.icon), null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
        } else {
            val style = when (item.kind) {
                CatalogKind.Country -> MaterialTheme.typography.headlineMedium
                else -> MaterialTheme.typography.labelLarge
            }
            Text(item.badge, style = style, color = MaterialTheme.colorScheme.primary, maxLines = 1)
        }
    }
}

private fun searchKeys(context: Context, item: CatalogItem): List<String> {
    val english = context.createConfigurationContext(Configuration().apply { setLocale(Locale.ENGLISH) })
    return listOf(searchKey(context.getString(item.title)), searchKey(english.getString(item.title)))
}
