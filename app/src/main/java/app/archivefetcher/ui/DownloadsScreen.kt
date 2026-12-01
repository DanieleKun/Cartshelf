package app.archivefetcher.ui

import androidx.compose.foundation.layout.Column
import app.archivefetcher.data.GameTitles
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.archivefetcher.R
import app.archivefetcher.download.DownloadState
import app.archivefetcher.download.DownloadTask

@Composable
fun DownloadsScreen(vm: MainViewModel) {
    val tasks by vm.graph.downloads.tasks.collectAsState()
    val manager = vm.graph.downloads
    val finished = tasks.count { it.state == DownloadState.Done || it.state == DownloadState.Failed }
    ScreenFrame(
        title = stringResource(R.string.downloads),
        subtitle = stringResource(R.string.downloads_summary, tasks.count { it.isActive }, tasks.size),
        onBack = if (vm.stack.size > 1) ({ vm.back() }) else null,
        actions = { if (finished > 0) AppButton(stringResource(R.string.clear_done), { manager.clearFinished() }) },
    ) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DownloadsSwitch(vm, later = false)
        if (tasks.isEmpty()) {
            EmptyState(AppIcons.Download, stringResource(R.string.downloads_empty_title), stringResource(R.string.downloads_empty), tint = Palette.TextDim)
            return@Column
        }
        val firstAction = remember { FocusRequester() }
        LaunchedEffect(tasks.firstOrNull()?.id) { firstAction.requestFocusWhenReady() }
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(tasks, key = { it.id }) { task ->
                TaskCard(
                    task,
                    firstFocus = firstAction.takeIf { task.id == tasks.first().id },
                    onPause = { manager.pause(task.id) },
                    onResume = { manager.resume(task.id) },
                    onCancel = { manager.cancel(task.id) },
                )
            }
        }
        }
    }
}

@Composable
private fun TaskCard(
    task: DownloadTask,
    firstFocus: FocusRequester?,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
) {
    val color = statusColor(task)
    Panel(border = if (task.state == DownloadState.Failed) Palette.Danger.copy(alpha = 0.4f) else Palette.Outline) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Pill(ConsoleLabels.shortName(task.consoleName), Palette.Accent, Palette.AccentSoft)
            if (task.state == DownloadState.Done) Icon(AppIcons.Check, contentDescription = null, tint = Palette.Success, modifier = Modifier.size(16.dp))
            if (task.state == DownloadState.Failed) Icon(AppIcons.Warning, contentDescription = null, tint = Palette.Danger, modifier = Modifier.size(16.dp))
        }
        Text(GameTitles.displayTitle(task.fileName), style = AppType.Label, maxLines = 2, overflow = TextOverflow.Ellipsis)
        ProgressBar(task.progress, color = if (task.state == DownloadState.Failed) Palette.Danger else if (task.state == DownloadState.Done) Palette.Success else Palette.Accent)
        Text(statusLine(task), style = AppType.Caption.copy(color = color))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            val running = task.isActive
            val finished = task.state == DownloadState.Done
            // One button whose label flips keeps D-pad focus on it when a download is paused or resumed.
            if (!finished) {
                AppButton(
                    stringResource(if (running) R.string.pause else if (task.state == DownloadState.Failed) R.string.retry else R.string.resume),
                    if (running) onPause else onResume,
                    Modifier.weight(1f),
                    highlighted = !running,
                    focusRequester = firstFocus,
                    icon = if (running) AppIcons.Pause else if (task.state == DownloadState.Failed) AppIcons.Refresh else AppIcons.Play,
                )
            }
            AppButton(
                stringResource(if (finished) R.string.remove else R.string.cancel),
                onCancel,
                Modifier.weight(1f),
                focusRequester = if (finished) firstFocus else null,
                icon = AppIcons.Close,
            )
        }
    }
}

@Composable
private fun statusLine(task: DownloadTask): String = when (task.state) {
    DownloadState.Queued -> stringResource(R.string.status_queued, formatBytes(task.totalBytes))
    DownloadState.Running -> task.message ?: stringResource(
        R.string.status_running, formatBytes(task.doneBytes), formatBytes(task.totalBytes), formatBytes(task.bytesPerSec),
    )
    DownloadState.Verifying -> stringResource(R.string.status_verifying, (task.progress * 100).toInt())
    DownloadState.Extracting -> stringResource(R.string.status_extracting, (task.progress * 100).toInt())
    DownloadState.Paused -> stringResource(R.string.status_paused, formatBytes(task.doneBytes), formatBytes(task.totalBytes))
    DownloadState.Done -> stringResource(if (task.verified) R.string.status_done_verified else R.string.status_done, formatBytes(task.totalBytes))
    DownloadState.Failed -> task.message ?: stringResource(R.string.status_failed)
}

private fun statusColor(task: DownloadTask) = when (task.state) {
    DownloadState.Failed -> Palette.Danger
    DownloadState.Done -> Palette.Success
    else -> Palette.TextDim
}
