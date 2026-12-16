/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.viewmodel.all

import com.aurora.store.data.model.ExodusTracker
import com.aurora.store.data.room.update.Update
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch

/**
 * Checks each update of "Update all" for new trackers, all checks at once, and passes the updates
 * on in the order of [updates]. The download queue starts whichever update is enqueued first, so
 * an update passed on while one above it was still being checked was downloaded before it. An
 * update is passed on once every update above it is done: enqueued by [onClean], held back by
 * [onNewTrackers], or cancelled. [hasSpace] runs once for the whole queue before any check starts.
 *
 * @return each update's check by package name, so its row can show and cancel it
 */
fun CoroutineScope.checkTrackersOneByOne(
    updates: List<Update>,
    hasSpace: suspend () -> Boolean,
    newTrackers: suspend (Update) -> List<ExodusTracker>,
    onClean: suspend (Update) -> Unit,
    onNewTrackers: (Update, List<ExodusTracker>) -> Unit
): Map<String, Job> {
    val space = async { hasSpace() }
    val checks = mutableListOf<Job>()
    return updates.associate { update ->
        // All of them, not only the one right above: a cancelled one ends at once and must not
        // let this one overtake those above it that are still being checked
        val above = checks.toList()
        val check = launch {
            if (!space.await()) return@launch
            val trackers = newTrackers(update)
            above.joinAll()
            if (trackers.isEmpty()) onClean(update) else onNewTrackers(update, trackers)
        }
        checks += check
        update.packageName to check
    }
}
