/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.compose.composable.app

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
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
    fun testAwaitingInstallOffersInstall() {
        var installed = false
        setContent {
            AppUpdateItem(
                update = update,
                download = Download.fromUpdate(update)
                    .copy(status = DownloadStatus.AWAITING_INSTALL),
                onInstall = { installed = true }
            )
        }

        composeTestRule.onNodeWithText(context.getString(R.string.status_awaiting_install))
            .assertIsDisplayed()
        composeTestRule.onNodeWithText(context.getString(R.string.action_install))
            .performClick()

        assertThat(installed).isTrue()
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

    @Test
    fun testFailedInstallShowsReasonAndInstall() {
        // A failed install keeps its files, so the row waits again with Install
        var installed = false
        setContent {
            AppUpdateItem(
                update = update,
                download = Download.fromUpdate(update)
                    .copy(status = DownloadStatus.AWAITING_INSTALL),
                errorMessage = "Installation failed",
                onInstall = { installed = true }
            )
        }

        composeTestRule.onNodeWithText("Installation failed").assertIsDisplayed()
        composeTestRule.onNodeWithText(context.getString(R.string.action_install))
            .performClick()

        assertThat(installed).isTrue()
    }

    @Test
    fun testDpadRightReachesTheInstallingButton() {
        // Disabled while installing, but still a D-pad target that does nothing
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        val download = Download.fromUpdate(update).copy(status = DownloadStatus.INSTALLING)
        setContent { AppUpdateItem(update = update, download = download) }

        composeTestRule.onNode(hasText(update.displayName) and hasClickAction())
            .requestFocus()
        composeTestRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }

        composeTestRule.onNodeWithText(context.getString(R.string.action_installing))
            .assertIsFocused()
            .assertIsNotEnabled()
    }
}
