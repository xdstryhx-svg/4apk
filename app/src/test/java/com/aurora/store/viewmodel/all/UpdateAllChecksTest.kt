/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.viewmodel.all

import com.aurora.store.data.model.ExodusTracker
import com.aurora.store.data.room.update.Update
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test

class UpdateAllChecksTest {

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

    @Test
    fun firstUpdateIsPassedOnWhileLaterChecksRun() = runBlocking<Unit> {
        val slowCheck = CompletableDeferred<List<ExodusTracker>>()
        val firstClean = CompletableDeferred<String>()
        val checks = checkTrackersOneByOne(
            updates = listOf(update("fast"), update("slow")),
            hasSpace = { true },
            newTrackers = { if (it.packageName == "slow") slowCheck.await() else emptyList() },
            onClean = { firstClean.complete(it.packageName) },
            onNewTrackers = { _, _ -> }
        )

        assertThat(withTimeout(5_000) { firstClean.await() }).isEqualTo("fast")
        assertThat(checks.getValue("slow").isActive).isTrue()

        slowCheck.complete(emptyList())
        checks.values.joinAll()
    }

    @Test
    fun laterUpdateWaitsForTheSlowerCheckAboveIt() = runBlocking<Unit> {
        // "Google" above "Google Play Services": the second check finished first, so Play
        // Services was enqueued and downloaded before Google
        val slowCheck = CompletableDeferred<List<ExodusTracker>>()
        val fastChecked = CompletableDeferred<Unit>()
        val passed = mutableListOf<String>()
        val checks = checkTrackersOneByOne(
            updates = listOf(update("google"), update("gms")),
            hasSpace = { true },
            newTrackers = {
                if (it.packageName == "google") {
                    slowCheck.await()
                } else {
                    fastChecked.complete(Unit)
                    emptyList()
                }
            },
            onClean = { passed += it.packageName },
            onNewTrackers = { _, _ -> }
        )

        withTimeout(5_000) { fastChecked.await() }
        assertThat(passed).isEmpty()
        assertThat(checks.getValue("gms").isActive).isTrue()

        slowCheck.complete(emptyList())
        checks.values.joinAll()
        assertThat(passed).containsExactly("google", "gms").inOrder()
    }

    @Test
    fun nextUpdateIsPassedOnOnlyOnceTheOneAboveIsEnqueued() = runBlocking<Unit> {
        // Enqueueing asks Play for the newest version first, which takes its own time
        val enqueued = CompletableDeferred<Unit>()
        val enqueueing = CompletableDeferred<Unit>()
        val passed = mutableListOf<String>()
        val checks = checkTrackersOneByOne(
            updates = listOf(update("a"), update("b")),
            hasSpace = { true },
            newTrackers = { emptyList() },
            onClean = {
                if (it.packageName == "a") {
                    enqueueing.complete(Unit)
                    enqueued.await()
                }
                passed += it.packageName
            },
            onNewTrackers = { _, _ -> }
        )

        withTimeout(5_000) { enqueueing.await() }
        assertThat(passed).isEmpty()

        enqueued.complete(Unit)
        checks.values.joinAll()
        assertThat(passed).containsExactly("a", "b").inOrder()
    }

    @Test
    fun updateAddingTrackersIsHeldWhileOthersArePassedOn() = runBlocking<Unit> {
        val tracker = ExodusTracker(name = "Example tracker")
        val clean = mutableListOf<String>()
        val held = mutableListOf<Pair<String, List<ExodusTracker>>>()

        checkTrackersOneByOne(
            updates = listOf(update("a"), update("b"), update("c")),
            hasSpace = { true },
            newTrackers = { if (it.packageName == "b") listOf(tracker) else emptyList() },
            onClean = { clean += it.packageName },
            onNewTrackers = { update, trackers -> held += update.packageName to trackers }
        ).values.joinAll()

        assertThat(clean).containsExactly("a", "c").inOrder()
        assertThat(held).containsExactly("b" to listOf(tracker))
    }

    @Test
    fun cancelledCheckDoesNotHoldBackTheUpdatesBelowIt() = runBlocking<Unit> {
        val neverDone = CompletableDeferred<List<ExodusTracker>>()
        val passed = mutableListOf<String>()
        val checks = checkTrackersOneByOne(
            updates = listOf(update("a"), update("b")),
            hasSpace = { true },
            newTrackers = { if (it.packageName == "a") neverDone.await() else emptyList() },
            onClean = { passed += it.packageName },
            onNewTrackers = { _, _ -> }
        )

        checks.getValue("a").cancel()
        withTimeout(5_000) { checks.values.joinAll() }

        assertThat(passed).containsExactly("b")
    }

    @Test
    fun cancelledCheckDoesNotLetTheUpdatesBelowItPassAnEarlierOne() = runBlocking<Unit> {
        val slowCheck = CompletableDeferred<List<ExodusTracker>>()
        val lastChecked = CompletableDeferred<Unit>()
        val passed = mutableListOf<String>()
        val checks = checkTrackersOneByOne(
            updates = listOf(update("a"), update("b"), update("c")),
            hasSpace = { true },
            newTrackers = {
                when (it.packageName) {
                    "a" -> slowCheck.await()
                    "b" -> CompletableDeferred<List<ExodusTracker>>().await()
                    else -> {
                        lastChecked.complete(Unit)
                        emptyList()
                    }
                }
            },
            onClean = { passed += it.packageName },
            onNewTrackers = { _, _ -> }
        )

        withTimeout(5_000) { lastChecked.await() }
        checks.getValue("b").cancel()
        checks.getValue("b").join()
        assertThat(passed).isEmpty()

        slowCheck.complete(emptyList())
        checks.values.joinAll()
        assertThat(passed).containsExactly("a", "c").inOrder()
    }

    @Test
    fun nothingIsCheckedOrPassedOnWithoutSpace() = runBlocking<Unit> {
        var checked = 0
        val passed = mutableListOf<String>()

        checkTrackersOneByOne(
            updates = listOf(update("a"), update("b")),
            hasSpace = { false },
            newTrackers = {
                checked++
                emptyList()
            },
            onClean = { passed += it.packageName },
            onNewTrackers = { update, _ -> passed += update.packageName }
        ).values.joinAll()

        assertThat(checked).isEqualTo(0)
        assertThat(passed).isEmpty()
    }

    @Test
    fun cancelledCheckPassesNothingOn() = runBlocking<Unit> {
        val gate = CompletableDeferred<Unit>()
        val passed = mutableListOf<String>()
        val checks = checkTrackersOneByOne(
            updates = listOf(update("a")),
            hasSpace = { true },
            newTrackers = {
                gate.await()
                emptyList()
            },
            onClean = { passed += it.packageName },
            onNewTrackers = { update, _ -> passed += update.packageName }
        )

        checks.getValue("a").cancel()
        gate.complete(Unit)
        checks.values.joinAll()

        assertThat(passed).isEmpty()
    }
}
