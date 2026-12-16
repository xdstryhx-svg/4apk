/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.extensions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.aurora.store.IsolatedTest
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class EndOfRowTest : IsolatedTest() {

    private fun node(label: String) = composeTestRule.onNode(hasText(label) and hasClickAction())

    private fun pressKey(key: Key) = composeTestRule.onRoot().performKeyInput { pressKey(key) }

    private fun assertFocusOn(label: String) {
        composeTestRule.onNode(isFocused()).assert(hasText(label))
    }

    @Before
    fun setUp() {
        // Like a remote: clickable elements only take focus outside of touch mode
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        setContent {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Like an action of the top bar, ending a little further right than the row
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = {}) { Text(TOP) }
                }
                Row(modifier = Modifier.fillMaxWidth()) {
                    TextButton(modifier = Modifier.weight(1f), onClick = {}) { Text(ROW) }
                    Row(modifier = Modifier.endOfRow()) {
                        TextButton(onClick = {}) { Text(FIRST) }
                        TextButton(onClick = {}) { Text(LAST) }
                    }
                    Spacer(Modifier.width(16.dp))
                }
            }
        }
    }

    @Test
    fun testRightStaysOnTheLastAction() {
        node(LAST).requestFocus()

        pressKey(Key.DirectionRight)

        assertFocusOn(LAST)
    }

    @Test
    fun testRightMovesBetweenTheActions() {
        node(FIRST).requestFocus()

        pressKey(Key.DirectionRight)

        assertFocusOn(LAST)
    }

    @Test
    fun testLeftLeavesTheActionsForTheRow() {
        node(FIRST).requestFocus()

        pressKey(Key.DirectionLeft)

        assertFocusOn(ROW)
    }

    @Test
    fun testUpStillLeavesTheActions() {
        node(LAST).requestFocus()

        pressKey(Key.DirectionUp)

        assertFocusOn(TOP)
    }

    private companion object {
        const val TOP = "Top"
        const val ROW = "Row"
        const val FIRST = "First"
        const val LAST = "Last"
    }
}
