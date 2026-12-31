package com.jpishimwe.syncplayer.data.sync

import android.content.Context
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

class HistoryInstallation
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        fun id(): String =
            checkNotNull(
                Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID),
            )
    }
