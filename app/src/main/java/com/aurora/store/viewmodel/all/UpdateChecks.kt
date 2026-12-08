/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.viewmodel.all

import com.aurora.store.data.model.ExodusTracker
import com.aurora.store.data.room.download.Download
import com.aurora.store.data.room.update.Update
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The tracker checks that run before updates are downloaded, for a single update and for
 * "Update all", with what their rows show of them and the updates waiting for the user to
 * confirm their new trackers.
 *
 * They run in [scope], the app's (see [UpdateStarter]), and not in the main screen's: opening app
 * details takes the main screen out of the composition, which ended the checks still running
 * there, enqueued nothing more and forgot which rows were being checked. Used on the main thread
 * only.
 */
class UpdateChecks(
    private val scope: CoroutineScope,
    downloads: Flow<List<Download>>,
    private val newTrackers: suspend (Update) -> List<ExodusTracker>,
    private val hasSpaceForAll: suspend (List<Update>) -> Boolean,
    private val reserveQueue: (List<Update>) -> Map<String, Long>,
    private val enqueueChecked: suspend (Update, Long?) -> Unit,
    private val download: (Update) -> Unit
) {
    private val jobs = mutableMapOf<String, Job>()

    private val _checking = MutableStateFlow<Set<String>>(emptySet())

    /**
     * The packages whose row shows a check: from its start until the download it started shows,
     * it is cancelled, or the user declines the update's new trackers
     */
    val checking: StateFlow<Set<String>> = _checking.asStateFlow()

    private val _held = MutableStateFlow<List<Pair<Update, List<ExodusTracker>>>>(emptyList())

    /** Updates that add trackers, with those trackers, waiting for the user's confirmation */
    val held: StateFlow<List<Pair<Update, List<ExodusTracker>>>> = _held.asStateFlow()

    init {
        // Once the download a check started shows, the row follows the download
        downloads.onEach { list ->
            val shown = list.filterNot { it.isFinished }.map { it.packageName }.toSet()
            if (jobs.keys.removeAll(shown)) publish()
        }.launchIn(scope)
    }

    /**
     * Checks [update] for new trackers, then downloads it or holds it for the user's
     * confirmation. The storage permission is asked for by the caller; [download] checks space.
     */
    fun checkThenUpdate(update: Update) {
        jobs[update.packageName] = scope.launch {
            val trackers = newTrackers(update)
            if (trackers.isEmpty()) download(update) else hold(update, trackers)
        }
        publish()
    }

    /**
     * Checks [updates] for new trackers and enqueues them in their order, see
     * [checkTrackersOneByOne]. The storage permission is asked for by the caller.
     */
    fun updateAll(updates: List<Update>) {
        // Places for the whole list now, so a download enqueued while the checks run queues up
        // behind the list
        val queuePositions = reserveQueue(updates)
        jobs.putAll(
            scope.checkTrackersOneByOne(
                updates = updates,
                hasSpace = { hasSpaceForAll(updates) },
                newTrackers = newTrackers,
                onClean = { enqueueChecked(it, queuePositions[it.packageName]) },
                onNewTrackers = ::hold
            )
        )
        publish()
    }

    /** Cancels the check of [packageName], and its row offers the update again */
    fun cancel(packageName: String) {
        jobs.remove(packageName)?.cancel()
        publish()
    }

    /** Cancels every check and drops the updates waiting for confirmation */
    fun cancelAll() {
        jobs.values.forEach { it.cancel() }
        jobs.clear()
        _held.value = emptyList()
        publish()
    }

    /**
     * Stops showing the check of [packageName], which goes on if it still runs: e.g. its
     * download is cancelled instead, so no download will take over the row
     */
    fun drop(packageName: String) {
        jobs.remove(packageName)
        publish()
    }

    /** Stops showing every check, e.g. when there is no space: none of them starts a download */
    fun dropAll() {
        jobs.clear()
        publish()
    }

    /**
     * The user confirmed [update] despite its new trackers. Its row shows the check until the
     * download shows, so it does not flash back to "Update" meanwhile.
     */
    fun confirmed(update: Update) {
        unhold(update)
        download(update)
    }

    /** The user declined [update] for its new trackers, and its row offers it again */
    fun declined(update: Update) {
        unhold(update)
        drop(update.packageName)
    }

    /** The check of [packageName]'s update as the app's details page starts and shows it */
    fun forApp(packageName: String) = AppUpdateCheck(this, packageName)

    private fun hold(update: Update, trackers: List<ExodusTracker>) {
        _held.update { it + (update to trackers) }
    }

    private fun unhold(update: Update) {
        _held.update { held -> held.filterNot { it.first.packageName == update.packageName } }
    }

    private fun publish() {
        _checking.value = jobs.keys.toSet()
    }
}

/**
 * The update of one app as its details page starts and shows it: through the [checks] of the
 * Updates list, not a check of its own. A check started on the page goes on once the page is
 * closed, its row in the list shows it, and its question about new trackers then waits where the
 * list asks its questions. A check the list started shows on the page and can be cancelled or
 * answered there.
 */
class AppUpdateCheck internal constructor(
    private val checks: UpdateChecks,
    private val packageName: String
) {
    /** Whether the app's update is being checked, of the [UpdateChecks.checking] packages */
    fun isChecking(checking: Set<String>): Boolean = packageName in checking

    /** The app's update with its new trackers, of the [UpdateChecks.held] ones, or null */
    fun question(held: List<Pair<Update, List<ExodusTracker>>>) =
        held.firstOrNull { it.first.packageName == packageName }

    /** See [UpdateChecks.checkThenUpdate] */
    fun start(update: Update) = checks.checkThenUpdate(update)

    /** See [UpdateChecks.cancel] */
    fun cancel() = checks.cancel(packageName)

    /** See [UpdateChecks.confirmed] */
    fun confirmed(update: Update) = checks.confirmed(update)

    /** See [UpdateChecks.declined] */
    fun declined(update: Update) = checks.declined(update)
}
