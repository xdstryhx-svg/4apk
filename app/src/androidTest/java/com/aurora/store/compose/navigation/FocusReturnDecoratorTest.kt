/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.compose.navigation

import android.view.KeyEvent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.requestFocus
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.ui.NavDisplay
import androidx.test.platform.app.InstrumentationRegistry
import com.aurora.store.IsolatedTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/**
 * The focus rules of [FocusReturn] on a screen of a NavDisplay, one test per rule. Each test
 * checks every element that took focus on the way, not only where focus ends: a detour over the
 * back button or another element fails it.
 */
class FocusReturnDecoratorTest : IsolatedTest() {

    private val backStack = mutableStateListOf<String>()
    private val rows = mutableStateListOf(FIRST, SECOND, THIRD)
    private var isAreaLoaded by mutableStateOf(false)
    private var isPaneOpen by mutableStateOf(false)

    /** Every element that took focus, in order */
    private val focusLog = mutableListOf<String>()

    private fun button(label: String) = composeTestRule.onNode(hasText(label) and hasClickAction())

    private fun hasFocus(label: String) = composeTestRule
        .onAllNodes(hasText(label) and isFocused())
        .fetchSemanticsNodes()
        .isNotEmpty()

    @Composable
    private fun LoggedButton(label: String, modifier: Modifier = Modifier) {
        TextButton(
            modifier = modifier.onFocusChanged { if (it.isFocused) focusLog += label },
            onClick = {}
        ) {
            Text(label)
        }
    }

    @Before
    fun setUp() {
        // Like a remote: clickable elements only take focus outside of touch mode
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
    }

    /** Shows [screen] as the first screen of the NavDisplay */
    private fun show(screen: String) {
        backStack += screen
        setContent {
            NavDisplay(
                backStack = backStack,
                onBack = { backStack.removeAt(backStack.lastIndex) },
                entryDecorators = listOf(rememberFocusReturnNavEntryDecorator()),
                entryProvider = { screen ->
                    NavEntry(screen) {
                        when (screen) {
                            SCREEN -> ListScreen()
                            AREA_SCREEN -> AreaScreen()
                            PANE_SCREEN -> PaneScreen()
                            else -> RailScreen()
                        }
                    }
                }
            )
        }
    }

    @Composable
    private fun ListScreen() {
        Row {
            Column {
                LoggedButton(BACK, Modifier.screenBackButton())
                rows.forEachIndexed { index, row ->
                    key(row) {
                        LoggedButton(
                            label = row,
                            modifier = Modifier.focusReturnTarget(
                                role = if (index == 0) FocusRole.Primary else FocusRole.Normal,
                                group = ROW
                            )
                        )
                    }
                }
                if (rows.isEmpty()) {
                    LoggedButton(EMPTY, Modifier.focusReturnTarget(role = FocusRole.Placeholder))
                }
            }
            // Beside the list, so it never follows a row
            LoggedButton(OTHER, Modifier.focusReturnTarget())
        }
    }

    @Composable
    private fun AreaScreen() {
        Column {
            LoggedButton(BACK_OF_AREA, Modifier.screenBackButton())
            FocusArea(key = AREA) {
                FocusStartsOnPrimary()
                Column {
                    LoggedButton(AREA_TOP, Modifier.focusReturnTarget())
                    // Shows once the area's content has loaded
                    if (isAreaLoaded) {
                        LoggedButton(ACTION, Modifier.focusReturnTarget(role = FocusRole.Primary))
                    }
                }
            }
        }
    }

    /** A list without a primary element beside a pane that opens and closes, e.g. app details */
    @Composable
    private fun PaneScreen() {
        Row {
            Column {
                LoggedButton(BACK_OF_PANE_SCREEN, Modifier.screenBackButton())
                LoggedButton(OPENER, Modifier.focusReturnTarget())
                LoggedButton(BELOW_OPENER, Modifier.focusReturnTarget())
            }
            if (isPaneOpen) {
                FocusArea(key = PANE) {
                    FocusStartsOnPrimary()
                    Column {
                        LoggedButton(PANE_TOP, Modifier.focusReturnTarget())
                        LoggedButton(
                            label = PANE_ACTION,
                            modifier = Modifier.focusReturnTarget(role = FocusRole.Primary)
                        )
                    }
                }
            }
        }
    }

