/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.viewmodel.all

import com.aurora.store.data.event.InstallerEvent
import com.aurora.store.data.room.update.Update
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test

class InstallingPackagesTest {

    private val events = MutableSharedFlow<InstallerEvent>()
    private val updates = MutableStateFlow<List<Update>?>(listOf(update(PACKAGE)))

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

    private fun test(
        leavesListTimeoutMillis: Long = 5_000,
        installedVersionCode: Long = 2,
        block: suspend (installing: StateFlow<Set<String>>) -> Unit
    ) = runBlocking {
        val scope = CoroutineScope(coroutineContext + Job())
        val installing = installingPackages(
            events,
            updates,
            scope,
            leavesListTimeoutMillis,
            installedVersionCode = { installedVersionCode }
        )
        events.subscriptionCount.first { it > 0 }
        try {
            block(installing)
        } finally {
            scope.cancel()
        }
    }

    private suspend fun StateFlow<Set<String>>.awaitThat(check: (Set<String>) -> Boolean) {
        withTimeout(TIMEOUT_MILLIS) { first(check) }
    }

    @Test
    fun installedUpdateShowsAsInstallingUntilItLeavesTheList() = test { installing ->
        events.emit(InstallerEvent.Installing(PACKAGE))
        installing.awaitThat { PACKAGE in it }

        events.emit(InstallerEvent.Installed(PACKAGE))
        // The update is still listed: its row must not fall back to its stored status
        delay(SETTLE_MILLIS)
        assertThat(installing.value).contains(PACKAGE)

        updates.value = emptyList()
        installing.awaitThat { PACKAGE !in it }
    }

    @Test
    fun installedUpdateThatStaysListedStopsInstallingAfterTheTimeout() = test(
        leavesListTimeoutMillis = 200
    ) { installing ->
        events.emit(InstallerEvent.Installing(PACKAGE))
        installing.awaitThat { PACKAGE in it }

        events.emit(InstallerEvent.Installed(PACKAGE))

        installing.awaitThat { PACKAGE !in it }
    }

    @Test
    fun installedOlderVersionThanTheListedUpdateStopsInstallingAtOnce() = test(
        installedVersionCode = 1
    ) { installing ->
        events.emit(InstallerEvent.Installing(PACKAGE))
        installing.awaitThat { PACKAGE in it }

        // A version picked by the user, older than the listed update: the row stays listed
        events.emit(InstallerEvent.Installed(PACKAGE))

        withTimeout(SETTLE_MILLIS * 2) { installing.first { PACKAGE !in it } }
    }

    @Test
    fun failedInstallStopsInstallingAtOnce() = test { installing ->
        events.emit(InstallerEvent.Installing(PACKAGE))
        installing.awaitThat { PACKAGE in it }

        events.emit(InstallerEvent.Failed(PACKAGE))

        installing.awaitThat { PACKAGE !in it }
    }

    private companion object {
        const val PACKAGE = "com.example.app"
        const val SETTLE_MILLIS = 300L
        const val TIMEOUT_MILLIS = 5_000L
    }
}
