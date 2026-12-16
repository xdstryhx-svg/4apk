/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.receiver

import android.content.Intent
import com.aurora.store.data.event.InstallerEvent
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PackageManagerReceiverTest {

    /**
     * The broadcasts Android sends while it replaces an installed app with another version, e.g.
     * one picked in the version picker: removed and added again, both with EXTRA_REPLACING.
     */
    private fun eventsOfAnUpdate(): List<InstallerEvent> = listOfNotNull(
        installerEventFor(Intent.ACTION_PACKAGE_REMOVED, PACKAGE, isReplacing = true),
        installerEventFor(Intent.ACTION_PACKAGE_ADDED, PACKAGE, isReplacing = true)
    )

    @Test
    fun anUpdateIsInstalledAndNotUninstalled() {
        // An Uninstalled event deleted the app's row in the Updates list (UpdateHelper), also
        // when the installed version was older than the row's, so the app vanished until the
        // next check for updates
        assertThat(eventsOfAnUpdate()).containsExactly(InstallerEvent.Installed(PACKAGE))
    }

    @Test
    fun removingAnAppIsAnUninstall() {
        assertThat(installerEventFor(Intent.ACTION_PACKAGE_REMOVED, PACKAGE, isReplacing = false))
            .isEqualTo(InstallerEvent.Uninstalled(PACKAGE))
    }

    @Test
    fun addingAnAppIsAnInstall() {
        assertThat(installerEventFor(Intent.ACTION_PACKAGE_ADDED, PACKAGE, isReplacing = false))
            .isEqualTo(InstallerEvent.Installed(PACKAGE))
    }

    @Test
    fun otherActionsAreNoEvent() {
        @Suppress("DEPRECATION")
        assertThat(installerEventFor(Intent.ACTION_PACKAGE_INSTALL, PACKAGE, isReplacing = false))
            .isNull()
    }

    private companion object {
        const val PACKAGE = "org.wikipedia"
    }
}
