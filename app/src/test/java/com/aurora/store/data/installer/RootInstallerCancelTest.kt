/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.installer

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.aurora.store.AuroraApp
import com.aurora.store.data.event.InstallerEvent
import com.aurora.store.data.model.DownloadStatus
import com.aurora.store.data.room.download.Download
import com.aurora.store.util.PathUtil
import com.google.common.truth.Truth.assertThat
import com.topjohnwu.superuser.Shell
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
import org.robolectric.shadows.ShadowLog

/**
 * A cancel that arrives while [RootInstaller] still writes the splits into the session.
 *
 * The root shell is a stand-in that records each `pm` command; the cancel arrives from inside a
 * command, i.e. while that step of the install is running.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class RootInstallerCancelTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val installer = RootInstaller(context)

    /** `pm` commands run, as `<verb> <session id>` */
    private val commands = mutableListOf<String>()
    private var whileRunning: (command: String) -> Unit = {}

    private val events = Collections.synchronizedList(mutableListOf<InstallerEvent>())
    private lateinit var collector: Job

    @Before
    fun setUp() {
        ShadowLog.stream = System.out
        collector = CoroutineScope(Dispatchers.Unconfined).launch {
            AuroraApp.events.installerEvent.collect { events += it }
        }
        installer.hasRoot = { true }
        installer.shell = ::pm
    }

    @After
    fun stopCollecting() {
        collector.cancel()
    }

    @Test
    fun cancelWhileTheSplitsAreWrittenInstallsNothing() {
        val split = split()
        whileRunning = { if (it == "install-write $SESSION_ID") cancel(PACKAGE) }

        installer.install(download())

        assertThat(commands).containsExactly(
            "install-create",
            "install-write $SESSION_ID",
            "install-abandon $SESSION_ID"
        ).inOrder()
        assertThat(events.filterIsInstance<InstallerEvent.Failed>()).isEmpty()
        assertThat(split.exists()).isTrue()
    }

    /** Pins today's behaviour without a cancel */
    @Test
    fun withoutACancelTheSessionIsCommitted() {
        split()

        installer.install(download())

        assertThat(commands).containsExactly(
            "install-create",
            "install-write $SESSION_ID",
            "install-commit $SESSION_ID"
        ).inOrder()
    }

    /** Stands in for the root shell running `pm` */
    private fun pm(command: String): Shell.Result {
        val verb = Regex("""pm (install-[a-z]+)""").find(command)!!.groupValues[1]
        val line = when (verb) {
            "install-create" -> verb
            "install-write" -> "$verb ${Regex("""-S \d+ (\d+)""").find(command)!!.groupValues[1]}"
            else -> "$verb ${command.substringAfterLast(' ')}"
        }
        commands += line
        println("test: $command")
        whileRunning(line)
        val output = if (verb == "install-create") "created install session [$SESSION_ID]" else ""
        return result("Success: $output")
    }

    private fun result(output: String) = object : Shell.Result() {
        override fun getOut() = listOf(output)
        override fun getErr() = emptyList<String>()
        override fun getCode() = 0
    }

    /** Cancels like [com.aurora.store.data.helper.DownloadHelper.cancelDownload] does */
    private fun cancel(packageName: String) {
        println("test: cancelling $packageName")
        installer.cancelInstall(packageName)
    }

    private fun split(): File =
        File(PathUtil.getAppDownloadDir(context, PACKAGE, VERSION_CODE), "base.apk").apply {
            parentFile!!.mkdirs()
            writeBytes(ByteArray(SPLIT_SIZE))
        }

    private fun download() = Download(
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
        sharedLibs = emptyList()
    )

    private companion object {
        const val PACKAGE = "com.example.app"
        const val SESSION_ID = 7
        const val VERSION_CODE = 1L
        const val SPLIT_SIZE = 16
    }
}
