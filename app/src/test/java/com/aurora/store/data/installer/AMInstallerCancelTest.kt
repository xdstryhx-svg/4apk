/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.installer

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import com.aurora.store.AuroraApp
import com.aurora.store.data.event.InstallerEvent
import com.aurora.store.data.model.DownloadStatus
import com.aurora.store.data.room.download.Download
import com.aurora.store.util.PathUtil
import com.google.common.truth.Truth.assertThat
import java.io.File
import java.io.FileOutputStream
import java.util.Collections
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

/**
 * A cancel that arrives while [AMInstaller] still packs the splits for App Manager.
 *
 * The install runs on its own thread like in the download worker, the cancel comes from the test
 * thread like from the UI. The split is a named pipe: the installer blocks reading it, so the
 * cancel lands for certain while the archive is being written.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class AMInstallerCancelTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val installer = AMInstaller(context)

    private val events = Collections.synchronizedList(mutableListOf<InstallerEvent>())
    private val crashes = Collections.synchronizedList(mutableListOf<Throwable>())
    private lateinit var collector: Job

    @Before
    fun setUp() {
        ShadowLog.stream = System.out
        // FileProvider keeps the folders it shares per authority for the whole process, each
        // test has its own cache folder
        FileProvider::class.java.getDeclaredField("sCache")
            .apply { isAccessible = true }
            .let { (it.get(null) as MutableMap<*, *>).clear() }
        collector = CoroutineScope(Dispatchers.Unconfined).launch {
            AuroraApp.events.installerEvent.collect { events += it }
        }
    }

    @After
    fun stopCollecting() {
        collector.cancel()
    }

    @Test
    fun cancelWhileTheSplitsArePackedHandsNothingToAppManager() {
        val split = pipe()
        val worker = installInBackground()

        write(split) { cancel(PACKAGE) }
        worker.join(TIMEOUT_MS)

        assertThat(worker.isAlive).isFalse()
        assertThat(crashes).isEmpty()
        assertThat(handedToAppManager()).isNull()
        assertThat(events.filterIsInstance<InstallerEvent.Failed>()).isEmpty()
    }

    /** Pins today's behaviour without a cancel */
    @Test
    fun withoutACancelAppManagerGetsTheSplits() {
        File(downloadDir(), "base.apk").writeBytes(ByteArray(SPLIT_SIZE))

        installer.install(download())

        assertThat(handedToAppManager()?.action).isEqualTo(Intent.ACTION_SEND_MULTIPLE)
    }

    private fun handedToAppManager(): Intent? = shadowOf(context as Application).nextStartedActivity

    /** Cancels like [com.aurora.store.data.helper.DownloadHelper.cancelDownload] does */
    private fun cancel(packageName: String) {
        println("test: cancelling $packageName on ${Thread.currentThread().name}")
        installer.cancelInstall(packageName)
    }

    private fun downloadDir(): File =
        PathUtil.getAppDownloadDir(context, PACKAGE, VERSION_CODE).apply { mkdirs() }

    /** A split the installer can only read while the test writes it, see [write] */
    private fun pipe(): File {
        val file = File(downloadDir(), "base.apk")
        val exitCode = ProcessBuilder("/usr/bin/mkfifo", file.path).start().waitFor()
        check(exitCode == 0) { "mkfifo $file failed with $exitCode" }
        return file
    }

    /**
     * Writes the split [pipe]. Opening it returns only once the installer opened it to pack it,
     * so [whileWriting] runs while the archive is being written.
     */
    private fun write(pipe: File, whileWriting: () -> Unit) {
        FileOutputStream(pipe).use { output ->
            whileWriting()
            output.write(ByteArray(SPLIT_SIZE))
        }
    }

    private fun installInBackground(): Thread = thread(start = false, name = "install") {
        installer.install(download())
    }.apply {
        setUncaughtExceptionHandler { _, throwable -> crashes += throwable }
        start()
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
        const val VERSION_CODE = 1L
        const val SPLIT_SIZE = 16
        const val TIMEOUT_MS = 10_000L
    }
}
