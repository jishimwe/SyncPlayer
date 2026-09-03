package com.jpishimwe.syncplayer.util

import android.app.Activity
import android.content.ContextWrapper
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class PermissionHandlerTest {
    @Test
    fun `findActivity returns Activity when context is an Activity`() {
        val mockActivity = mockk<Activity>()
        val result = mockActivity.findActivity()
        assertEquals(mockActivity, result)
    }

    @Test
    fun `findActivity returns null when no Activity is found in hierarchy`() {
        val nonActivityContext = mockk<ContextWrapper>(relaxed = true)
        val result = nonActivityContext.findActivity()
        assertNull(result)
    }
}
