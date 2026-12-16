/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.compose.navigation

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.onNodeWithText
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.aurora.store.IsolatedTest
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * [LaunchedOnOpening] on a screen of a NavDisplay with the decorator that saves the state of
 * screens: like the Updates tab, which checks for updates when it is opened.
 */
class LaunchedOnOpeningTest : IsolatedTest() {

    private val backStack = mutableStateListOf<String>()
    private var openTab by mutableStateOf(OTHER_TAB)
    private var openings = 0

    /** Shows the tabbed screen as the first screen, with [tab] open */
    private fun show(tab: String) {
        openTab = tab
        backStack += TABS
        setContent {
            NavDisplay(
                backStack = backStack,
                onBack = { backStack.removeAt(backStack.lastIndex) },
                entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator()),
                entryProvider = { screen ->
                    NavEntry(screen) {
                        if (screen == TABS) {
                            LaunchedOnOpening(isOpen = openTab == UPDATES_TAB) { openings++ }
                            Text(openTab)
                        } else {
                            Text(DETAILS)
                        }
                    }
                }
            )
        }
        composeTestRule.waitForIdle()
    }

    private fun openTab(tab: String) {
        composeTestRule.runOnIdle { openTab = tab }
        composeTestRule.waitForIdle()
    }

    @Test
    fun openingTheTabIsAnOpening() {
        show(OTHER_TAB)
        assertEquals(0, openings)

        openTab(UPDATES_TAB)

        assertEquals(1, openings)
    }

    @Test
    fun startingOnTheTabIsAnOpening() {
        show(UPDATES_TAB)

        assertEquals(1, openings)
    }

    @Test
    fun comingBackFromAScreenOnTopIsNoOpening() {
        show(UPDATES_TAB)

        composeTestRule.runOnIdle { backStack += DETAILS }
        composeTestRule.waitForIdle()
        // The screen below is gone while the one on top shows, and composed anew on the way back
        composeTestRule.onNodeWithText(UPDATES_TAB).assertDoesNotExist()
        composeTestRule.runOnIdle { backStack.removeAt(backStack.lastIndex) }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText(UPDATES_TAB).assertExists()
        assertEquals(1, openings)
    }

    @Test
    fun openingTheTabAgainIsAnotherOpening() {
        show(UPDATES_TAB)

        openTab(OTHER_TAB)
        openTab(UPDATES_TAB)

        assertEquals(2, openings)
    }

    private companion object {
        const val TABS = "tabs"
        const val DETAILS = "details"
        const val UPDATES_TAB = "updates"
        const val OTHER_TAB = "apps"
    }
}
