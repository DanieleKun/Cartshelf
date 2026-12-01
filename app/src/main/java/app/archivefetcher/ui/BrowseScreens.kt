package app.archivefetcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.archivefetcher.R
import app.archivefetcher.addon.CatalogCategory
import app.archivefetcher.addon.CatalogConsole
import app.archivefetcher.data.UpdateInfo

/** The app's mark: a violet cartridge with the download arrow on its label. */
@Composable
fun BrandMark(size: Dp = 40.dp) {
    Box(
        Modifier.size(size * 0.86f, size).background(Palette.Accent, ConsoleLabels.cartridgeShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(AppIcons.Download, contentDescription = null, tint = Palette.OnAccent, modifier = Modifier.size(size * 0.55f))
    }
}

/**
 * Explore: a search box, then one shelf per maker with its consoles as cartridges. A console is one tap away; the
 * shelves scroll sideways, so even a small square screen shows several makers at once.
 */
@Composable
fun CategoriesScreen(vm: MainViewModel) {
    val context = LocalContext.current
    val catalog by vm.catalog.collectAsState()
    val indexed by vm.indexed.collectAsState()
    val consoleCount = remember(catalog) { catalog.categories.sumOf { it.consoles.size } }
    val indexedCount = remember(catalog, indexed) { catalog.categories.sumOf { c -> c.consoles.count { it.info.id in indexed } } }
    val first = remember { FocusRequester() }
    // At a cold start the window gets input focus a moment after the first frame; asking earlier is lost.
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(catalog.isEmpty, windowFocused) { if (windowFocused) first.requestFocusWhenReady() }
    // Every return to the home screen may look for a new version; the checker keeps the requests rare.
    LifecycleResumeEffect(Unit) {
        vm.checkForUpdate()
        onPauseOrDispose { }
    }
    // Landscape screens are short: the search box sits next to the name instead of under it.
    val searchBeside = LocalAppLayout.current.wide && !catalog.isEmpty

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "header") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BrandMark(36.dp)
                Column {
                    Text(stringResource(R.string.app_name), style = AppType.Display, maxLines = 1)
                    Text(
                        if (catalog.isEmpty) stringResource(R.string.home_subtitle_empty)
                        else pluralStringResource(R.plurals.consoles_count, consoleCount, consoleCount),
                        style = AppType.Caption,
                        maxLines = 1,
                    )
                }
                if (searchBeside) {
                    Box(Modifier.weight(1f).padding(start = 12.dp)) {
                        SearchLauncher(indexedCount, consoleCount, first) { vm.openTab(Tab.Search) }
                    }
                }
            }
        }
        vm.updateInfo?.let { info ->
            item(key = "update") { UpdateBanner(info, onOpen = { openLink(context, info.url) }, onDismiss = { vm.dismissUpdate() }) }
        }
        if (catalog.isEmpty) {
            item(key = "empty") {
                EmptyState(
                    AppIcons.Puzzle,
                    stringResource(R.string.empty_catalog_title),
                    stringResource(R.string.empty_catalog_body),
                    action = stringResource(R.string.add_addon),
                    onAction = { vm.open(Screen.Addons) },
                    actionFocus = first,
                    fillScreen = false,
                )
            }
            return@LazyColumn
        }
        if (!searchBeside) item(key = "search") { SearchLauncher(indexedCount, consoleCount, first) { vm.openTab(Tab.Search) } }
        items(catalog.categories, key = { it.id }) { category ->
            Shelf(category, indexed) { vm.open(Screen.Console(it.info.id)) }
        }
    }
}

/** One maker: its name, then its consoles side by side on a shelf. */
@Composable
private fun Shelf(category: CatalogCategory, indexed: Set<String>, onOpen: (CatalogConsole) -> Unit) {
    val color = ConsoleLabels.colorOf(category.id)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(8.dp).background(color, CircleShape))
            Text(category.name, style = AppType.Heading, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Text(
                pluralStringResource(R.plurals.consoles_count, category.consoles.size, category.consoles.size),
                style = AppType.Caption.copy(color = Palette.TextFaint),
                maxLines = 1,
            )
        }
        Column {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp)) {
                items(category.consoles, key = { it.info.id }) { console ->
                    CartridgeTile(console, color, console.info.id in indexed) { onOpen(console) }
                }
            }
            // The plank the cartridges stand on.
            Box(Modifier.fillMaxWidth().height(4.dp).background(Palette.SurfaceHigh, RoundedCornerShape(2.dp)))
        }
    }
}

/** A console as a cartridge: the maker's colour on the label strip, the short name big, the full name below. */
@Composable
private fun CartridgeTile(console: CatalogConsole, color: Color, searchable: Boolean, onClick: () -> Unit) {
    val info = console.info
    FocusSurface(
        onClick,
        Modifier.width(CARTRIDGE_WIDTH).height(CARTRIDGE_HEIGHT),
        idleColor = lerp(Palette.Surface, color, 0.10f),
        shape = ConsoleLabels.cartridgeShape,
    ) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().height(7.dp).background(color))
            Column(Modifier.fillMaxSize().padding(horizontal = 9.dp, vertical = 8.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Text(
                    ConsoleLabels.label(info.id, info.name),
                    color = Palette.Text,
                    fontFamily = BrandFont,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                )
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(ConsoleLabels.shortName(info.name), style = AppType.Caption.copy(color = Palette.TextDim), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (searchable) Box(Modifier.size(5.dp).background(Palette.Success, CircleShape))
                }
            }
        }
    }
}

private const val MAX_NOTES_LINES = 6

/** A newer version is on GitHub, with what is new in it: open its page to download it, or hide the notice for that version. */
@Composable
private fun UpdateBanner(info: UpdateInfo, onOpen: () -> Unit, onDismiss: () -> Unit) {
    Panel(border = Palette.Accent.copy(alpha = 0.45f), spacing = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(AppIcons.Download, contentDescription = null, tint = Palette.Accent, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.update_title, info.version), style = AppType.Label)
                Text(stringResource(R.string.update_body), style = AppType.Caption)
            }
        }
        if (info.notes.isNotBlank()) {
            Text(info.notes, style = AppType.Caption, maxLines = MAX_NOTES_LINES, overflow = TextOverflow.Ellipsis)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppButton(stringResource(R.string.update_later), onDismiss, Modifier.weight(1f))
            AppButton(stringResource(R.string.update_open), onOpen, Modifier.weight(1f), highlighted = true, icon = AppIcons.Forward)
        }
    }
}

/** Looks like a search field; opens the Search section, where the real field is. */
@Composable
private fun SearchLauncher(indexed: Int, total: Int, focus: FocusRequester, onClick: () -> Unit) {
    FocusSurface(onClick, Modifier.fillMaxWidth(), focusRequester = focus, cornerRadius = 18, idleColor = Palette.SurfaceHigh) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(AppIcons.Search, contentDescription = null, tint = Palette.Accent, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.search_hint_all), style = AppType.Label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (indexed >= total) stringResource(R.string.home_search_ready)
                    else stringResource(R.string.home_search_partial, indexed, total),
                    style = AppType.Caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private val CARTRIDGE_WIDTH = 104.dp
private val CARTRIDGE_HEIGHT = 120.dp
