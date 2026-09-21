package com.jpishimwe.syncplayer.ui.navigation

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.util.Locale

/**
 * The tabs were `Text` + `noRippleClickable` -- selection was colour/alpha only, invisible to
 * TalkBack. #62 moved them to `selectable(role = Role.Tab)` inside a `selectableGroup()`. These
 * pin the one part a test can reach: `SemanticsProperties.Selected` is now set, and tracks the
 * active tab. The colour/alpha animation itself is drawn, not semantic, and still needs an eye on
 * a device (or a scanner) to confirm.
 */
class CustomTabRowTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    // The tab row lowercases each label with Locale.ROOT (I18N, #70); mirror that here so the
    // text-matcher finds the node.
    private fun tabLabel(tab: LibraryTab) =
        composeTestRule.activity.getString(tab.labelRes).lowercase(Locale.ROOT)

    private fun setTabs(
        selected: LibraryTab = LibraryTab.SONGS,
        onSelectedTabChanged: (LibraryTab) -> Unit = {},
    ) {
        composeTestRule.setContent {
            SyncPlayerTheme(darkTheme = true) {
                CustomTabRow(
                    tabPosition = selected.ordinal.toFloat(),
                    onSelectedTabChanged = onSelectedTabChanged,
                )
            }
        }
    }

    @Test
    fun activeTab_exposesSelectedTrue() {
        setTabs(selected = LibraryTab.SONGS)

        composeTestRule
            .onNodeWithText(tabLabel(LibraryTab.SONGS))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))
    }

    @Test
    fun inactiveTab_exposesSelectedFalse() {
        setTabs(selected = LibraryTab.SONGS)

        composeTestRule
            .onNodeWithText(tabLabel(LibraryTab.ALBUMS))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, false))
    }

    @Test
    fun selectionMovesWithTheSelectedTab() {
        setTabs(selected = LibraryTab.ALBUMS)

        composeTestRule
            .onNodeWithText(tabLabel(LibraryTab.ALBUMS))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))
        composeTestRule
            .onNodeWithText(tabLabel(LibraryTab.SONGS))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, false))
    }

    @Test
    fun tappingATab_reportsTheNewSelection() {
        var picked: LibraryTab? = null
        setTabs(selected = LibraryTab.SONGS, onSelectedTabChanged = { picked = it })

        composeTestRule.onNodeWithText(tabLabel(LibraryTab.ALBUMS)).performClick()

        assertEquals(LibraryTab.ALBUMS, picked)
    }
}