    /** A navigation rail beside the content of the open tab, which has tabs of its own */
    @Composable
    private fun RailScreen() {
        Row {
            FocusArea(key = RAIL, returnsToLeft = false) {
                Column {
                    // At the top, where focus coming into the screen goes first by itself
                    LoggedButton(RAIL_TOP, Modifier.focusReturnTarget())
                    // Level with the content's first row, below its tabs
                    LoggedButton(RAIL_ITEM, Modifier.focusReturnTarget(role = FocusRole.Selected))
                }
            }
            FocusArea(key = CONTENT, startsScreen = true) {
                Column {
                    FocusArea(key = TABS, returnsToLeft = false) {
                        LoggedButton(TAB, Modifier.focusReturnTarget(role = FocusRole.Selected))
                    }
                    LoggedButton(CONTENT_FIRST, Modifier.focusReturnTarget())
                }
            }
        }
    }

    private fun clearLog() = composeTestRule.runOnIdle { focusLog.clear() }

    private fun pressKey(keyCode: Int) {
        composeTestRule.waitForIdle()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(keyCode)
    }

    /**
     * Moves focus into the screen the way a remote does: a key press while nothing has focus,
     * unless focus entered the screen already as it showed
     */
    private fun enterScreen() {
        composeTestRule.waitForIdle()
        val hasNoFocus = composeTestRule.onAllNodes(isFocused()).fetchSemanticsNodes().isEmpty()
        if (hasNoFocus) pressKey(KeyEvent.KEYCODE_DPAD_DOWN)
    }

    /** Moves focus to [label] the way keys would: into the screen first, then within it */
    private fun focusWithinScreen(label: String) {
        show(SCREEN)
        enterScreen()
        composeTestRule.waitUntil(TIMEOUT_MILLIS) { hasFocus(FIRST) }
        button(label).requestFocus()
        composeTestRule.waitUntil(TIMEOUT_MILLIS) { hasFocus(label) }
    }

    @Test
    fun testScreenStartsOnItsPrimaryElement() {
        show(SCREEN)

        enterScreen()

        composeTestRule.waitUntil(TIMEOUT_MILLIS) { hasFocus(FIRST) }
        composeTestRule.runOnIdle { assertEquals(listOf(FIRST), focusLog) }
    }

    @Test
    fun testRemovedElementHandsFocusToTheNextOfItsKind() {
        focusWithinScreen(SECOND)
        clearLog()

        composeTestRule.runOnIdle { rows.remove(SECOND) }

        composeTestRule.waitUntil(TIMEOUT_MILLIS) { hasFocus(THIRD) }
        composeTestRule.runOnIdle { assertEquals(listOf(THIRD), focusLog) }
    }

    @Test
    fun testRemovedLastElementHandsFocusToTheOneAbove() {
        focusWithinScreen(THIRD)
        clearLog()

        composeTestRule.runOnIdle { rows.remove(THIRD) }

        composeTestRule.waitUntil(TIMEOUT_MILLIS) { hasFocus(SECOND) }
        composeTestRule.runOnIdle { assertEquals(listOf(SECOND), focusLog) }
    }

    @Test
    fun testEmptiedListHandsFocusToWhatReplacesIt() {
        focusWithinScreen(THIRD)
        composeTestRule.runOnIdle { rows.removeAll(listOf(FIRST, SECOND)) }
        clearLog()

        composeTestRule.runOnIdle { rows.clear() }

        composeTestRule.waitUntil(TIMEOUT_MILLIS) { hasFocus(EMPTY) }
        composeTestRule.runOnIdle { assertEquals(listOf(EMPTY), focusLog) }
    }

    @Test
    fun testReturnGoesToTheElementLeftFrom() {
        focusWithinScreen(SECOND)
        composeTestRule.runOnIdle { backStack.add(AREA_SCREEN) }
        composeTestRule.waitForIdle()
        button(AREA_TOP).requestFocus()
        clearLog()

        composeTestRule.runOnIdle { backStack.removeAt(backStack.lastIndex) }

        composeTestRule.waitUntil(TIMEOUT_MILLIS) { hasFocus(SECOND) }
        composeTestRule.runOnIdle { assertEquals(listOf(SECOND), focusLog) }
    }

