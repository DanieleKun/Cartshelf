package app.archivefetcher.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.archivefetcher.R
import kotlinx.coroutines.delay

/** One entry of the navigation stack: its position tells whether a change is a step forward or back. */
private data class StackEntry(val depth: Int, val screen: Screen)

/**
 * The frame of the app: the screen on top of the navigation stack, the sections (a bar at the bottom on upright and
 * square screens, a rail on the side in landscape), the download summary and the short confirmations.
 */
@Composable
fun BrowseHost(vm: MainViewModel, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier) {
        val wide = maxWidth > maxHeight * WIDE_RATIO && maxWidth >= WIDE_MIN_WIDTH
        val short = maxHeight < SHORT_HEIGHT
        val layout = AppLayout(wide = wide, short = short)
        // The whole first-run flow, including the addon screen it opens, stays free of the sections.
        val onboarding = vm.stack.first() == Screen.Welcome
        // Task screens on a low window give the navigation's room to the list; back returns to it.
        val taskScreen = vm.current is Screen.Console || vm.current == Screen.Filters
        val showBar = !onboarding && !wide && !(short && taskScreen)
        CompositionLocalProvider(LocalAppLayout provides layout) {
            Row(Modifier.fillMaxSize().padding(if (wide) 8.dp else 0.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (wide && !onboarding) NavRail(vm)
                Column(Modifier.weight(1f)) {
                    Box(Modifier.weight(1f)) {
                        Screens(vm)
                        Notice(vm, Modifier.align(Alignment.BottomCenter).padding(horizontal = 14.dp, vertical = 10.dp))
                    }
                    if (!onboarding && vm.current != Screen.Downloads && !(short && taskScreen)) {
                        DownloadStrip(vm, Modifier.padding(horizontal = 14.dp, vertical = 4.dp))
                    }
                    if (showBar) NavBar(vm, Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                }
            }
        }
    }
}

/**
 * The screen on top of the stack. Going deeper slides the new screen in from the right, going back slides it out,
 * switching section cross-fades; short and subtle so the D-pad never waits on an animation.
 */
@Composable
private fun Screens(vm: MainViewModel) {
    val saved = rememberSaveableStateHolder()
    AnimatedContent(
        targetState = StackEntry(vm.stack.lastIndex, vm.current),
        transitionSpec = {
            if (targetState.depth == initialState.depth) {
                fadeIn(tween(DURATION_MEDIUM)) togetherWith fadeOut(tween(DURATION_SHORT))
            } else {
                val forward = targetState.depth > initialState.depth
                val shift = { width: Int -> (width / SLIDE_FRACTION) * if (forward) 1 else -1 }
                (slideInHorizontally(tween(DURATION_MEDIUM)) { shift(it) } + fadeIn(tween(DURATION_MEDIUM))) togetherWith
                    (slideOutHorizontally(tween(DURATION_MEDIUM)) { -shift(it) } + fadeOut(tween(DURATION_SHORT)))
            }
        },
        modifier = Modifier.fillMaxSize(),
        label = "screens",
    ) { entry ->
        Box(Modifier.fillMaxSize()) {
            // Keyed by stack position, so going back to a list restores where it was scrolled.
            saved.SaveableStateProvider("${entry.depth}:${entry.screen}") {
                when (val screen = entry.screen) {
                    Screen.Categories -> CategoriesScreen(vm)
                    is Screen.Console -> ConsoleScreen(vm, screen)
                    Screen.Filters -> FiltersScreen(vm)
                    Screen.Downloads -> DownloadsScreen(vm)
                    Screen.Settings -> SettingsScreen(vm)
                    Screen.Addons -> AddonsScreen(vm)
                    Screen.Welcome -> WelcomeScreen(vm)
                    Screen.Search -> SearchScreen(vm)
                    Screen.Later -> LaterScreen(vm)
                }
            }
        }
    }
}

/** A short confirmation that rises from the bottom and leaves by itself; "View" opens the section it is about. */
@Composable
private fun Notice(vm: MainViewModel, modifier: Modifier = Modifier) {
    val text = vm.notice
    LaunchedEffect(text) {
        if (text != null) {
            delay(NOTICE_MS)
            vm.dismissNotice()
        }
    }
    AnimatedVisibility(
        text != null,
        modifier = modifier,
        enter = slideInVertically(tween(DURATION_MEDIUM)) { it } + fadeIn(tween(DURATION_MEDIUM)),
        exit = slideOutVertically(tween(DURATION_MEDIUM)) { it } + fadeOut(tween(DURATION_SHORT)),
    ) {
        Row(
            Modifier
                .widthIn(max = 520.dp)
                .background(Palette.SurfaceFocus, RoundedCornerShape(16.dp))
                .border(1.dp, Palette.Accent.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(AppIcons.Check, contentDescription = null, tint = Palette.Accent, modifier = Modifier.size(18.dp))
            Text(text.orEmpty(), style = AppType.Label, modifier = Modifier.weight(1f, fill = false).padding(vertical = 8.dp))
            vm.noticeTarget?.let { target ->
                AppButton(stringResource(R.string.notice_view), {
                    vm.dismissNotice()
                    vm.openTab(target)
                })
            }
        }
    }
}

private const val SLIDE_FRACTION = 8
private const val WIDE_RATIO = 1.3f
private val WIDE_MIN_WIDTH = 600.dp
private val SHORT_HEIGHT = 560.dp
private const val NOTICE_MS = 3500L
