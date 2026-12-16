/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.helper

import com.aurora.store.data.room.update.Update
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test

class SettleUpdateOnInstallTest {

    private val rows = mutableMapOf<String, Update>()
    private val deleted = mutableListOf<String>()

    /** What Play offers now, null for "nothing newer than the row" (also when Play can't be asked) */
    private var onPlay: Long? = null

    private fun update(versionCode: Long) = Update(
        packageName = PACKAGE,
        versionCode = versionCode,
        versionName = "$versionCode",
        displayName = PACKAGE,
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

    private fun installed(versionCode: Long) = runBlocking {
        settleUpdateOnInstall(
            packageName = PACKAGE,
            installedVersionCode = versionCode,
            updateOf = { rows[it] },
            newestOf = { row -> onPlay?.takeIf { it > row.versionCode }?.let(::update) ?: row },
            replace = { rows[it.packageName] = it },
            delete = {
                deleted += it
                rows.remove(it)
            }
        )
    }

    @Test
    fun olderVersionThanTheUpdateKeepsTheUpdateListed() {
        rows[PACKAGE] = update(5014)

        installed(5013)

        assertThat(rows.keys).containsExactly(PACKAGE)
    }

    @Test
    fun theUpdatesVersionDropsTheUpdate() {
        rows[PACKAGE] = update(5014)

        installed(5014)

        assertThat(rows).isEmpty()
    }

    @Test
    fun aNewerVersionThanTheUpdateDropsTheUpdate() {
        rows[PACKAGE] = update(5014)

        installed(5015)

        assertThat(rows).isEmpty()
    }

    @Test
    fun aVersionPlayReleasedSinceTheCheckTakesTheRowsPlace() {
        // Listed 5014 at the last check; Play has 5016 by now, the version picker offered 5015
        rows[PACKAGE] = update(5014)
        onPlay = 5016

        installed(5015)

        assertThat(rows[PACKAGE]?.versionCode).isEqualTo(5016)
        // Never dropped in between: the row would vanish from the list for a moment
        assertThat(deleted).isEmpty()
    }

    @Test
    fun theNewestVersionOnPlayDropsTheRow() {
        rows[PACKAGE] = update(5014)
        onPlay = 5016

        installed(5016)

        assertThat(rows).isEmpty()
    }

    private companion object {
        const val PACKAGE = "ch.teleboy"
    }
}
