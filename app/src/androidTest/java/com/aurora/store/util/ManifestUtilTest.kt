/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.util

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The two test APKs differ only in their binary manifest. Both declare
 * `<uses-sdk android:minSdkVersion="23" android:targetSdkVersion="36" />`, but in
 * `target-sdk-nameless.apk` the two attributes keep only their resource ids, without name and
 * namespace, as some build pipelines ship them (`aapt2 dump xmltree` shows
 * `A: (0x01010270)=36`).
 */
@RunWith(AndroidJUnit4::class)
class ManifestUtilTest {

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val copies = mutableListOf<File>()

    private fun fixture(name: String): String {
        val file = File(context.cacheDir, name)
        InstrumentationRegistry.getInstrumentation().context.assets.open("manifest/$name")
            .use { input -> file.outputStream().use { input.copyTo(it) } }
        copies += file
        return file.absolutePath
    }

    @After
    fun tearDown() {
        copies.forEach { it.delete() }
    }

    @Test
    fun namedTargetSdkIsReadByTheInstallSession() {
        val apk = fixture("target-sdk-named.apk")

        assertThat(ManifestUtil.hasSessionReadableTargetSdk(context.packageManager, apk))
            .isTrue()
    }

    @Test
    fun namelessTargetSdkIsNotReadByTheInstallSession() {
        val apk = fixture("target-sdk-nameless.apk")

        assertThat(ManifestUtil.hasSessionReadableTargetSdk(context.packageManager, apk))
            .isFalse()
    }

    @Test
    fun packageManagerStillReadsTheNamelessTargetSdk() {
        // The manifest is valid: Android installs and runs the app with target SDK 36
        val apk = fixture("target-sdk-nameless.apk")

        @Suppress("DEPRECATION")
        val info = context.packageManager.getPackageArchiveInfo(apk, 0)

        assertThat(info?.applicationInfo?.targetSdkVersion).isEqualTo(36)
    }
}
