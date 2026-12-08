/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.installer

import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.SharedLibraryInfo
import androidx.test.core.app.ApplicationProvider
import com.aurora.store.AuroraApp
import com.aurora.store.data.event.InstallerEvent
import com.aurora.store.data.model.DownloadStatus
import com.aurora.store.data.room.download.Download
import com.aurora.store.data.room.download.SharedLib
import com.aurora.store.util.PathUtil
import com.aurora.store.util.Preferences
import com.aurora.store.util.Preferences.PREFERENCE_AUTO_DELETE
import com.google.common.truth.Truth.assertThat
import java.io.File
import java.util.Collections
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowApplicationPackageManager
import org.robolectric.shadows.ShadowLog

/**
 * A cancel that arrives while [ShizukuInstaller] still writes the splits into the session.
 *
 * `pm` runs through a stand-in that records each command; the cancel arrives from inside a
 * command, i.e. while that step of the install is running.
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [36],
    application = Application::class,
    shadows = [ShizukuInstallerCancelTest.NoSharedLibraries::class]
)
class ShizukuInstallerCancelTest {

    /** Robolectric cannot list shared libraries, its package manager throws instead */
    @Implements(className = "android.app.ApplicationPackageManager", isInAndroidSdk = false)
    class NoSharedLibraries : ShadowApplicationPackageManager() {
        @Implementation
        protected fun getSharedLibraries(
            flags: PackageManager.PackageInfoFlags
        ): List<SharedLibraryInfo> = emptyList()
    }

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val installer = ShizukuInstaller(context)

    /** `pm` commands run, as `<verb> <target>`, e.g. `install-write com.example.app` */
    private val commands = mutableListOf<String>()
    private var whileRunning: (command: String) -> Unit = {}
    private var nextSessionId = 1

    /** What each session installs, and what the next sessions will install */
    private val sessions = mutableMapOf<Int, String>()
    private val targets = mutableListOf<String>()

    private val events = Collections.synchronizedList(mutableListOf<InstallerEvent>())
    private lateinit var collector: Job

    @Before
    fun setUp() {
        ShadowLog.stream = System.out
        collector = CoroutineScope(Dispatchers.Unconfined).launch {
            AuroraApp.events.installerEvent.collect { events += it }
        }
        installer.shell = { command, input -> pm(command, input) }
    }

    @After
    fun stopCollecting() {
        collector.cancel()
    }

    @Test
    fun cancelWhileTheSplitsAreWrittenInstallsNothing() {
        val split = split(PACKAGE)
        whileRunning = { if (it == "install-write $PACKAGE") cancel(PACKAGE) }

        install(download())

        assertThat(commands).containsExactly(
            "install-create $PACKAGE",
            "install-write $PACKAGE",
            "install-abandon $PACKAGE"
        ).inOrder()
        assertThat(events.filterIsInstance<InstallerEvent.Failed>()).isEmpty()
        assertThat(split.exists()).isTrue()
    }

    @Test
    fun cancelWhileALibraryIsInstalledKeepsTheAppFromBeingInstalled() {
        // Kept apart from auto-delete, which removes the app's folder after the library already
        Preferences.putBoolean(context, PREFERENCE_AUTO_DELETE, false)
        split(PACKAGE)
        librarySplit(PACKAGE, LIBRARY)
        whileRunning = { if (it == "install-commit $LIBRARY") cancel(PACKAGE) }

        install(download(SharedLib(LIBRARY, 1, emptyList())))

        assertThat(commands).doesNotContain("install-commit $PACKAGE")
        assertThat(events.filterIsInstance<InstallerEvent.Failed>()).isEmpty()
    }

    /** Pins today's behaviour without a cancel */
    @Test
    fun withoutACancelTheSessionIsCommitted() {
        split(PACKAGE)

        install(download())

        assertThat(commands).containsExactly(
            "install-create $PACKAGE",
            "install-write $PACKAGE",
            "install-commit $PACKAGE"
        ).inOrder()
    }

    /** Stands in for `pm` run by the Shizuku server */
    private fun pm(command: List<String>, input: File?): Result<String> {
        val verb = command[1]
        val sessionId = when (verb) {
            "install-create" -> nextSessionId++.also { sessions[it] = targets.removeAt(0) }
            "install-write" -> command[4].toInt()
            else -> command[2].toInt()
        }
        val line = "$verb ${sessions.getValue(sessionId)}"
        commands += line
        println("test: pm $line${input?.let { " < ${it.name}" } ?: ""}")
        whileRunning(line)
        val output = if (verb == "install-create") "created install session [$sessionId]" else ""
        return Result.success("Success: $output")
    }

    private fun install(download: Download) {
        // Libraries are installed first, each in its own session
        targets += download.sharedLibs.map { it.packageName } + download.packageName
        installer.install(download)
    }

    /** Cancels like [com.aurora.store.data.helper.DownloadHelper.cancelDownload] does */
    private fun cancel(packageName: String) {
        println("test: cancelling $packageName")
        installer.cancelInstall(packageName)
    }

    private fun split(packageName: String): File =
        File(PathUtil.getAppDownloadDir(context, packageName, VERSION_CODE), "base.apk").apply {
            parentFile!!.mkdirs()
            writeBytes(ByteArray(SPLIT_SIZE))
        }

    private fun librarySplit(packageName: String, library: String): File = File(
        PathUtil.getLibDownloadDir(context, packageName, VERSION_CODE, library),
        "base.apk"
    ).apply {
        parentFile!!.mkdirs()
        writeBytes(ByteArray(SPLIT_SIZE))
    }

    private fun download(vararg sharedLibs: SharedLib) = Download(
        packageName = PACKAGE,
        versionCode = VERSION_CODE,
        offerType = 1,
        isInstalled = true,
        displayName = PACKAGE,
        iconURL = "",
        size = SPLIT_SIZE.toLong(),
        id = 0,
        status = DownloadStatus.INSTALLING,
        progress = 100,
        speed = 0,
        timeRemaining = 0,
        totalFiles = 1,
        downloadedFiles = 1,
        fileList = emptyList(),
        sharedLibs = sharedLibs.toList()
    )

    private companion object {
        const val PACKAGE = "com.example.app"
        const val LIBRARY = "com.example.library"
        const val VERSION_CODE = 1L
        const val SPLIT_SIZE = 16
    }
}
