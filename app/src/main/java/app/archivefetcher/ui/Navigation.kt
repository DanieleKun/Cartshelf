package app.archivefetcher.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.archivefetcher.R

/** The four sections of the app, each with the screen it opens on. */
enum class Tab(val root: Screen) {
    Explore(Screen.Categories),
    Search(Screen.Search),
    Downloads(Screen.Downloads),
    Options(Screen.Settings);

    companion object {
        fun of(screen: Screen): Tab = when (screen) {
            Screen.Search -> Search
            Screen.Downloads, Screen.Later -> Downloads
            Screen.Settings, Screen.Addons -> Options
            else -> Explore
        }
    }
}

/**
 * How much room the screens have. [wide] is a landscape window with space for two panes side by side; [short] is a
 * window too low for extra bars, like a square handheld screen or a phone held sideways.
 */
data class AppLayout(val wide: Boolean = false, val short: Boolean = false)

val LocalAppLayout = staticCompositionLocalOf { AppLayout() }

private data class TabItem(val tab: Tab, val icon: ImageVector, val label: Int)

private val tabItems = listOf(
    TabItem(Tab.Explore, AppIcons.Shelves, R.string.nav_explore),
    TabItem(Tab.Search, AppIcons.Search, R.string.nav_search),
    TabItem(Tab.Downloads, AppIcons.Download, R.string.nav_downloads),
    TabItem(Tab.Options, AppIcons.Tune, R.string.nav_options),
)

/** Bottom navigation for upright and square screens: icon and name of every section, the current one lit. */
@Composable
fun NavBar(vm: MainViewModel, modifier: Modifier = Modifier) {
    val badge = downloadsBadge(vm)
    Row(
        modifier
            .fillMaxWidth()
            .background(Palette.Surface, RoundedCornerShape(22.dp))
            .padding(horizontal = 6.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        tabItems.forEach { item ->
            NavItem(item, vm.tab == item.tab, badge.takeIf { item.tab == Tab.Downloads }, Modifier.weight(1f)) { vm.openTab(item.tab) }
        }
    }
}

/** Side navigation for landscape screens, where height is short and width is plenty. */
@Composable
fun NavRail(vm: MainViewModel, modifier: Modifier = Modifier) {
    val badge = downloadsBadge(vm)
    Column(
        modifier
            .fillMaxHeight()
            .width(84.dp)
            .background(Palette.Surface, RoundedCornerShape(22.dp))
            .padding(horizontal = 6.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        tabItems.forEach { item ->
            NavItem(item, vm.tab == item.tab, badge.takeIf { item.tab == Tab.Downloads }, Modifier.fillMaxWidth()) { vm.openTab(item.tab) }
        }
    }
}

/** The number of downloads in progress, shown on the Downloads section; null when there are none. */
@Composable
private fun downloadsBadge(vm: MainViewModel): String? {
    val tasks by vm.graph.downloads.tasks.collectAsState()
    val active = tasks.count { it.isActive }
    return if (active == 0) null else if (active > 99) "99+" else active.toString()
}

@Composable
private fun NavItem(item: TabItem, selected: Boolean, badge: String?, modifier: Modifier, onClick: () -> Unit) {
    val tint by animateColorAsState(if (selected) Palette.Accent else Palette.TextDim, tween(DURATION_SHORT), label = "navTint")
    val pill by animateColorAsState(if (selected) Palette.AccentSoft else Palette.Surface, tween(DURATION_SHORT), label = "navPill")
    FocusSurface(onClick, modifier, cornerRadius = 16, idleColor = Palette.Surface, role = Role.Tab) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Box {
                Box(Modifier.background(pill, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 3.dp)) {
                    Icon(item.icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
                }
                if (badge != null) {
                    Text(
                        badge,
                        color = Palette.OnAccent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .background(Palette.Accent, CircleShape)
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
            }
            Text(
                stringResource(item.label),
                color = tint,
                fontFamily = BrandFont,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
