package com.jpishimwe.syncplayer.ui.permission

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.theme.HardCasePreviews
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme

@Composable
fun PermissionScreenContent(
    state: PermissionState,
    onGrantClick: () -> Unit,
    onOpenSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (state) {
        PermissionState.DeniedWithRationale -> {
            DeniedUI(onGrantClick = onGrantClick, modifier = modifier)
        }

        PermissionState.PermanentlyDenied -> {
            PermanentlyDeniedUI(onOpenSettingsClick = onOpenSettingsClick, modifier = modifier)
        }
    }
}

@Composable
private fun DeniedUI(
    onGrantClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(Spacing.xxl),
        ) {
            Text(
                text = stringResource(R.string.permission_access_required),
                style = MaterialTheme.typography.headlineMedium,
            )
            Spacer(modifier = Modifier.height(Spacing.lg))
            Text(
                text = stringResource(R.string.permission_denied_body),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(modifier = Modifier.height(Spacing.lg))
            Button(onClick = onGrantClick) {
                Text(stringResource(R.string.permission_denied_button))
            }
        }
    }
}

@Composable
private fun PermanentlyDeniedUI(
    onOpenSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(Spacing.xxl),
        ) {
            Text(
                text = stringResource(R.string.permission_access_required),
                style = MaterialTheme.typography.headlineMedium,
            )
            Spacer(modifier = Modifier.height(Spacing.lg))
            Text(
                text = stringResource(R.string.permission_permanently_denied_body),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(modifier = Modifier.height(Spacing.xl))
            Button(onClick = onOpenSettingsClick) {
                Text(stringResource(R.string.permission_permanently_denied_button))
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF111113)
@HardCasePreviews
@Composable
private fun DeniedUIPreview() {
    SyncPlayerTheme(darkTheme = true) {
        DeniedUI(onGrantClick = {})
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF111113)
@HardCasePreviews
@Composable
private fun PermanentlyDeniedUIPreview() {
    SyncPlayerTheme(darkTheme = true) {
        PermanentlyDeniedUI(onOpenSettingsClick = {})
    }
}
