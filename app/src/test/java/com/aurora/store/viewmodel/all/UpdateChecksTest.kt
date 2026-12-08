/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.viewmodel.all

import com.aurora.store.data.model.DownloadStatus
import com.aurora.store.data.model.ExodusTracker
import com.aurora.store.data.room.download.Download
import com.aurora.store.data.room.update.Update
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Test

/**
 * The checks of a single update. Opening app details takes the main screen out of the
 * composition: checks that ran in its scope ended there. Each test starts the checks
 * from a coroutine of the main screen and ends that scope, as leaving the screen does.
 */
class UpdateChecksTest {

    private fun update(packageName: String) = Update(
        packageName = packageName,
        versionCode = 2,
        versionName = "2",
        displayName = packageName,
        iconURL = "",
        changelog = "",
        id = 0,
        developerName = "",
        size = 1,
        updatedOn = "",
        hasValidCert = true,
        offerType = 1,
        fileList = emptyList(),
        sharedLibs = emptyList()
    )

    private fun download(packageName: String) = Download(
        packageName = packageName,
        versionCode = 2,
        offerType = 1,
        isInstalled = true,
        displayName = packageName,
        iconURL = "",
        size = 1,
        id = 0,
        status = DownloadStatus.QUEUED,
        progress = 0,
        speed = 0,
        timeRemaining = 0,
        totalFiles = 1,
        downloadedFiles = 0,
        fileList = emptyList(),
        sharedLibs = emptyList()
    )

    /** A scope of its own on the test's thread, as the app and the main screen have */
    private fun CoroutineScope.newScope() =
        CoroutineScope(coroutineContext.minusKey(Job) + SupervisorJob())

    private val downloaded = MutableStateFlow(emptyList<String>())
    private val downloads = MutableStateFlow(emptyList<Download>())

    private fun updateChecks(
        scope: CoroutineScope,
        newTrackers: suspend (Update) -> List<ExodusTracker> = { emptyList() }
    ) = UpdateChecks(
        scope = scope,
        downloads = downloads,
        newTrackers = newTrackers,
        download = { update -> downloaded.update { it + update.packageName } }
    )

    @Test
    fun aSingleCheckRunsOnWhenTheScreenThatStartedItIsGone() = runBlocking<Unit> {
        val app = newScope()
        val screen = newScope()
        val slowCheck = CompletableDeferred<List<ExodusTracker>>()
        val checking = CompletableDeferred<Unit>()
        val checks = updateChecks(app) {
            checking.complete(Unit)
            slowCheck.await()
        }

        screen.launch { checks.checkThenUpdate(update("a")) }
        withTimeout(5_000) { checking.await() }
        screen.cancel()
        slowCheck.complete(emptyList())

        withTimeoutOrNull(2_000) { downloaded.first { it.isNotEmpty() } }
        assertThat(downloaded.value).containsExactly("a")
        app.cancel()
    }

    @Test
    fun aSingleCheckEndsWithItsScope() = runBlocking<Unit> {
        val app = newScope()
        val screen = newScope()
        val slowCheck = CompletableDeferred<List<ExodusTracker>>()
        val checking = CompletableDeferred<Unit>()
        val checks = updateChecks(app) {
            checking.complete(Unit)
            slowCheck.await()
        }

        screen.launch { checks.checkThenUpdate(update("a")) }
        withTimeout(5_000) { checking.await() }
        app.cancel()
        slowCheck.complete(emptyList())

        withTimeoutOrNull(500) { downloaded.first { it.isNotEmpty() } }
        assertThat(downloaded.value).isEmpty()
        screen.cancel()
    }

    @Test
    fun aRowShowsItsCheckUntilItsDownloadShows() = runBlocking<Unit> {
        val app = newScope()
        val screen = newScope()
        val checks = updateChecks(app)

        screen.launch { checks.checkThenUpdate(update("a")) }
        withTimeout(5_000) { downloaded.first { it.isNotEmpty() } }
        // Enqueued, but not in the database yet: the row must not flash back to "Update"
        assertThat(checks.checking.value).containsExactly("a")

        downloads.value = listOf(download("a"))
        withTimeoutOrNull(2_000) { checks.checking.first { it.isEmpty() } }
        assertThat(checks.checking.value).isEmpty()
        screen.cancel()
        app.cancel()
    }
}
