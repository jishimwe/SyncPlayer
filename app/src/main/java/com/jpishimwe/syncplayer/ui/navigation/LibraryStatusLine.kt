package com.jpishimwe.syncplayer.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme
import com.jpishimwe.syncplayer.ui.theme.MonoTabularNumerals
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import com.jpishimwe.syncplayer.util.formatRelativeTime

@Composable
fun LibraryStatusLineContent(
    status: LibraryStatus,
    searchActive: Boolean,
    onSearchActiveChanged: (Boolean) -> Unit,
    onSettingsClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = status.label()
    val dotDescription = stringResource(R.string.cd_sync_status, label)
    val openSettingsLabel = stringResource(R.string.cd_open_sync_settings)

    Box(
        modifier =
            modifier
                .statusBarsPadding()
                .background(
                    Brush.verticalGradient(
                        colorStops =
                            arrayOf(
                                0f to MaterialTheme.colorScheme.background,
                                0.5f to MaterialTheme.colorScheme.background.copy(alpha = 0.75f),
                                1f to Color.Transparent,
                            ),
                    ),
                ),
    ) {
        Row(
            modifier = Modifier.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier =
                    Modifier
                        .weight(1f)
                        .clickable(onClickLabel = openSettingsLabel, onClick = onSettingsClicked),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(status.dotColor())
                            .semantics { contentDescription = dotDescription },
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = label,
                    style = MonoTabularNumerals,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            IconButton(onClick = { onSearchActiveChanged(!searchActive) }) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = stringResource(R.string.cd_search),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            IconButton(onClick = onSettingsClicked) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = stringResource(R.string.cd_settings),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun LibraryStatus.dotColor(): Color =
    when (this) {
        LibraryStatus.SignedOut, LibraryStatus.NeverSynced -> MaterialTheme.colorScheme.outline
        LibraryStatus.Syncing -> LocalExtendedColorScheme.current.accentColor.color
        is LibraryStatus.Synced -> MaterialTheme.colorScheme.onSurfaceVariant
        LibraryStatus.SyncFailed -> MaterialTheme.colorScheme.error
    }

@Composable
private fun LibraryStatus.label(): String =
    when (this) {
        LibraryStatus.SignedOut -> stringResource(R.string.library_status_not_signed_in)
        LibraryStatus.NeverSynced -> stringResource(R.string.library_status_never_synced)
        is LibraryStatus.Synced ->
            stringResource(R.string.library_status_synced, formatRelativeTime(syncedAtMillis))
        LibraryStatus.Syncing -> stringResource(R.string.library_status_syncing)
        LibraryStatus.SyncFailed -> stringResource(R.string.library_status_sync_failed)
    }

@Preview
@Composable
private fun LibraryStatusLineContentPreview() {
    SyncPlayerTheme(darkTheme = true) {
        Box {
            LibraryStatusLineContent(
                status =
                    LibraryStatus.Synced(
                        syncedAtMillis = System.currentTimeMillis() - 120_000L,
                    ),
                searchActive = false,
                onSearchActiveChanged = {},
                onSettingsClicked = {},
            )
        }
    }
}
