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
 * The checks of "Update all", of a single update, and of an update started on its app's details.
 * Opening app details takes the main screen out of the composition, and closing them takes the
 * details out: checks that ran in a screen's scope ended there. Each test starts the checks from
 * a coroutine of a screen and ends that scope, as leaving the screen does.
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

    private val enqueued = MutableStateFlow(emptyList<String>())
    private val downloaded = MutableStateFlow(emptyList<String>())
    private val downloads = MutableStateFlow(emptyList<Download>())

    private fun updateChecks(
        scope: CoroutineScope,
        newTrackers: suspend (Update) -> List<ExodusTracker> = { emptyList() }
    ) = UpdateChecks(
        scope = scope,
        downloads = downloads,
        newTrackers = newTrackers,
        hasSpaceForAll = { true },
        reserveQueue = { updates ->
            updates.withIndex().associate { (index, update) ->
                update.packageName to index.toLong()
            }
        },
        enqueueChecked = { update, _ -> enqueued.update { it + update.packageName } },
        download = { update -> downloaded.update { it + update.packageName } }
    )

    @Test
    fun updateAllRunsOnWhenTheScreenThatStartedItIsGone() = runBlocking<Unit> {
        val app = newScope()
        val screen = newScope()
        val slowCheck = CompletableDeferred<List<ExodusTracker>>()
        val checking = CompletableDeferred<Unit>()
        val checks = updateChecks(app) {
            if (it.packageName == "a") {
                checking.complete(Unit)
                slowCheck.await()
            } else {
                emptyList()
            }
        }

        screen.launch { checks.updateAll(listOf(update("a"), update("b"))) }
        withTimeout(5_000) { checking.await() }
        screen.cancel()
        slowCheck.complete(emptyList())

        withTimeoutOrNull(2_000) { enqueued.first { it.size == 2 } }
        assertThat(enqueued.value).containsExactly("a", "b").inOrder()
        app.cancel()
    }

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
    fun aScreenComingBackShowsTheChecksStillRunningAndCancelsOne() = runBlocking<Unit> {
        val app = newScope()
        val screen = newScope()
        val slowChecks = mapOf(
            "a" to CompletableDeferred<List<ExodusTracker>>(),
            "b" to CompletableDeferred()
        )
        val checking = CompletableDeferred<Unit>()
        val checks = updateChecks(app) {
            if (it.packageName == "b") checking.complete(Unit)
            slowChecks[it.packageName]?.await() ?: emptyList()
        }

        screen.launch { checks.updateAll(listOf(update("a"), update("b"), update("c"))) }
        withTimeout(5_000) { checking.await() }
        screen.cancel()

        // Back from app details, the main screen is composed anew and reads the checks again
        assertThat(checks.checking.value).containsExactly("a", "b", "c")
        checks.cancel("b")
        assertThat(checks.checking.value).containsExactly("a", "c")

        slowChecks.getValue("a").complete(emptyList())
        withTimeoutOrNull(2_000) { enqueued.first { it.size == 2 } }
        assertThat(enqueued.value).containsExactly("a", "c").inOrder()
        app.cancel()
    }

    @Test
    fun anUpdateAddingTrackersFoundOnceTheScreenIsGoneWaitsForConfirmation() = runBlocking<Unit> {
        val app = newScope()
        val screen = newScope()
        val tracker = ExodusTracker(name = "Example tracker")
        val slowCheck = CompletableDeferred<List<ExodusTracker>>()
        val checking = CompletableDeferred<Unit>()
        val checks = updateChecks(app) {
            checking.complete(Unit)
            slowCheck.await()
        }

        screen.launch { checks.updateAll(listOf(update("a"))) }
        withTimeout(5_000) { checking.await() }
        screen.cancel()
        slowCheck.complete(listOf(tracker))

        withTimeoutOrNull(2_000) { checks.held.first { it.isNotEmpty() } }
        assertThat(checks.held.value).containsExactly(update("a") to listOf(tracker))
        // Its row keeps showing the check until the question is answered
        assertThat(checks.checking.value).containsExactly("a")
        app.cancel()
    }

    @Test
    fun checksEndWithTheirScope() = runBlocking<Unit> {
        val app = newScope()
        val screen = newScope()
        val slowCheck = CompletableDeferred<List<ExodusTracker>>()
        val checking = CompletableDeferred<Unit>()
        val checks = updateChecks(app) {
            checking.complete(Unit)
            slowCheck.await()
        }

        screen.launch { checks.updateAll(listOf(update("a"))) }
        withTimeout(5_000) { checking.await() }
        app.cancel()
        slowCheck.complete(emptyList())

        withTimeoutOrNull(500) { enqueued.first { it.isNotEmpty() } }
        assertThat(enqueued.value).isEmpty()
        screen.cancel()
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
    fun cancelAllEndsEveryCheckAndDropsTheUpdatesWaitingForConfirmation() = runBlocking<Unit> {
        val app = newScope()
        val screen = newScope()
        val tracker = ExodusTracker(name = "Example tracker")
        val slowCheck = CompletableDeferred<List<ExodusTracker>>()
        val checks = updateChecks(app) {
            if (it.packageName == "a") listOf(tracker) else slowCheck.await()
        }

        screen.launch { checks.updateAll(listOf(update("a"), update("b"))) }
        withTimeout(5_000) { checks.held.first { it.isNotEmpty() } }
        checks.cancelAll()
        slowCheck.complete(emptyList())

        assertThat(checks.checking.value).isEmpty()
        assertThat(checks.held.value).isEmpty()
        withTimeoutOrNull(500) { enqueued.first { it.isNotEmpty() } }
        assertThat(enqueued.value).isEmpty()
        screen.cancel()
        app.cancel()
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

    @Test
    fun answeringTheTrackerQuestionMovesOnToTheNextOne() = runBlocking<Unit> {
        val app = newScope()
        val screen = newScope()
        val tracker = ExodusTracker(name = "Example tracker")
        val checks = updateChecks(app) { listOf(tracker) }

        screen.launch { checks.updateAll(listOf(update("a"), update("b"))) }
        withTimeout(5_000) { checks.held.first { it.size == 2 } }

        // Declined: nothing is downloaded, and the row offers the update again
        checks.declined(update("a"))
        assertThat(checks.held.value.map { it.first.packageName }).containsExactly("b")
        assertThat(checks.checking.value).containsExactly("b")

        // Confirmed: downloaded, and the row shows the check until the download takes over
        checks.confirmed(update("b"))
        assertThat(checks.held.value).isEmpty()
        assertThat(downloaded.value).containsExactly("b")
        assertThat(checks.checking.value).containsExactly("b")
        screen.cancel()
        app.cancel()
    }

    // App details start and show the same checks as the list, see AppUpdateCheck

    @Test
    fun anUpdateStartedOnItsDetailsRunsOnWhenTheyClose() = runBlocking<Unit> {
        val app = newScope()
        val details = newScope()
        val slowCheck = CompletableDeferred<List<ExodusTracker>>()
        val checking = CompletableDeferred<Unit>()
        val checks = updateChecks(app) {
            checking.complete(Unit)
            slowCheck.await()
        }

        details.launch { checks.forApp("a").start(update("a")) }
        withTimeout(5_000) { checking.await() }
        details.cancel()
        slowCheck.complete(emptyList())

        withTimeoutOrNull(2_000) { downloaded.first { it.isNotEmpty() } }
        assertThat(downloaded.value).containsExactly("a")
        app.cancel()
    }

    @Test
    fun theListShowsAnUpdateStartedOnItsDetailsAndAsksAboutItsTrackers() = runBlocking<Unit> {
        val app = newScope()
        val details = newScope()
        val tracker = ExodusTracker(name = "Example tracker")
        val slowCheck = CompletableDeferred<List<ExodusTracker>>()
        val checking = CompletableDeferred<Unit>()
        val checks = updateChecks(app) {
            checking.complete(Unit)
            slowCheck.await()
        }

        details.launch { checks.forApp("a").start(update("a")) }
        withTimeout(5_000) { checking.await() }
        // Its row in the list shows the check
        assertThat(checks.checking.value).containsExactly("a")
        details.cancel()
        slowCheck.complete(listOf(tracker))

        // With the details closed, the question waits where the list asks its questions
        withTimeoutOrNull(2_000) { checks.held.first { it.isNotEmpty() } }
        assertThat(checks.held.value).containsExactly(update("a") to listOf(tracker))
        assertThat(checks.checking.value).containsExactly("a")
        app.cancel()
    }

    @Test
    fun detailsShowTheCheckTheListStartedForTheirApp() = runBlocking<Unit> {
        val app = newScope()
        val list = newScope()
        val slowCheck = CompletableDeferred<List<ExodusTracker>>()
        val checking = CompletableDeferred<Unit>()
        val checks = updateChecks(app) {
            checking.complete(Unit)
            slowCheck.await()
        }

        list.launch { checks.updateAll(listOf(update("a"), update("b"))) }
        withTimeout(5_000) { checking.await() }
        // Opening the details of an app takes the list out of the composition
        list.cancel()

        // Their button shows "Preparing" (see busyLabel), as the app's row does
        assertThat(checks.forApp("a").isChecking(checks.checking.value)).isTrue()
        assertThat(checks.forApp("c").isChecking(checks.checking.value)).isFalse()
        app.cancel()
    }

    @Test
    fun cancelOnDetailsEndsTheCheckTheListStartedForTheirApp() = runBlocking<Unit> {
        val app = newScope()
        val list = newScope()
        val slowCheck = CompletableDeferred<List<ExodusTracker>>()
        val checking = CompletableDeferred<Unit>()
        val checks = updateChecks(app) {
            checking.complete(Unit)
            slowCheck.await()
        }

        list.launch { checks.checkThenUpdate(update("a")) }
        withTimeout(5_000) { checking.await() }
        list.cancel()

        checks.forApp("a").cancel()
        slowCheck.complete(emptyList())

        assertThat(checks.checking.value).isEmpty()
        withTimeoutOrNull(500) { downloaded.first { it.isNotEmpty() } }
        assertThat(downloaded.value).isEmpty()
        app.cancel()
    }

    @Test
    fun cancelOnDetailsEndsTheirOwnCheck() = runBlocking<Unit> {
        val app = newScope()
        val details = newScope()
        val slowCheck = CompletableDeferred<List<ExodusTracker>>()
        val checking = CompletableDeferred<Unit>()
        val checks = updateChecks(app) {
            checking.complete(Unit)
            slowCheck.await()
        }
        val appCheck = checks.forApp("a")

        details.launch { appCheck.start(update("a")) }
        withTimeout(5_000) { checking.await() }
        appCheck.cancel()
        slowCheck.complete(emptyList())

        assertThat(appCheck.isChecking(checks.checking.value)).isFalse()
        withTimeoutOrNull(500) { downloaded.first { it.isNotEmpty() } }
        assertThat(downloaded.value).isEmpty()
        details.cancel()
        app.cancel()
    }

    @Test
    fun detailsAskAboutTheTrackersOfTheirOwnAppOnly() = runBlocking<Unit> {
        val app = newScope()
        val list = newScope()
        val tracker = ExodusTracker(name = "Example tracker")
        val checks = updateChecks(app) { listOf(tracker) }

        list.launch { checks.updateAll(listOf(update("a"), update("b"))) }
        withTimeout(5_000) { checks.held.first { it.size == 2 } }
        list.cancel()

        assertThat(checks.forApp("b").question(checks.held.value))
            .isEqualTo(update("b") to listOf(tracker))
        assertThat(checks.forApp("c").question(checks.held.value)).isNull()
        app.cancel()
    }

    @Test
    fun decliningOnDetailsAnswersTheListsQuestion() = runBlocking<Unit> {
        val app = newScope()
        val list = newScope()
        val tracker = ExodusTracker(name = "Example tracker")
        val checks = updateChecks(app) { listOf(tracker) }

        list.launch { checks.updateAll(listOf(update("a"), update("b"))) }
        withTimeout(5_000) { checks.held.first { it.size == 2 } }
        list.cancel()

        // The list no longer asks, and the row offers the update again
        checks.forApp("a").declined(update("a"))
        assertThat(checks.held.value.map { it.first.packageName }).containsExactly("b")
        assertThat(checks.checking.value).containsExactly("b")
        assertThat(downloaded.value).isEmpty()
        app.cancel()
    }

    @Test
    fun confirmingOnDetailsDownloadsAndAnswersTheListsQuestion() = runBlocking<Unit> {
        val app = newScope()
        val list = newScope()
        val tracker = ExodusTracker(name = "Example tracker")
        val checks = updateChecks(app) { listOf(tracker) }

        list.launch { checks.updateAll(listOf(update("a"), update("b"))) }
        withTimeout(5_000) { checks.held.first { it.size == 2 } }
        list.cancel()

        checks.forApp("b").confirmed(update("b"))
        assertThat(downloaded.value).containsExactly("b")
        assertThat(checks.held.value.map { it.first.packageName }).containsExactly("a")
        app.cancel()
    }
}
