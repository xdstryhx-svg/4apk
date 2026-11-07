/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.compose.composable

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.aurora.store.IsolatedTest
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ActionLabelTest : IsolatedTest() {

    @Test
    fun testALongLabelFitsAHalfWidthButtonOnAPhone() {
        setContent {
            // A button of the app details on a phone 393 dp wide: half the row, less padding
            Box(modifier = Modifier.width(HALF_BUTTON_CONTENT)) {
                ProvideTextStyle(MaterialTheme.typography.labelLarge) {
                    ActionLabel(LONG_LABEL)
                }
            }
        }
        composeTestRule.waitForIdle()

        val layouts = mutableListOf<TextLayoutResult>()
        composeTestRule.onNodeWithText(LONG_LABEL, useUnmergedTree = true)
            .fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action
            ?.invoke(layouts)
        assertThat(layouts).isNotEmpty()
        assertThat(layouts.first().hasVisualOverflow).isFalse()
    }

    private companion object {
        const val LONG_LABEL = "Wird heruntergeladen"
        val HALF_BUTTON_CONTENT = 130.dp
    }
}
