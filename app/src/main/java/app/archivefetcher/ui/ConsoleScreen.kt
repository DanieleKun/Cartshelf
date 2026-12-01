package app.archivefetcher.ui

import app.archivefetcher.data.GameTitles
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.animation.togetherWith
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedContent
import android.widget.Toast
import android.content.Intent
import android.net.Uri
import android.view.InputDevice
import android.view.KeyEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.archivefetcher.R
import app.archivefetcher.addon.ConsoleInfo
import app.archivefetcher.data.FileFilters
import app.archivefetcher.data.GameEntry
import app.archivefetcher.data.RomFile
import app.archivefetcher.download.DownloadState
import app.archivefetcher.download.DownloadTask
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Resolves the console from the current catalog; it can vanish if its addon is removed while this screen is open. */
@Composable
fun ConsoleScreen(vm: MainViewModel, screen: Screen.Console) {
    val catalog by vm.catalog.collectAsState()
    val console = catalog.console(screen.consoleId)?.info
    if (console == null) {
        ScreenFrame(title = "", onBack = { vm.back() }) {
            EmptyState(AppIcons.Warning, stringResource(R.string.console_not_found), tint = Palette.Warning)
        }
    } else {
        ConsoleContent(vm, console)
    }
}

@Composable
private fun ConsoleContent(vm: MainViewModel, console: ConsoleInfo) {
    val context = LocalContext.current
    val tasks by vm.graph.downloads.tasks.collectAsState()
    var pendingDownload by remember { mutableStateOf<List<RomFile>?>(null) }
    val searchFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { searchFocus.requestFocusWhenReady() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            vm.setFolder(console, uri.toString())
            pendingDownload?.let { vm.enqueue(console, it) }
        }
        pendingDownload = null
    }

    val hasDestination = remember(vm.folderRevision, console) { vm.hasDestination(console) }
    val folderName by produceState<String?>(null, vm.folderRevision, console) {
        value = withContext(Dispatchers.IO) { vm.graph.folders.label(console.id, console.name) }
    }
    val doneHere = tasks.count { it.consoleName == console.name && it.state == DownloadState.Done }
    LaunchedEffect(console, vm.folderRevision, doneHere) { vm.refreshPresent(console) }

    val library = vm.library
    val visible = remember(library.files, vm.filters, vm.query, vm.present) { vm.visibleFiles(library.files) }
    val chosen = remember(library.files, vm.selected) { library.files.filter { it.key in vm.selected } }
    val taskByName = remember(tasks, console) {
        tasks.filter { it.consoleName == console.name }.associateBy { it.fileName }
    }

    val toggleAll = {
        if (vm.selected.isEmpty()) {
            vm.select(
                visible.files.filter {
                    !vm.isPresent(it) && taskByName[it.displayName]?.let { t -> t.isActive || t.state == DownloadState.Done } != true
                },
            )
        } else {
            vm.clearSelection()
        }
    }
    val download = {
        if (chosen.isNotEmpty()) {
            if (!hasDestination) {
                pendingDownload = chosen
                if (!launchFolderPicker(context, picker)) Toast.makeText(context, context.getString(R.string.library_no_picker), Toast.LENGTH_LONG).show()
            } else {
                vm.enqueue(console, chosen)
            }
        }
    }

    // Controller shortcuts: L1/R1 jump between initial letters, X search, Y select all, Start download, Select filters.
    val gridState = rememberLazyGridState()
    val jumper = remember { LetterJumper() }
    val scope = rememberCoroutineScope()
    val headers = headerCount(vm, library, visible)
    val gamepad = remember { hasGamepad() }

    val layout = LocalAppLayout.current
    val chooseFolder = {
        if (!launchFolderPicker(context, picker)) Toast.makeText(context, context.getString(R.string.library_no_picker), Toast.LENGTH_LONG).show()
    }
    val header: @Composable () -> Unit = {
        ConsoleHeader(console, visible.entries.size, library.loading, folderName, onBack = { vm.back() }, onFolder = chooseFolder)
    }
    val search: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextEntry(
                value = vm.query,
                onValueChange = { vm.query = it },
                hint = stringResource(R.string.search_hint),
                modifier = Modifier.weight(1f),
                focusRequester = searchFocus,
                icon = AppIcons.Search,
            )
            val activeFilters = vm.filters.activeCount
            IconAction(
                AppIcons.Filter,
                stringResource(R.string.filters),
                { vm.open(Screen.Filters) },
                badge = activeFilters.takeIf { it > 0 }?.toString(),
                highlighted = activeFilters > 0,
            )
        }
    }
    val hint: @Composable () -> Unit = {
        if (gamepad) {
            Text(
                stringResource(R.string.gamepad_hint),
                style = AppType.Caption.copy(color = Palette.TextFaint),
                maxLines = if (layout.wide) 3 else 1,
                overflow = TextOverflow.Clip,
                modifier = if (layout.wide) Modifier else Modifier.scrollIfLong(),
            )
        }
    }
    val list: @Composable () -> Unit = {
        Box(Modifier.fillMaxSize()) {
            when {
                library.error != null -> EmptyState(
                    AppIcons.CloudOff,
                    stringResource(R.string.console_error_title),
                    library.error,
                    tint = Palette.Danger,
                    action = stringResource(R.string.retry),
                    onAction = { vm.reloadLibrary() },
                )
                library.files.isEmpty() && library.loading -> LoadingState(
                    title = stringResource(R.string.console_loading_title),
                    detail = loadingDetail(library),
                    // Until the first collection arrives there is nothing to measure: show movement, not an empty bar.
                    progress = if (library.loaded > 0 && library.total > 0) library.loaded.toFloat() / library.total else null,
                    hint = stringResource(R.string.console_loading_hint),
                )
                library.files.isEmpty() && library.failedPacks.isNotEmpty() -> Column(
                    Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FailedPacksCard(library, vm::retryFailed, openOptions(vm))
                }
                library.files.isEmpty() -> EmptyState(
                    AppIcons.Gamepad,
                    stringResource(R.string.console_empty_title),
                    stringResource(R.string.no_packs),
                    tint = Palette.TextDim,
                )
                else -> FileList(vm, console, library, visible, taskByName, gridState, jumper)
            }
            // The letter just jumped to, shown big for a moment.
            androidx.compose.animation.AnimatedVisibility(jumper.shownLetter != null, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.Center)) {
                Text(
                    jumper.shownLetter?.toString().orEmpty(),
                    color = Palette.OnAccent,
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.background(Palette.Accent, RoundedCornerShape(20.dp)).padding(horizontal = 28.dp, vertical = 12.dp),
                )
            }
        }
    }
    val dock: @Composable () -> Unit = {
        ActionDock(
            visibleCount = visible.entries.size,
            selectedCount = chosen.size,
            selectedBytes = chosen.sumOf { it.size },
            stacked = layout.wide,
            onToggleAll = toggleAll,
            onLater = { if (chosen.isNotEmpty()) vm.addLater(console, chosen) },
            onDownload = download,
        )
    }

    Box(
        Modifier.fillMaxSize().onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (event.nativeKeyEvent.keyCode) {
                KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_PAGE_UP -> {
                    jumper.launch(scope) { jumper.jump(visible.entries, forward = false, headers, gridState) }
                    true
                }
                KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_PAGE_DOWN -> {
                    jumper.launch(scope) { jumper.jump(visible.entries, forward = true, headers, gridState) }
                    true
                }
                KeyEvent.KEYCODE_BUTTON_X -> {
                    scope.launch { searchFocus.requestFocusWhenReady() }
                    true
                }
                KeyEvent.KEYCODE_BUTTON_Y -> { toggleAll(); true }
                KeyEvent.KEYCODE_BUTTON_START -> { download(); true }
                KeyEvent.KEYCODE_BUTTON_SELECT -> { vm.open(Screen.Filters); true }
                else -> false
            }
        },
    ) {
        if (layout.wide) {
            // Landscape: the console, its filters and the actions on the left, the games on the right at full height.
            Row(Modifier.fillMaxSize().padding(6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(
                    Modifier.width(SIDE_PANEL_WIDTH).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // The top scrolls on its own when the window is low, so the actions below never get cut.
                    Column(
                        Modifier.weight(1f).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        header()
                        search()
                        QuickFilters(vm, wrap = true)
                        hint()
                    }
                    dock()
                }
                Box(Modifier.weight(1f).fillMaxHeight()) { list() }
            }
        } else {
            Column(
                Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(if (layout.short) 8.dp else 10.dp),
            ) {
                header()
                search()
                QuickFilters(vm, wrap = false)
                hint()
                Box(Modifier.weight(1f)) { list() }
                dock()
            }
        }
    }
}

