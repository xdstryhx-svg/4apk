/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.installer

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageInstaller
import androidx.test.core.app.ApplicationProvider
import com.aurora.store.AuroraApp
import com.aurora.store.data.event.InstallerEvent
import com.aurora.store.data.installer.AppInstaller.Companion.ACTION_INSTALL_STATUS
import com.aurora.store.data.installer.AppInstaller.Companion.EXTRA_PACKAGE_NAME
import com.aurora.store.data.installer.AppInstaller.Companion.EXTRA_VERSION_CODE
import com.aurora.store.data.installer.base.InstallerBase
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
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowLog
import org.robolectric.shadows.ShadowPackageInstaller

/**
 * A cancel that arrives while [SessionInstaller] still writes the splits into the session.
 *
 * The install runs on its own thread like in the download worker, the cancel comes from the test
 * thread like from the UI. The split is a named pipe: the installer blocks reading it, so the
 * cancel lands for certain while the session is being written, and the test lets the write end
 * afterwards.
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [36],
    application = Application::class,
    shadows = [SessionInstallerCancelTest.LockRecordingSession::class]
)
class SessionInstallerCancelTest {

    /** Records on each commit whether the installer holds the lock a cancel takes */
    @Implements(PackageInstaller.Session::class)
    class LockRecordingSession : ShadowPackageInstaller.ShadowSession() {
        @Implementation
        override fun commit(statusReceiver: IntentSender) {
            lockHeldOnCommit += cancelLock?.let { Thread.holdsLock(it) } ?: false
            super.commit(statusReceiver)
        }

        companion object {
            var cancelLock: Any? = null
            val lockHeldOnCommit = Collections.synchronizedList(mutableListOf<Boolean>())
        }
    }

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val packageInstaller get() = context.packageManager.packageInstaller
    private val installer = SessionInstaller(context)

    private val events = Collections.synchronizedList(mutableListOf<InstallerEvent>())
    private val crashes = Collections.synchronizedList(mutableListOf<Throwable>())
    private lateinit var collector: Job

    @Before
    fun setUp() {
        ShadowLog.stream = System.out
        collector = CoroutineScope(Dispatchers.Unconfined).launch {
            AuroraApp.events.installerEvent.collect { events += it }
        }
        // The lock InstallerBase.cancelInstall takes; none means there is no such lock
        LockRecordingSession.cancelLock = runCatching {
            InstallerBase::class.java.getDeclaredField("preparations")
                .apply { isAccessible = true }
                .get(installer)
        }.getOrNull()
        LockRecordingSession.lockHeldOnCommit.clear()
    }

    @After
    fun stopCollecting() {
        collector.cancel()
    }

    @Test
    fun cancelWhileTheSplitsAreWrittenInstallsNothing() {
        val split = pipe(PACKAGE, 1)
        val worker = installInBackground(download(PACKAGE, 1))

        write(split) { cancel(PACKAGE) }
        finish(worker)

        assertThat(committed()).isEmpty()
        assertThat(packageInstaller.allSessions).isEmpty()
        assertThat(events.filterIsInstance<InstallerEvent.Failed>()).isEmpty()
        assertThat(installer.currentSessionId).isNull()
    }

    @Test
    fun anUpdateStartedAgainWhileTheCancelledOneIsStillWrittenIsInstalledAlone() {
        val cancelled = pipe(PACKAGE, 1)
        val again = pipe(PACKAGE, 2)
        val oldWorker = installInBackground(download(PACKAGE, 1))

        write(cancelled) {
            cancel(PACKAGE)
            val newWorker = installInBackground(download(PACKAGE, 2))
            write(again) {}
            finish(newWorker)
        }
        finish(oldWorker)

        assertThat(committed().map { it.getLongExtra(EXTRA_VERSION_CODE, -1) })
            .containsExactly(2L)
        assertThat(events.filterIsInstance<InstallerEvent.Failed>()).isEmpty()
    }

    @Test
    fun cancelForAnotherAppLeavesTheInstallAlone() {
        val split = pipe(PACKAGE, 1)
        val worker = installInBackground(download(PACKAGE, 1))

        write(split) { cancel(OTHER_PACKAGE) }
        finish(worker)

        assertThat(committed().map { it.getStringExtra(EXTRA_PACKAGE_NAME) })
            .containsExactly(PACKAGE)
    }

    /**
     * A cancel cannot fall between the check whether the install was cancelled and its commit:
     * the commit holds the lock the cancel takes, see [InstallerBase.handOver]
     */
    @Test
    fun theCommitHoldsTheLockACancelTakes() {
        split(PACKAGE, 1)

        installer.install(download(PACKAGE, 1))

        assertThat(LockRecordingSession.lockHeldOnCommit).containsExactly(true)
    }

    /** Pins today's behaviour: a cancel when nothing is being prepared is not kept for later */
    @Test
    fun cancelBeforeTheInstallDoesNotStopALaterInstall() {
        split(PACKAGE, 1)

        cancel(PACKAGE)
        installer.install(download(PACKAGE, 1))

        assertThat(committed().map { it.getStringExtra(EXTRA_PACKAGE_NAME) })
            .containsExactly(PACKAGE)
    }

    /** Pins today's behaviour for a session already committed, see [SessionInstaller.consumeAbandoned] */
    @Test
    fun cancelAfterTheCommitAbandonsTheCommittedSession() {
        split(PACKAGE, 1)
        installer.install(download(PACKAGE, 1))
        val sessionId = packageInstaller.allSessions.single().sessionId

        cancel(PACKAGE)

        assertThat(packageInstaller.allSessions).isEmpty()
        assertThat(SessionInstaller.consumeAbandoned(sessionId)).isTrue()
        assertThat(installer.currentSessionId).isNull()
    }

    /** Cancels like [com.aurora.store.data.helper.DownloadHelper.cancelDownload] does */
    private fun cancel(packageName: String) {
        println("test: cancelling $packageName on ${Thread.currentThread().name}")
        installer.cancelInstall(packageName)
    }

    /** Status receivers of committed sessions; the shadow sends one on every commit */
    private fun committed(): List<Intent> = shadowOf(context as Application).broadcastIntents
        .filter { it.action == ACTION_INSTALL_STATUS }

    private fun splitFile(packageName: String, versionCode: Long): File =
        File(PathUtil.getAppDownloadDir(context, packageName, versionCode), "base.apk")
            .also { it.parentFile!!.mkdirs() }

    private fun split(packageName: String, versionCode: Long): File =
        splitFile(packageName, versionCode).also { it.writeBytes(ByteArray(SPLIT_SIZE)) }

    /** A split the installer can only read while the test writes it, see [write] */
    private fun pipe(packageName: String, versionCode: Long): File {
        val file = splitFile(packageName, versionCode)
        val exitCode = ProcessBuilder("/usr/bin/mkfifo", file.path).start().waitFor()
        check(exitCode == 0) { "mkfifo $file failed with $exitCode" }
        return file
    }

    /**
     * Writes the split [pipe]. Opening it returns only once the installer opened it to copy it
     * into the session, so [whileWriting] runs while the session is being written.
     */
    private fun write(pipe: File, whileWriting: () -> Unit) {
        FileOutputStream(pipe).use { output ->
            whileWriting()
            output.write(ByteArray(SPLIT_SIZE))
        }
    }

    private fun installInBackground(download: Download): Thread =
        thread(start = false, name = "install ${download.versionCode}") {
            installer.install(download)
        }.apply {
            setUncaughtExceptionHandler { _, throwable -> crashes += throwable }
            start()
        }

    private fun finish(worker: Thread) {
        worker.join(TIMEOUT_MS)
        assertThat(worker.isAlive).isFalse()
        assertThat(crashes).isEmpty()
    }

    private fun download(packageName: String, versionCode: Long) = Download(
        packageName = packageName,
        versionCode = versionCode,
        offerType = 1,
        isInstalled = true,
        displayName = packageName,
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
        const val OTHER_PACKAGE = "com.example.other"
        const val SPLIT_SIZE = 16
        const val TIMEOUT_MS = 10_000L
    }
}
