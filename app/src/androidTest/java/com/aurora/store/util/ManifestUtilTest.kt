/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.util

import android.content.Context
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.annotation.RequiresApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aurora.store.data.installer.AppInstaller
import com.aurora.store.data.model.Installer
import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.After
import org.junit.Assume.assumeTrue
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
    private val installed = mutableListOf<String>()

    private fun fixture(name: String): String {
        val file = File(context.cacheDir, name)
        InstrumentationRegistry.getInstrumentation().context.assets.open("manifest/$name")
            .use { input -> file.outputStream().use { input.copyTo(it) } }
        copies += file
        return file.absolutePath
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun install(name: String, packageName: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val bytes = instrumentation.context.assets.open("manifest/$name").use { it.readBytes() }
        val (output, input) = instrumentation.uiAutomation
            .executeShellCommandRw("pm install -S ${bytes.size}")
        ParcelFileDescriptor.AutoCloseOutputStream(input).use { it.write(bytes) }
        val result = ParcelFileDescriptor.AutoCloseInputStream(output)
            .use { it.readBytes().decodeToString() }
        installed += packageName
        assertThat(result.trim()).isEqualTo("Success")
    }

    @After
    fun tearDown() {
        copies.forEach { it.delete() }
        installed.forEach {
            InstrumentationRegistry.getInstrumentation().uiAutomation
                .executeShellCommand("pm uninstall $it")
                .use { output -> ParcelFileDescriptor.AutoCloseInputStream(output).readBytes() }
        }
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

    @Test
    fun installedAppWithNamelessTargetSdkIsAlwaysPrompted() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
        assumeTrue(AppInstaller.getCurrentInstaller(context) == Installer.SESSION)
        install("target-sdk-named.apk", NAMED)
        install("target-sdk-nameless.apk", NAMELESS)

        val prompted = ManifestUtil.alwaysPrompted(context, listOf(NAMED, NAMELESS, MISSING))

        assertThat(prompted).containsExactly(NAMELESS)
    }

    private companion object {
        const val NAMED = "com.aurora.store.fixture.named"
        const val NAMELESS = "com.aurora.store.fixture.nameless"
        const val MISSING = "com.aurora.store.fixture.missing"
    }
}