/** Back, the console's name with what it holds and where its games go, and the button to choose that folder. */
@Composable
private fun ConsoleHeader(
    console: ConsoleInfo,
    games: Int,
    loading: Boolean,
    folderName: String?,
    onBack: () -> Unit,
    onFolder: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        IconAction(AppIcons.Back, stringResource(R.string.back), onBack)
        Column(Modifier.weight(1f)) {
            Text(
                ConsoleLabels.shortName(console.name),
                style = AppType.Title,
                maxLines = 1,
                overflow = TextOverflow.Clip,
                modifier = Modifier.scrollIfLong(),
            )
            val count = if (loading && games == 0) stringResource(R.string.console_loading_title)
            else pluralStringResource(R.plurals.games_count, games, games)
            val folder = folderName?.let { stringResource(R.string.folder_label, it) } ?: stringResource(R.string.folder_not_set)
            Text(
                "$count · $folder",
                style = AppType.Caption,
                maxLines = 1,
                overflow = TextOverflow.Clip,
                modifier = Modifier.scrollIfLong(),
            )
        }
        IconAction(AppIcons.Folder, stringResource(R.string.folder_choose), onFolder)
    }
}

/**
 * The three switches people flip most, one tap away above the list; they are remembered for every console. In one row
 * that scrolls sideways on narrow screens, wrapped over several lines in the side panel of landscape screens.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickFilters(vm: MainViewModel, wrap: Boolean) {
    val filters = vm.filters
    val chips: @Composable () -> Unit = {
        Chip(stringResource(R.string.quick_one_game), filters.oneGamePerTitle) {
            vm.filters = filters.copy(oneGamePerTitle = !filters.oneGamePerTitle)
        }
        Chip(stringResource(R.string.quick_no_unfinished), filters.hideUnfinished) {
            vm.filters = filters.copy(hideUnfinished = !filters.hideUnfinished)
        }
        Chip(stringResource(R.string.quick_no_unofficial), filters.hideUnofficial) {
            vm.filters = filters.copy(hideUnofficial = !filters.hideUnofficial)
        }
    }
    if (wrap) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
    } else {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
    }
}

/** Remembers the focused row and moves focus to the first game of the previous or next initial letter. */
private class LetterJumper {
    var focusedIndex by mutableIntStateOf(0)
    var shownLetter by mutableStateOf<Char?>(null)
    val requesters = HashMap<String, FocusRequester>()

