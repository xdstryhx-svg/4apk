/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.installer.base

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class InstallFailureTest {

    @Test
    fun versionDowngradeIsReadFromTheStatusMessage() {
        // Android reports it as STATUS_FAILURE_INVALID, "Invalid or corrupted APK"
        val message = "INSTALL_FAILED_VERSION_DOWNGRADE: Downgrade detected: Update version code " +
            "5013 is older than current 5014"

        assertThat(installFailureOf(message)).isEqualTo(InstallFailure.Downgrade)
    }

    @Test
    fun versionDowngradeIsReadFromTheOutputOfPm() {
        val message = "Failure [INSTALL_FAILED_VERSION_DOWNGRADE: Downgrade detected]"

        assertThat(installFailureOf(message)).isEqualTo(InstallFailure.Downgrade)
    }

    @Test
    fun anotherMessageLeavesTheStatusToExplainTheFailure() {
        assertThat(installFailureOf("INSTALL_FAILED_INVALID_APK: Split was defined twice"))
            .isNull()
        assertThat(installFailureOf(null)).isNull()
    }

    @Test
    fun aPermissionOwnedByAnInstalledAppNamesThatApp() {
        // Joyn Switzerland next to the installed Joyn Germany, reported as STATUS_FAILURE_CONFLICT
        val message = "INSTALL_FAILED_DUPLICATE_PERMISSION: Package ch.zappn attempting to " +
            "redeclare permission de.prosiebensat1digital.seventv.permission.RECEIVE_ADM_MESSAGE " +
            "already owned by de.prosiebensat1digital.seventv"

        assertThat(installFailureOf(message))
            .isEqualTo(InstallFailure.OwnedByInstalledApp("de.prosiebensat1digital.seventv"))
    }

    @Test
    fun aProviderUsedByAnInstalledAppNamesThatApp() {
        val message = "INSTALL_FAILED_CONFLICTING_PROVIDER: Scanning Failed.: Can't install " +
            "because provider name com.example.files (in package com.example.app) is already " +
            "used by com.example.other"

        assertThat(installFailureOf(message))
            .isEqualTo(InstallFailure.OwnedByInstalledApp("com.example.other"))
    }

    @Test
    fun aConflictThatNamesNoInstalledAppKeepsTheTextOfItsStatus() {
        assertThat(installFailureOf("INSTALL_FAILED_DUPLICATE_PERMISSION: something else")).isNull()
    }

    @Test
    fun aVersionOlderThanTheInstalledOneIsADowngrade() {
        assertThat(isDowngrade(versionCode = 5013, installedVersionCode = 5014)).isTrue()
    }

    @Test
    fun theInstalledVersionANewerOneOrANotInstalledAppIsNoDowngrade() {
        assertThat(isDowngrade(versionCode = 5014, installedVersionCode = 5014)).isFalse()
        assertThat(isDowngrade(versionCode = 5015, installedVersionCode = 5014)).isFalse()
        assertThat(isDowngrade(versionCode = 5013, installedVersionCode = null)).isFalse()
    }
}
