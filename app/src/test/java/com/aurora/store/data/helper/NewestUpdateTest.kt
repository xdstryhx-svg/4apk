/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.helper

import com.aurora.gplayapi.model.App
import com.aurora.store.data.room.update.Update
import com.google.common.truth.Truth.assertThat
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Test

class NewestUpdateTest {

    // Teleboy: the list still offers 5013 from an older check, Play offers 5014 by now
    private val listed = update(5013)

    private fun update(versionCode: Long) = Update(
        packageName = PACKAGE,
        versionCode = versionCode,
        versionName = "$versionCode",
        displayName = "Teleboy",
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

    private fun newest(app: App?): Update = runBlocking {
        newestUpdate(
            update = listed,
            newest = { packageName ->
                assertThat(packageName).isEqualTo(PACKAGE)
                app
            },
            toUpdate = { update(it.versionCode) }
        )
    }

    @Test
    fun aNewerVersionOnPlayIsDownloadedInsteadOfTheListedOne() {
        val app = App(packageName = PACKAGE, versionCode = 5014, displayName = "Teleboy")

        assertThat(newest(app).versionCode).isEqualTo(5014)
    }

    @Test
    fun theListedVersionIsDownloadedWhenPlayHasNoNewerOne() {
        val app = App(packageName = PACKAGE, versionCode = 5013, displayName = "Teleboy")

        assertThat(newest(app)).isSameInstanceAs(listed)
    }

    @Test
    fun theListedVersionIsDownloadedWhenPlayOffersNoVersion() {
        assertThat(newest(App(packageName = PACKAGE))).isSameInstanceAs(listed)
        assertThat(newest(null)).isSameInstanceAs(listed)
    }

    @Test
    fun theListedVersionIsDownloadedWhenPlayCannotBeAsked() = runBlocking {
        val update = newestUpdate(
            update = listed,
            newest = { throw IOException("offline") },
            toUpdate = { update(it.versionCode) },
            warn = { _, _ -> }
        )

        assertThat(update).isSameInstanceAs(listed)
    }

    private companion object {
        const val PACKAGE = "ch.teleboy"
    }
}