    fun requester(key: String): FocusRequester = requesters.getOrPut(key) { FocusRequester() }

    private var job: Job? = null

    /** A new jump replaces the one still running, so an older one never hides the newer letter. */
    fun launch(scope: CoroutineScope, block: suspend () -> Unit) {
        job?.cancel()
        job = scope.launch { block() }
    }

    suspend fun jump(entries: List<GameEntry>, forward: Boolean, headers: Int, grid: LazyGridState) {
        if (entries.isEmpty()) return
        val from = focusedIndex.coerceIn(0, entries.lastIndex)
        val letters = entries.map { initialOf(it.title) }
        val target = if (forward) {
            (from + 1..entries.lastIndex).firstOrNull { letters[it] != letters[from] } ?: return
        } else {
            var start = from
            while (start > 0 && letters[start - 1] == letters[from]) start--
            if (start == from && start > 0) {
                start--
                while (start > 0 && letters[start - 1] == letters[from - 1]) start--
            }
            start
        }
        grid.scrollToItem(headers + target)
        shownLetter = letters[target]
        requester(entries[target].key).requestFocusWhenReady()
        focusedIndex = target
        delay(LETTER_SHOWN_MS)
        shownLetter = null
    }

    private fun initialOf(title: String): Char =
        title.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.takeIf { it.isLetter() } ?: '#'

