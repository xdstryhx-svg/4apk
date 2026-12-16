/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.extensions

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.onNodeWithTag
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
class PagerWithDpadTest : IsolatedTest() {

    @Test
    fun testDpadTurnsThePages() {
        // Like a remote: clickable elements only take focus outside of touch mode
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        val pagerState = PagerState { 3 }
        setContent {
            Column {
                Button(onClick = {}) { Text("Above") }
                HorizontalPager(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                        .testTag("pager")
                        .pagerWithDpad(pagerState),
                    state = pagerState
                ) { page -> Text("Page $page") }
            }
        }
        fun press(key: Key) = composeTestRule.onRoot().performKeyInput { pressKey(key) }

        composeTestRule.onNodeWithText("Above").requestFocus()
        press(Key.DirectionDown)
        composeTestRule.onNodeWithTag("pager").assertIsFocused()

        press(Key.DirectionRight)
        composeTestRule.runOnIdle { assertThat(pagerState.currentPage).isEqualTo(1) }
        press(Key.DirectionRight)
        composeTestRule.runOnIdle { assertThat(pagerState.currentPage).isEqualTo(2) }
        // The last page: right has nowhere to go and the page stays
        press(Key.DirectionRight)
        composeTestRule.runOnIdle { assertThat(pagerState.currentPage).isEqualTo(2) }

        press(Key.DirectionLeft)
        composeTestRule.runOnIdle { assertThat(pagerState.currentPage).isEqualTo(1) }
        composeTestRule.onNodeWithTag("pager").assertIsFocused()
    }

    @Test
    fun testTakesNoFocusInTouchMode() {
        val requester = FocusRequester()
        val pagerState = PagerState { 2 }
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
        setContent {
            HorizontalPager(
                modifier = Modifier
                    .height(100.dp)
                    .testTag("pager")
                    .focusRequester(requester)
                    .pagerWithDpad(pagerState),
                state = pagerState
            ) { page -> Text("Page $page") }
        }

        composeTestRule.runOnIdle { requester.requestFocus() }
        composeTestRule.onNodeWithTag("pager").assertIsNotFocused()
    }
}
