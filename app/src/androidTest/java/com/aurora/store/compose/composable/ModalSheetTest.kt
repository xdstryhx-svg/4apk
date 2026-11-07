/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.compose.composable

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.platform.app.InstrumentationRegistry
import com.aurora.store.IsolatedTest
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class ModalSheetTest : IsolatedTest() {

    @Test
    fun testDragHandleTakesNoFocusWithKeys() {
        // Like a remote: clickable elements only take focus outside of touch mode
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        setContent {
            ModalSheet(onDismissRequest = {}) {
                TextButton(onClick = {}) { Text(ENTRY) }
            }
        }
        val entry = composeTestRule.onNode(hasText(ENTRY) and hasClickAction())
        entry.requestFocus()

        // The handle is the only element above the entry
        entry.performKeyInput { pressKey(Key.DirectionUp) }

        entry.assertIsFocused()
    }

    private companion object {
        const val ENTRY = "Entry"
    }
}
