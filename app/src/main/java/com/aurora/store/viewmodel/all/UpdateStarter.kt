/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.viewmodel.all

import android.content.Context
import com.aurora.store.AuroraApp
import com.aurora.store.data.ExodusRepository
import com.aurora.store.data.helper.DownloadHelper
import com.aurora.store.data.helper.UpdateDetails
import com.aurora.store.data.model.ExodusTracker
import com.aurora.store.data.model.StorageRequirement
import com.aurora.store.data.room.update.Update
import com.aurora.store.util.PackageUtil
import com.aurora.store.util.StorageUtil
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Starts the updates the user asks for: their tracker checks ([checks]), their downloads, and the
 * warning when storage is short ([storageWarning]).
 *
 * One instance for the whole app, working in [AuroraApp.scope], so a check goes on whichever
 * screen is closed meanwhile. A view model's scope ends too early: each screen of the back stack
 * has view models of its own, and the main screen's are gone once it leaves the back stack, e.g.
 * when Aurora starts over on it after the account changed.
 */
@Singleton
class UpdateStarter @Inject constructor(
    private val downloadHelper: DownloadHelper,
    private val updateDetails: UpdateDetails,
    private val exodusRepository: ExodusRepository,
    @ApplicationContext private val context: Context
) {
    private val scope = AuroraApp.scope

    private val _storageWarning = MutableSharedFlow<StorageRequirement>()

    /** Updates that could not start for lack of storage, for the screen that is open */
    val storageWarning = _storageWarning.asSharedFlow()

    // Exodus Privacy is asked for a few apps at a time when "Update all" checks many updates.
    private val trackerChecks = Semaphore(4)

    /** The tracker checks before updates are downloaded */
    val checks = UpdateChecks(
        scope = scope,
        downloads = downloadHelper.downloadsList,
        newTrackers = ::newTrackers,
        hasSpaceForAll = ::hasSpaceFor,
        reserveQueue = ::reserveQueue,
        enqueueChecked = ::enqueueChecked,
        download = ::download
    )

    /** Downloads [update] at the newest version Play offers, if there is space for it */
    fun download(update: Update) {
        scope.launch {
            if (hasSpaceFor(listOf(update))) {
                downloadHelper.enqueueUpdate(updateDetails.newest(update))
            }
        }
    }

    /** Downloads [updates] in their order, if there is space for all of them */
    fun downloadAll(updates: List<Update>) {
        scope.launch {
            if (!hasSpaceFor(updates)) return@launch
            val positions = reserveQueue(updates)
            updates.forEach {
                downloadHelper.enqueueUpdate(updateDetails.newest(it), positions[it.packageName])
            }
        }
    }

    private suspend fun newTrackers(update: Update): List<ExodusTracker> =
        trackerChecks.withPermit {
            exodusRepository.newTrackers(
                update.packageName,
                PackageUtil.getInstalledVersionCode(context, update.packageName)
            )
        }

    /**
     * Reserves the places of [updates] in the download queue, in their order, so "Update all"
     * downloads them from the top of the list down, however late each one is enqueued.
     * @return each update's place by package name
     */
    private fun reserveQueue(updates: List<Update>): Map<String, Long> {
        val first = downloadHelper.reserveQueuePositions(updates.size)
        return updates.withIndex().associate { (index, update) ->
            update.packageName to first + index
        }
    }

    /**
     * Enqueues an update of "Update all" whose storage [hasSpaceFor] already checked, at the
     * [queuePosition] reserved with [reserveQueue]. Returns once it is in the queue: asking Play
     * for the newest version takes a while, and the update below must not be enqueued before it.
     */
    private suspend fun enqueueChecked(update: Update, queuePosition: Long?) {
        downloadHelper.enqueueUpdate(updateDetails.newest(update), queuePosition)
    }

    private suspend fun hasSpaceFor(updates: List<Update>): Boolean {
        val pending = updates
            .filter { downloadHelper.needsDownload(it.packageName, it.versionCode) }
            .map { it.displayName to it.size }

        val requirement = StorageUtil.checkQueue(context, pending)
        if (!requirement.isSufficient) {
            // A blocked update never produces a download, which would end its row's check
            checks.dropAll()
            _storageWarning.emit(requirement)
        }
        return requirement.isSufficient
    }
}
