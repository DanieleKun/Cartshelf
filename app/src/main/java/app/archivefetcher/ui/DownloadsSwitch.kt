package app.archivefetcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.archivefetcher.R

/** The two halves of the Downloads section, side by side with their counts: what is downloading, and what waits. */
@Composable
fun DownloadsSwitch(vm: MainViewModel, later: Boolean) {
    val tasks by vm.graph.downloads.tasks.collectAsState()
    val saved by vm.later.collectAsState()
    Row(
        Modifier.fillMaxWidth().background(Palette.Surface, RoundedCornerShape(16.dp)).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Segment(stringResource(R.string.downloads_tab_queue, tasks.size), !later, Modifier.weight(1f)) { vm.switchTo(Screen.Downloads) }
        Segment(stringResource(R.string.downloads_tab_later, saved.size), later, Modifier.weight(1f)) { vm.switchTo(Screen.Later) }
    }
}

@Composable
private fun Segment(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    FocusSurface(onClick, modifier, highlighted = selected, cornerRadius = 12, idleColor = Palette.Surface, role = Role.Tab) {
        Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
            Text(
                label,
                color = if (selected) Palette.Accent else Palette.TextDim,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
