package com.jpishimwe.syncplayer.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

class FakeDataStore : DataStore<Preferences> {
    private val _data = MutableStateFlow(emptyPreferences())
    override val data: Flow<Preferences> = _data

    /** How many times [updateData] has run — lets a test assert that a no-op writes nothing. */
    var writeCount = 0
        private set

    override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
        val result = transform(_data.value)
        _data.value = result
        writeCount++
        return result
    }
}
