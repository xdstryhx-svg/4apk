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
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.platform.app.InstrumentationRegistry
import com.aurora.store.IsolatedTest
import com.google.common.truth.Truth.assertThat
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class AuroraListItemTest : IsolatedTest() {

    @Test
    fun testDpadReachesTheTrailingActionAndComesBack() {
        // Like a remote: clickable elements only take focus outside of touch mode
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        var opened = false
        var cleared = false
        setContent {
            AuroraListItem(
                headline = "Example app",
                onClick = { opened = true },
                trailingIsAction = true,
                trailing = { TextButton(onClick = { cleared = true }) { Text("Clear") } }
            )
        }

        composeTestRule.onNode(hasText("Example app") and hasClickAction()).requestFocus()
        composeTestRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        composeTestRule.onNodeWithText("Clear").assertIsFocused()

        composeTestRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeTestRule.runOnIdle {
            assertThat(cleared).isTrue()
            assertThat(opened).isFalse()
        }

        composeTestRule.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        composeTestRule.onNode(hasText("Example app") and hasClickAction()).assertIsFocused()
    }
}
