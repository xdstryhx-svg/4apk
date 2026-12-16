/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.compose.ui.details.composable

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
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
class ActionsTest : IsolatedTest() {

    @Test
    fun testDpadRightReachesADisabledPrimaryAction() {
        // Like a remote: clickable elements only take focus outside of touch mode
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        var opened = false
        setContent {
            Actions(
                primaryActionDisplayName = "Open",
                secondaryActionDisplayName = "Uninstall",
                isPrimaryActionEnabled = false,
                onPrimaryAction = { opened = true }
            )
        }

        composeTestRule.onNodeWithText("Uninstall").requestFocus()
        composeTestRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }

        composeTestRule.onNodeWithText("Open")
            .assertIsFocused()
            .assertIsNotEnabled()

        // Focused, but still without a function
        composeTestRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeTestRule.runOnIdle { assertThat(opened).isFalse() }
    }

    @Test
    fun testFocusStaysOnTheButtonWhenTheStateChanges() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        var primary by mutableStateOf("Install")
        var secondary by mutableStateOf("Manual download")
        setContent {
            Actions(
                primaryActionDisplayName = primary,
                secondaryActionDisplayName = secondary,
                isPrimaryActionEnabled = primary == "Install"
            )
        }
        composeTestRule.onNodeWithText("Install").requestFocus()

        // Pressed: queued, then downloading
        primary = "Open"
        secondary = "Cancel"
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Open").assertIsFocused()
    }

    @Test
    fun testANewLabelStaysCentredWhileItFadesIn() {
        var primary by mutableStateOf("Update the app")
        setContent {
            Actions(
                primaryActionModifier = Modifier.testTag(PRIMARY),
                primaryActionDisplayName = primary,
                secondaryActionDisplayName = "Uninstall"
            )
        }
        composeTestRule.mainClock.autoAdvance = false

        // Pressed: the shorter label takes over. Every frame counts, not only the last one: the
        // label sat left of centre while the old one faded out, then jumped to the centre.
        primary = "Open"
        repeat(FRAMES) {
            composeTestRule.mainClock.advanceTimeByFrame()
            val button = composeTestRule.onNodeWithTag(PRIMARY).getBoundsInRoot()
            val label = composeTestRule.onNodeWithText("Open", useUnmergedTree = true)
                .getBoundsInRoot()
            val offset = (label.left + label.right - button.left - button.right) / 2
            assertThat(offset.value).isWithin(1f).of(0f)
        }
    }

    private companion object {
        const val PRIMARY = "primary"

        /** Longer than the fade of the label */
        const val FRAMES = 40
    }
}
