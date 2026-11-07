/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.util

import android.content.pm.ApplicationInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CanUninstallTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Suppress("DEPRECATION")
    private val apps = context.packageManager.getInstalledApplications(0)

    private fun ApplicationInfo.has(flag: Int) = flags and flag != 0

    @Test
    fun anAppTheUserInstalledCanBeUninstalled() {
        assertThat(PackageUtil.canUninstall(context, context.packageName)).isTrue()
    }

    @Test
    fun aFactorySystemAppCannot() {
        val factory = apps.first {
            it.has(ApplicationInfo.FLAG_SYSTEM) && !it.has(ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)
        }

        assertThat(PackageUtil.canUninstall(context, factory.packageName)).isFalse()
    }

    @Test
    fun anUpdatedSystemAppCanLoseItsUpdate() {
        val updated = apps.firstOrNull { it.has(ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) }
            ?: return

        assertThat(PackageUtil.canUninstall(context, updated.packageName)).isTrue()
    }

    @Test
    fun aMissingAppCannot() {
        assertThat(PackageUtil.canUninstall(context, "com.example.missing")).isFalse()
    }
}
