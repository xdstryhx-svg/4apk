/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.room.update

import android.content.Context
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aurora.store.data.installer.AppInstaller
import com.aurora.store.data.model.Installer
import com.google.common.truth.Truth.assertThat
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UpdateApprovalTest {

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun updateOf(packageName: String) = Update(
        packageName = packageName,
        versionCode = Long.MAX_VALUE,
        versionName = "",
        displayName = packageName,
        iconURL = "",
        changelog = "",
        id = 0,
        developerName = "",
        size = 0,
        updatedOn = "",
        hasValidCert = true,
        offerType = 0,
        fileList = emptyList(),
        sharedLibs = emptyList()
    )

    @Before
    fun setup() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
        assumeTrue(AppInstaller.getCurrentInstaller(context) == Installer.SESSION)
    }

    @Test
    fun appInstalledByOthersWithoutUpdateOwnerNeedsApproval() {
        // The test APK is installed over adb: no update owner, and Aurora is not its installer
        val testPackage = InstrumentationRegistry.getInstrumentation().context.packageName
        val installSource = context.packageManager.getInstallSourceInfo(testPackage)
        assumeTrue(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
                installSource.updateOwnerPackageName == null
        )

        assertThat(updateOf(testPackage).requiresApproval(context)).isTrue()
    }

    @Test
    fun selfUpdateNeedsNoApproval() {
        assertThat(updateOf(context.packageName).requiresApproval(context)).isFalse()
    }
}