    @Test
    fun testAreaWaitsForItsPrimaryElementWhileItLoads() {
        show(AREA_SCREEN)
        clearLog()
        // Where Compose puts the first focus of the area
        button(AREA_TOP).requestFocus()
        composeTestRule.waitForIdle()

        composeTestRule.runOnIdle { isAreaLoaded = true }

        composeTestRule.waitUntil(TIMEOUT_MILLIS) { hasFocus(ACTION) }
        composeTestRule.runOnIdle { assertEquals(listOf(ACTION), focusLog) }
    }

    @Test
    fun testScreenWithoutPrimaryStartsBelowItsBackButton() {
        show(PANE_SCREEN)

        enterScreen()

        composeTestRule.waitUntil(TIMEOUT_MILLIS) { hasFocus(OPENER) }
        composeTestRule.runOnIdle { assertEquals(listOf(OPENER), focusLog) }
    }

    @Test
    fun testClosedPaneReturnsFocusToWhereItCameFrom() {
        show(PANE_SCREEN)
        enterScreen()
        composeTestRule.waitUntil(TIMEOUT_MILLIS) { hasFocus(OPENER) }
        composeTestRule.runOnIdle { isPaneOpen = true }
        // Where a pane scaffold moves focus as the pane opens
        button(PANE_ACTION).requestFocus()
        composeTestRule.waitUntil(TIMEOUT_MILLIS) { hasFocus(PANE_ACTION) }
        clearLog()

        composeTestRule.runOnIdle { isPaneOpen = false }

        composeTestRule.waitUntil(TIMEOUT_MILLIS) { hasFocus(OPENER) }
        composeTestRule.runOnIdle { assertEquals(listOf(OPENER), focusLog) }
    }

    @Test
    fun testScreenStartsInItsStartAreaNotInTheRail() {
        show(RAIL_SCREEN)

        enterScreen()

        composeTestRule.waitUntil(TIMEOUT_MILLIS) { hasFocus(TAB) }
        composeTestRule.runOnIdle { assertEquals(listOf(TAB), focusLog) }
    }

    @Test
    fun testAreaReturnsToTheElementLeftFromInAnAreaWithinIt() {
        show(RAIL_SCREEN)
        enterScreen()
        composeTestRule.waitUntil(TIMEOUT_MILLIS) { hasFocus(TAB) }
        pressKey(KeyEvent.KEYCODE_DPAD_LEFT)
        composeTestRule.waitUntil(TIMEOUT_MILLIS) { hasFocus(RAIL_ITEM) }
        clearLog()

        pressKey(KeyEvent.KEYCODE_DPAD_RIGHT)

        composeTestRule.waitUntil(TIMEOUT_MILLIS) { hasFocus(TAB) }
        composeTestRule.runOnIdle { assertEquals(listOf(TAB), focusLog) }
    }

    private companion object {
        const val SCREEN = "screen"
        const val AREA_SCREEN = "area screen"
        const val PANE_SCREEN = "pane screen"
        const val RAIL_SCREEN = "rail screen"
        const val AREA = "area"
        const val PANE = "pane"
        const val RAIL = "rail"
        const val CONTENT = "content"
        const val TABS = "tabs"
        const val ROW = "row"
        const val BACK = "Back"
        const val BACK_OF_AREA = "Back of area"
        const val FIRST = "First"
        const val SECOND = "Second"
        const val THIRD = "Third"
        const val OTHER = "Other"
        const val EMPTY = "Check again"
        const val AREA_TOP = "Top of area"
        const val ACTION = "Install"
        const val BACK_OF_PANE_SCREEN = "Back of pane screen"
        const val OPENER = "Opener"
        const val BELOW_OPENER = "Below opener"
        const val PANE_TOP = "Top of pane"
        const val PANE_ACTION = "Action of pane"
        const val RAIL_TOP = "Search"
        const val RAIL_ITEM = "Rail item"
        const val TAB = "Open tab"
        const val CONTENT_FIRST = "First of content"
        const val TIMEOUT_MILLIS = 5_000L
    }
}
