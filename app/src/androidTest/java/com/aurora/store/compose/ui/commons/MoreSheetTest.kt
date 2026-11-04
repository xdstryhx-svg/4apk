/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.compose.ui.commons

import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aurora.store.R
import com.aurora.store.compose.navigation.Destination
import com.aurora.store.compose.theme.AuroraTheme
import com.aurora.store.data.providers.AuthProvider
import com.aurora.store.viewmodel.commons.MoreViewModel
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class MoreSheetTest {

    @get:Rule(order = 0)
    var hiltAndroidRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeTestRule = createComposeRule()

    @Inject
    lateinit var authProvider: AuthProvider

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private var dismissals = 0
    private val destinations = mutableListOf<Destination>()

    @Before
    fun setup() {
        hiltAndroidRule.inject()
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            AuroraTheme {
                MoreSheet(
                    onDismiss = { dismissals++ },
                    onNavigateTo = { destinations += it },
                    viewModel = MoreViewModel(authProvider)
                )
            }
        }
        // A couple of frames into the slide-in animation
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeByFrame()
    }

    @Test
    fun tapsWhileSheetSlidesInDoNothing() {
        // The scrim above the sheet, then the entry passing under the finger
        sheetWindowRoot().performTouchInput { click(Offset(centerX, 20f)) }
        composeTestRule.onNodeWithText(context.getString(R.string.title_blacklist_manager))
            .performClick()
        composeTestRule.mainClock.advanceTimeByFrame()

        assertThat(dismissals).isEqualTo(0)
        assertThat(destinations).isEmpty()
    }

    @Test
    fun firstTapWorksOnceSheetHasSettled() {
        composeTestRule.mainClock.advanceTimeBy(SETTLE_MS)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText(context.getString(R.string.title_blacklist_manager))
            .performClick()
        composeTestRule.mainClock.advanceTimeByFrame()

        assertThat(destinations).containsExactly(Destination.Blacklist)
        assertThat(dismissals).isEqualTo(1)
    }

    // The sheet lives in its own window; its root comes last
    private fun sheetWindowRoot() = composeTestRule.onAllNodes(isRoot()).let { roots ->
        roots[roots.fetchSemanticsNodes().size - 1]
    }

    private companion object {
        const val SETTLE_MS = 2_000L
    }
}