    private companion object {
        const val LETTER_SHOWN_MS = 700L
    }
}

private fun hasGamepad(): Boolean = InputDevice.getDeviceIds().any { id ->
    val sources = InputDevice.getDevice(id)?.sources ?: 0
    sources and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD
}

/** Number of items the list shows above the games; jumping by letter scrolls past them. */
private fun headerCount(vm: MainViewModel, library: Library, visible: VisibleFiles): Int =
    listOf(
        library.loading,
        library.failedPacks.isNotEmpty(),
        library.hasLocked && !vm.graph.prefs.hasAuth,
        visible.approximate,
        visible.entries.isEmpty(),
    ).count { it }

@Composable
private fun loadingDetail(library: Library): String {
    val count = stringResource(R.string.console_loading_detail, library.loaded, library.total)
    return library.lastPack?.let { "$count · ${stringResource(R.string.console_loading_last, it)}" } ?: count
}

@Composable
private fun FileList(
    vm: MainViewModel,
    console: ConsoleInfo,
    library: Library,
    visible: VisibleFiles,
    taskByName: Map<String, DownloadTask>,
    gridState: LazyGridState,
    jumper: LetterJumper,
) {
    val covers = vm.graph.prefs.showCovers
    // One column on square and upright screens, more on wide ones so landscape phones and TVs show more files.
    LazyVerticalGrid(
        columns = GridCells.Adaptive(FILE_CELL_MIN_WIDTH),
        state = gridState,
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (library.loading) {
            item(key = "loading", span = { GridItemSpan(maxLineSpan) }) {
                Panel(spacing = 6.dp) {
                    Text(loadingDetail(library), style = AppType.Caption, maxLines = 1, modifier = Modifier.scrollIfLong(), overflow = TextOverflow.Clip)
                    ProgressBar(if (library.total > 0) library.loaded.toFloat() / library.total else 0f)
                }
            }
        }
        if (library.failedPacks.isNotEmpty()) {
            item(key = "failed", span = { GridItemSpan(maxLineSpan) }) { FailedPacksCard(library, vm::retryFailed, openOptions(vm)) }
        }
        if (library.hasLocked && !vm.graph.prefs.hasAuth) {
            item(key = "locked", span = { GridItemSpan(maxLineSpan) }) {
                Banner(
                    stringResource(R.string.locked_body),
                    icon = AppIcons.Lock,
                    tint = Palette.Warning,
                    action = stringResource(R.string.locked_action),
                    onAction = { vm.open(Screen.Settings) },
                )
            }
        }
        if (visible.approximate) {
            item(key = "approximate", span = { GridItemSpan(maxLineSpan) }) {
                Banner(stringResource(R.string.search_approximate, vm.query))
            }
        }
        if (visible.entries.isEmpty()) {
            item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth().padding(vertical = 24.dp)) {
                    EmptyState(
                        AppIcons.Search,
                        stringResource(R.string.no_results_title),
                        stringResource(R.string.no_results),
                        tint = Palette.TextDim,
                        action = stringResource(R.string.filters_clear).takeIf { vm.filters.activeCount > 0 || vm.query.isNotBlank() },
                        onAction = {
                            vm.filters = FileFilters()
                            vm.query = ""
                        },
                        fillScreen = false,
                    )
                }
            }
        }
        itemsIndexed(visible.entries, key = { _, entry -> entry.key }) { index, entry ->
            GameRow(
                entry = entry,
                console = console,
                covers = covers,
                selected = entry.files.all { it.key in vm.selected },
                tasks = entry.files.mapNotNull { taskByName[it.displayName] },
                present = entry.files.all { vm.isPresent(it) },
                focusRequester = jumper.requester(entry.key),
                onFocused = { jumper.focusedIndex = index },
                onClick = { vm.toggle(entry) },
                modifier = Modifier.animateItem(),
            )
        }
    }
}

