package app.archivefetcher.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.archivefetcher.R

/**
 * A reminder, and a link, to support the Internet Archive. Shown only where an installed addon actually downloads
 * from it: it is a non-profit that pays for all the traffic the app causes. Callers place it in their own container.
 */
@Composable
internal fun SupportArchive() {
    val context = LocalContext.current
    Text(stringResource(R.string.donate_archive_body), style = AppType.Caption)
    AppButton(
        stringResource(R.string.donate_archive),
        { openLink(context, DONATE_URL) },
        Modifier.fillMaxWidth(),
        icon = AppIcons.Forward,
    )
}

private const val DONATE_URL = "https://archive.org/donate"
