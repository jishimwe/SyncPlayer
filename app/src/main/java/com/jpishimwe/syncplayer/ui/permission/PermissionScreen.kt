package com.jpishimwe.syncplayer.ui.permission

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.jpishimwe.syncplayer.util.findActivity

@Composable
fun PermissionScreen(onPermissionGranted: @Composable () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    // Current permission state (derived, not persisted, wrapped in remember)
    var isPermissionGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_MEDIA_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED,
        )
    }

    // Persisted state: whether the user has denied with rationale (can retry)
    var deniedWithRationale by rememberSaveable { mutableStateOf(false) }

    // Persisted state: whether the user has permanently denied the permission
    var permanentlyDenied by rememberSaveable { mutableStateOf(false) }

    val settingsLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            isPermissionGranted =
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_MEDIA_AUDIO,
                ) == PackageManager.PERMISSION_GRANTED
            if (!isPermissionGranted) {
                permanentlyDenied = true
            }
        }

    val launcher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission(),
        ) { granted ->
            isPermissionGranted = granted
            if (!granted) {
                val activity = context.findActivity()
                val shouldShowRationale =
                    activity?.let {
                        ActivityCompat.shouldShowRequestPermissionRationale(
                            it,
                            Manifest.permission.READ_MEDIA_AUDIO,
                        )
                    } ?: false

                if (shouldShowRationale) {
                    deniedWithRationale = true
                } else {
                    permanentlyDenied = true
                }
            }
        }

    // Re-check permission on ON_RESUME
    DisposableEffect(lifecycle) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    isPermissionGranted =
                        ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.READ_MEDIA_AUDIO,
                        ) == PackageManager.PERMISSION_GRANTED
                }
            }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
        }
    }

    when {
        isPermissionGranted -> {
            onPermissionGranted()
        }

        permanentlyDenied -> {
            PermissionScreenContent(
                state = PermissionState.PermanentlyDenied,
                onGrantClick = {},
                onOpenSettingsClick = {
                    val intent =
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", context.packageName, null)
                        }
                    settingsLauncher.launch(intent)
                },
            )
        }

        deniedWithRationale -> {
            PermissionScreenContent(
                state = PermissionState.DeniedWithRationale,
                onGrantClick = {
                    launcher.launch(Manifest.permission.READ_MEDIA_AUDIO)
                },
                onOpenSettingsClick = {},
            )
        }

        else -> {
            // NotRequested: launch the permission dialog automatically without UI
            DisposableEffect(Unit) {
                launcher.launch(Manifest.permission.READ_MEDIA_AUDIO)
                onDispose { }
            }
        }
    }
}

enum class PermissionState {
    DeniedWithRationale,
    PermanentlyDenied,
}