/**
 * Says that some collections could not be loaded. Folded to one line so the games stay in view; "Details" names each
 * collection and why, and offers the account page when the reason may be a missing login.
 */
@Composable
private fun FailedPacksCard(library: Library, onRetry: () -> Unit, onOpenOptions: (() -> Unit)?) {
    var expanded by remember { mutableStateOf(false) }
    Panel(border = Palette.Warning.copy(alpha = 0.35f), spacing = 8.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(AppIcons.Warning, contentDescription = null, tint = Palette.Warning, modifier = Modifier.size(20.dp))
            Text(
                pluralStringResource(R.plurals.packs_failed_count, library.failedPacks.size, library.failedPacks.size),
                style = AppType.Label,
                modifier = Modifier.weight(1f),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppButton(
                stringResource(if (expanded) R.string.packs_hide else R.string.packs_details),
                { expanded = !expanded },
                Modifier.weight(1f),
            )
            AppButton(stringResource(R.string.retry), onRetry, Modifier.weight(1f), icon = AppIcons.Refresh)
        }
        if (expanded) {
            library.failedPacks.forEach { pack ->
                Text("${pack.entry.title}: ${pack.reason}", style = AppType.Caption, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            Text(stringResource(R.string.packs_failed_hint), style = AppType.Caption.copy(color = Palette.TextFaint))
            if (onOpenOptions != null) {
                AppButton(stringResource(R.string.packs_open_options), onOpenOptions, Modifier.fillMaxWidth(), icon = AppIcons.Forward)
            }
        }
    }
}

/**
 * One game: a single file, or all the discs of a multi-disc release, selected and downloaded together. The title is
 * shown clean; region, languages, version tags, format and size go on one quiet line below, and the state of the
 * game (already there, downloading, locked) as coloured labels.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GameRow(
    entry: GameEntry,
    console: ConsoleInfo,
    covers: Boolean,
    selected: Boolean,
    tasks: List<DownloadTask>,
    present: Boolean,
    focusRequester: FocusRequester,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val file = entry.first
    val task = mostRelevant(tasks)
    val haptics = LocalHapticFeedback.current
    val details = remember(entry.key) {
        buildList {
            if (file.regions.isNotEmpty()) add(file.regions.joinToString(", "))
            if (file.languages.isNotEmpty()) add(file.languages.joinToString(" "))
            addAll(GameTitles.extraTags(entry.title))
            add(file.format.uppercase())
        }.joinToString(" · ")
    }
    FocusSurface(
        {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        highlighted = selected,
        modifier = modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) onFocused() },
        cornerRadius = 16,
        focusRequester = focusRequester,
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (covers) GameCover(console, file.displayName, entry.title, Modifier.size(COVER_SIZE))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(GameTitles.displayTitle(entry.title), style = AppType.Label, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("$details · ${formatBytes(entry.totalSize)}", style = AppType.Caption, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val hasStatus = entry.isMultiDisc || present || file.locked || task != null
                if (hasStatus) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (entry.isMultiDisc) {
                            Pill(pluralStringResource(R.plurals.discs_count, entry.files.size, entry.files.size), Palette.Accent, Palette.AccentSoft)
                        }
                        if (present) Pill(stringResource(R.string.tag_present), Palette.Success, Palette.Success.copy(alpha = 0.12f))
                        if (file.locked) Pill(stringResource(R.string.tag_locked), Palette.Warning, Palette.Warning.copy(alpha = 0.12f))
                        if (task != null) {
                            val done = tasks.count { it.state == DownloadState.Done }
                            val label = if (entry.isMultiDisc && tasks.size > 1) "${rowStatus(task)} · $done/${entry.files.size}" else rowStatus(task)
                            Pill(label, rowStatusColor(task), rowStatusColor(task).copy(alpha = 0.12f))
                        }
                    }
                }
                if (task != null && (task.state == DownloadState.Running || task.state == DownloadState.Verifying || task.state == DownloadState.Extracting)) {
                    ProgressBar(task.progress, height = 3.dp)
                }
            }
            SelectMark(selected)
        }
    }
}

/** The download worth showing for a row whose discs are in different states: what is happening right now first. */
private fun mostRelevant(tasks: List<DownloadTask>): DownloadTask? {
    val order = listOf(
        DownloadState.Running, DownloadState.Verifying, DownloadState.Extracting, DownloadState.Queued,
        DownloadState.Paused, DownloadState.Failed, DownloadState.Done,
    )
    return tasks.minByOrNull { order.indexOf(it.state) }
}

@Composable
internal fun rowStatus(task: DownloadTask): String = when (task.state) {
    DownloadState.Running -> "${(task.progress * 100).toInt()}%"
    DownloadState.Extracting -> stringResource(R.string.row_extracting) + " ${(task.progress * 100).toInt()}%"
    DownloadState.Queued -> stringResource(R.string.row_queued)
    DownloadState.Paused -> stringResource(R.string.row_paused)
    DownloadState.Verifying -> stringResource(R.string.row_verifying) + " ${(task.progress * 100).toInt()}%"
    DownloadState.Done -> stringResource(if (task.verified) R.string.row_verified else R.string.row_done)
    DownloadState.Failed -> stringResource(R.string.row_failed)
}

internal fun rowStatusColor(task: DownloadTask): Color = when (task.state) {
    DownloadState.Failed -> Palette.Danger
    DownloadState.Done -> Palette.Success
    DownloadState.Running, DownloadState.Verifying, DownloadState.Extracting -> Palette.Accent
    else -> Palette.TextDim
}

/**
 * What to do with the list. With nothing picked it stays a slim line (how many games, select all); once games are
 * picked it turns into the actions, led by a download button that says how many and how big. [stacked] puts the
 * buttons one under the other, for the side panel of landscape screens.
 */
@Composable
private fun ActionDock(
    visibleCount: Int,
    selectedCount: Int,
    selectedBytes: Long,
    stacked: Boolean,
    onToggleAll: () -> Unit,
    onLater: () -> Unit,
    onDownload: () -> Unit,
) {
    AnimatedContent(
        selectedCount > 0,
        transitionSpec = { (fadeIn(tween(DURATION_MEDIUM)) + expandVertically()) togetherWith (fadeOut(tween(DURATION_SHORT)) + shrinkVertically()) },
        label = "dock",
    ) { picking ->
        if (!picking) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Palette.Surface, RoundedCornerShape(18.dp))
                    .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(pluralStringResource(R.plurals.games_count, visibleCount, visibleCount), style = AppType.Caption, modifier = Modifier.weight(1f))
                AppButton(stringResource(R.string.action_select_all), onToggleAll, enabled = visibleCount > 0, icon = AppIcons.Check)
            }
        } else {
            val main: @Composable (Modifier) -> Unit = { mod ->
                AppButton(
                    stringResource(R.string.action_download_n, selectedCount, formatBytes(selectedBytes)),
                    onDownload,
                    mod,
                    highlighted = true,
                    icon = AppIcons.Download,
                )
            }
            if (stacked) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    main(Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppButton(stringResource(R.string.later_short), onLater, Modifier.weight(1f), icon = AppIcons.Clock)
                        AppButton(stringResource(R.string.action_clear), onToggleAll, Modifier.weight(1f), icon = AppIcons.Close)
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconAction(AppIcons.Close, stringResource(R.string.action_clear), onToggleAll)
                    IconAction(AppIcons.Clock, stringResource(R.string.later_short), onLater)
                    main(Modifier.weight(1f))
                }
            }
        }
    }
}

private val SIDE_PANEL_WIDTH = 300.dp
private val FILE_CELL_MIN_WIDTH = 320.dp
private val COVER_SIZE = 50.dp

/** The shortcut to the account page, offered only while no account or keys are saved. */
private fun openOptions(vm: MainViewModel): (() -> Unit)? =
    if (vm.graph.prefs.hasAuth) null else ({ vm.open(Screen.Settings) })
