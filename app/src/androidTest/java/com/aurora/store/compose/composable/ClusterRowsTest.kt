/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.compose.composable

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.platform.app.InstrumentationRegistry
import com.aurora.gplayapi.model.App
import com.aurora.gplayapi.model.StreamBundle
import com.aurora.gplayapi.model.StreamCluster
import com.aurora.store.IsolatedTest
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test

/** Rows of apps under their section titles, as on "For you" */
@OptIn(ExperimentalTestApi::class)
class ClusterRowsTest : IsolatedTest() {

    private fun cluster(name: String) = StreamCluster(
        id = name,
        title = "Title $name",
        browseUrl = "https://example.com/$name",
        apps = List(APPS) { App(packageName = "com.example.$name$it", displayName = "$name $it") }
    )

    private fun node(label: String) = composeTestRule.onNode(hasText(label) and hasClickAction())

    private fun pressKey(key: Key) = composeTestRule.onRoot().performKeyInput { pressKey(key) }

    private fun focused(): String = composeTestRule.onNode(isFocused()).fetchSemanticsNode()
        .config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text.orEmpty()

    /** Presses [key] until an app of row [row] has focus, over its title if that takes it */
    private fun moveToRow(key: Key, row: String): String {
        repeat(MAX_PRESSES) {
            pressKey(key)
            if (focused().startsWith("$row ")) return focused()
        }
        return focused()
    }

    @Before
    fun setUp() {
        // Like a remote: clickable elements only take focus outside of touch mode
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        setContent {
            Column {
                // An icon at the end of the top bar, beyond the end of the rows
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = {}) { Text(TOP) }
                }
                StreamCarousel(
                    streamBundle = StreamBundle(
                        id = "bundle",
                        clusters = listOf(cluster("A"), cluster("B"))
                    )
                )
            }
        }
    }

    @Test
    fun testDownKeepsTheColumn() {
        node("A 1").requestFocus()

        assertThat(moveToRow(Key.DirectionDown, "B")).isEqualTo("B 1")
    }

    @Test
    fun testUpKeepsTheColumn() {
        node("B 1").requestFocus()

        assertThat(moveToRow(Key.DirectionUp, "A")).isEqualTo("A 1")
    }

    @Test
    fun testTheColumnFollowsTheLastApp() {
        // Down in the second column, back to the first one and up again
        node("A 1").requestFocus()
        assertThat(moveToRow(Key.DirectionDown, "B")).isEqualTo("B 1")
        pressKey(Key.DirectionLeft)
        assertThat(focused()).isEqualTo("B 0")

        assertThat(moveToRow(Key.DirectionUp, "A")).isEqualTo("A 0")
    }

    @Test
    fun testRightStaysOnTheLastApp() {
        node("A ${APPS - 1}").requestFocus()

        pressKey(Key.DirectionRight)

        assertThat(focused()).isEqualTo("A ${APPS - 1}")
    }

    private companion object {
        // Few enough to show all of them, so the last one ends the row
        const val APPS = 3
        const val MAX_PRESSES = 3
        const val TOP = "Top"
    }
}
