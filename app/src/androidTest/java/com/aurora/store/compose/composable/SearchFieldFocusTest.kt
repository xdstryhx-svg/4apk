/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.compose.composable

import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SearchBarValue
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.platform.app.InstrumentationRegistry
import com.aurora.store.IsolatedTest
import com.aurora.store.R
import org.junit.Before
import org.junit.Test

/** The search field while it is being edited, i.e. expanded, with the keyboard open */
@OptIn(ExperimentalTestApi::class, ExperimentalMaterial3Api::class)
class SearchFieldFocusTest : IsolatedTest() {

    private val field get() = composeTestRule.onNode(hasSetTextAction())

    private fun pressKey(key: Key) = composeTestRule.onRoot().performKeyInput { pressKey(key) }

    @Before
    fun setUp() {
        // Like a remote: clickable elements only take focus outside of touch mode
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        setContent {
            val searchBarState = rememberSearchBarState(initialValue = SearchBarValue.Expanded)
            // The cursor starts at the end of the text
            val text = rememberTextFieldState(TEXT)
            val icons = rememberSearchFieldIcons()
            SearchBarDefaults.InputField(
                modifier = Modifier.searchFieldFocus(searchBarState, icons, text),
                searchBarState = searchBarState,
                textFieldState = text,
                onSearch = {},
                leadingIcon = {
                    IconButton(modifier = Modifier.leadingSearchIcon(icons), onClick = {}) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = BACK)
                    }
                },
                trailingIcon = {
                    IconButton(modifier = Modifier.trailingSearchIcon(icons), onClick = {}) {
                        Icon(painterResource(R.drawable.ic_cancel), contentDescription = CLEAR)
                    }
                }
            )
        }
        field.requestFocus()
    }

    @Test
    fun testRightAtTheEndOfTheTextReachesClear() {
        pressKey(Key.DirectionRight)

        composeTestRule.onNodeWithContentDescription(CLEAR).assertIsFocused()
    }

    @Test
    fun testLeftMovesTheCursorFirst() {
        pressKey(Key.DirectionLeft)

        field.assertIsFocused()
    }

    @Test
    fun testLeftAtTheStartOfTheTextReachesBack() {
        repeat(TEXT.length) { pressKey(Key.DirectionLeft) }
        field.assertIsFocused()

        pressKey(Key.DirectionLeft)

        composeTestRule.onNodeWithContentDescription(BACK).assertIsFocused()
    }

    @Test
    fun testLeftFromClearReturnsToTheField() {
        pressKey(Key.DirectionRight)

        pressKey(Key.DirectionLeft)

        field.assertIsFocused()
    }

    private companion object {
        const val TEXT = "vlc"
        const val BACK = "Back"
        const val CLEAR = "Clear"
    }
}
