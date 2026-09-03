package com.jpishimwe.syncplayer.ui.shared

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStoreOwner

@Composable
inline fun <reified VM : ViewModel> activityViewModel(): VM =
    hiltViewModel(
        checkNotNull(LocalActivity.current as? ViewModelStoreOwner) {
            "No activity ViewModelStoreOwner in scope"
        },
    )
