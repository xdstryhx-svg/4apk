/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.extensions

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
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

@OptIn(ExperimentalTestApi::class, ExperimentalFoundationApi::class)
class ScrollsAsOneRowTest : IsolatedTest() {

    // Like on a TV: the focused element starts 30 % down the list
    private val pivot = object : BringIntoViewSpec {
        override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) =
            offset - PIVOT * containerSize
    }

    private lateinit var listState: LazyListState

    private fun setRows(asOneRow: Boolean) {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        setContent {
            listState = rememberLazyListState()
            CompositionLocalProvider(LocalBringIntoViewSpec provides pivot) {
                LazyColumn(state = listState) {
                    items(ROWS) { index ->
                        Row(
                            modifier = Modifier
                                .then(if (asOneRow) Modifier.scrollsAsOneRow() else Modifier)
                                .fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // A tall row, its button centred and so lower than its top
                            TextButton(
                                modifier = Modifier.weight(1f).height(ROW_HEIGHT.dp),
                                onClick = {}
                            ) { Text("Row $index") }
                            TextButton(onClick = {}) { Text("Remove $index") }
                        }
                    }
                }
            }
        }
    }

    private fun scrollBeforeAndAfterMovingToTheButton(): Pair<Pair<Int, Int>, Pair<Int, Int>> {
        composeTestRule.onNodeWithText("Row $ROW").requestFocus()
        composeTestRule.waitForIdle()
        val before = listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset

        composeTestRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        composeTestRule.onNodeWithText("Remove $ROW").assertIsFocused()
        composeTestRule.waitForIdle()
        val after = listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset

        return before to after
    }

    @Test
    fun testTheListStaysWhenFocusMovesAlongTheRow() {
        setRows(asOneRow = true)

        val (before, after) = scrollBeforeAndAfterMovingToTheButton()

        assertThat(after).isEqualTo(before)
    }

    @Test
    fun testWithoutItTheListMoves() {
        // The setup shows the shift this modifier prevents
        setRows(asOneRow = false)

        val (before, after) = scrollBeforeAndAfterMovingToTheButton()

        assertThat(after).isNotEqualTo(before)
    }

    private companion object {
        const val ROWS = 30

        // In view at the start, but below where the list scrolls focus to
        const val ROW = 2

        const val ROW_HEIGHT = 120
        const val PIVOT = 0.3f
    }
}
