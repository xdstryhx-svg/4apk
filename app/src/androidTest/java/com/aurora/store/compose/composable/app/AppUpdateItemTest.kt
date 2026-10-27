/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.compose.composable.app

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.platform.app.InstrumentationRegistry
import com.aurora.store.IsolatedTest
import com.aurora.store.R
import com.aurora.store.data.model.DownloadStatus
import com.aurora.store.data.room.download.Download
import com.aurora.store.data.room.update.Update
import com.google.common.truth.Truth.assertThat
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class AppUpdateItemTest : IsolatedTest() {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private val update = Update(
        packageName = "com.example.app",
        versionCode = 100,
        versionName = "1.0.0",
        displayName = "Example App",
        iconURL = "",
        changelog = "",
        id = 1,
        developerName = "Developer",
        size = 5_000_000,
        updatedOn = "May 2025",
        hasValidCert = true,
        offerType = 1,
        fileList = emptyList(),
        sharedLibs = emptyList()
    )

    @Test
    fun testDpadRightMovesFocusFromRowToUpdateButton() {
        // Like a remote: clickable elements only take focus outside of touch mode
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        setContent { AppUpdateItem(update = update) }

        composeTestRule.onNode(hasText(update.displayName) and hasClickAction())
            .requestFocus()
        composeTestRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }

        composeTestRule.onNodeWithText(context.getString(R.string.action_update))
            .assertIsFocused()
    }

    @Test
    fun testFailedDownloadShowsReasonAndRetry() {
        var retried = false
        setContent {
            AppUpdateItem(
                update = update,
                download = Download.fromUpdate(update).copy(status = DownloadStatus.FAILED),
                errorMessage = "Server busy",
                onUpdate = { retried = true }
            )
        }

        composeTestRule.onNodeWithText("Server busy").assertIsDisplayed()
        composeTestRule.onNodeWithText(context.getString(R.string.action_retry))
            .performClick()

        assertThat(retried).isTrue()
    }
}
