/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.extensions

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.aurora.store.IsolatedTest
import com.google.common.truth.Truth.assertThat
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class DpadReadingTest : IsolatedTest() {

    @Test
    fun testDpadScrollsThroughTallContentBeforeMovingOn() {
        // Like a remote: clickable elements only take focus outside of touch mode
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        val listState = LazyListState()
        var viewport = 0
        var blockFocused = false
        setContent {
            LazyColumn(
                modifier = Modifier
                    .height(300.dp)
                    .onSizeChanged { viewport = it.height },
                state = listState
            ) {
                item { Button(onClick = {}) { Text("Top") } }
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1000.dp)
                            .onFocusChanged { blockFocused = it.isFocused }
                            .readableWithDpad()
                    )
                }
                item { Button(onClick = {}) { Text("Bottom") } }
            }
        }
        fun press(key: Key) = composeTestRule.onRoot().performKeyInput { pressKey(key) }
        fun block() = composeTestRule.runOnIdle {
            val item = listState.layoutInfo.visibleItemsInfo.first { it.index == 1 }
            item.offset to item.size
        }
        fun focused() = composeTestRule.runOnIdle { blockFocused }

        composeTestRule.onNodeWithText("Top").requestFocus()
        press(Key.DirectionDown)
        assertThat(focused()).isTrue()

        // Down scrolls through the block, never by more than the visible height, and moves on
        // only once its end is visible
        var (offset, size) = block()
        var scrolls = 0
        while (scrolls < MAX_PRESSES) {
            press(Key.DirectionDown)
            if (!focused()) break
            val next = block().first
            assertThat(offset - next).isGreaterThan(0)
            assertThat(offset - next).isAtMost(viewport)
            offset = next
            scrolls++
        }
        assertThat(scrolls).isAtLeast(2)
        assertThat(offset + size).isAtMost(viewport)
        composeTestRule.onNodeWithText("Bottom").assertIsFocused()

        // Up does the same on the way back. Where the block lands when it gets focus depends on
        // the platform: on TV its start shows at 30 % of the height, elsewhere its end shows.
        press(Key.DirectionUp)
        assertThat(focused()).isTrue()
        offset = block().first
        scrolls = 0
        while (scrolls < MAX_PRESSES) {
            press(Key.DirectionUp)
            if (!focused()) break
            val next = block().first
            assertThat(next - offset).isGreaterThan(0)
            assertThat(next - offset).isAtMost(viewport)
            offset = next
            scrolls++
        }
        assertThat(offset).isAtLeast(0)
        composeTestRule.onNodeWithText("Top").assertIsFocused()
    }

    @Test
    fun testTakesNoFocusInTouchMode() {
        val requester = FocusRequester()
        var blockFocused = false
        lateinit var inputModeManager: InputModeManager
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
        setContent {
            inputModeManager = LocalInputModeManager.current
            Box(
                modifier = Modifier
                    .height(100.dp)
                    .focusRequester(requester)
                    .onFocusChanged { blockFocused = it.isFocused }
                    .readableWithDpad()
            )
        }

        // The window applies the touch mode asynchronously. Outside touch mode the block takes
        // focus, see testDpadScrollsThroughTallContentBeforeMovingOn.
        composeTestRule.waitUntil { inputModeManager.inputMode == InputMode.Touch }
        composeTestRule.runOnIdle { requester.requestFocus() }
        assertThat(composeTestRule.runOnIdle { blockFocused }).isFalse()
    }

    private companion object {
        const val MAX_PRESSES = 20
    }
}
