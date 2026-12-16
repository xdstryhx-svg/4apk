/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.compose.composable

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.test.platform.app.InstrumentationRegistry
import com.aurora.gplayapi.model.App
import com.aurora.gplayapi.model.StreamCluster
import com.aurora.store.IsolatedTest
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class ClusterRowTest : IsolatedTest() {

    private val cluster = StreamCluster(
        id = "cluster",
        title = "Apps",
        apps = List(APPS) { App(packageName = "com.example.app$it", displayName = "App $it") }
    )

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
            Column {
                // Full width like a section title, its middle well beyond the first apps
                TextButton(modifier = Modifier.fillMaxWidth(), onClick = {}) { Text(ABOVE) }
                ClusterRow(cluster = cluster)
                TextButton(modifier = Modifier.fillMaxWidth(), onClick = {}) { Text(BELOW) }
            }
        }
    }

    @Test
    fun testDownEntersTheRowOnItsFirstApp() {
        node(ABOVE).requestFocus()

        pressKey(Key.DirectionDown)

        assertFocusOn("App 0")
    }

    @Test
    fun testUpReturnsToTheAppTheRowWasLeftFrom() {
        node("App 2").requestFocus()
        pressKey(Key.DirectionDown)
        assertFocusOn(BELOW)

        pressKey(Key.DirectionUp)

        assertFocusOn("App 2")
    }

    private companion object {
        const val APPS = 12
        const val ABOVE = "Above"
        const val BELOW = "Below"
    }
}
