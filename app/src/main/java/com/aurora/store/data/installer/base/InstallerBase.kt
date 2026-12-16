/*
 * SPDX-FileCopyrightText: 2021 Aurora OSS
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.installer.base

import android.content.Context
import android.content.pm.PackageInstaller
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import com.aurora.extensions.TAG
import com.aurora.store.AuroraApp
import com.aurora.store.BuildConfig
import com.aurora.store.R
import com.aurora.store.data.event.InstallerEvent
import com.aurora.store.data.room.download.Download
import com.aurora.store.util.NotificationUtil
import com.aurora.store.util.PathUtil
import com.aurora.store.util.Preferences
import com.aurora.store.util.Preferences.PREFERENCE_AUTO_DELETE
import java.io.File

abstract class InstallerBase(private val context: Context) : IInstaller {

    companion object {
        fun notifyInstallation(context: Context, displayName: String, packageName: String) {
            NotificationUtil.notifyInstalled(context, displayName, packageName)
        }

        fun getErrorString(context: Context, status: Int): String = when (status) {
            PackageInstaller.STATUS_FAILURE_ABORTED -> context.getString(
                R.string.installer_status_aborted
            )

            PackageInstaller.STATUS_FAILURE_BLOCKED -> context.getString(
                R.string.installer_status_failure_blocked
            )

            PackageInstaller.STATUS_FAILURE_CONFLICT -> context.getString(
                R.string.installer_status_failure_conflict
            )

            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> context.getString(
                R.string.installer_status_failure_incompatible
            )

            PackageInstaller.STATUS_FAILURE_INVALID -> context.getString(
                R.string.installer_status_failure_invalid
            )

            PackageInstaller.STATUS_FAILURE_STORAGE -> context.getString(
                R.string.installer_status_failure_storage
            )

            else -> context.getString(R.string.installer_status_failure)
        }

        /**
         * The reason of a failed install, from the installer's [statusMessage] where it says more
         * than the [status], see [InstallFailure].
         */
        fun getErrorString(context: Context, status: Int, statusMessage: String?): String =
            when (val failure = installFailureOf(statusMessage)) {
                InstallFailure.Downgrade -> context.getString(
                    R.string.installer_status_failure_downgrade
                )

                is InstallFailure.OwnedByInstalledApp -> context.getString(
                    R.string.installer_status_failure_owned_by,
                    appLabel(context, failure.packageName),
                    failure.packageName
                )

                null -> getErrorString(context, status)
            }

        /** The name the installed [packageName] shows under, or the package name */
        private fun appLabel(context: Context, packageName: String): String = runCatching {
            val packageManager = context.packageManager
            packageManager.getApplicationLabel(
                packageManager.getApplicationInfo(packageName, 0)
            ).toString()
        }.getOrDefault(packageName)
    }

    var download: Download? = null
        private set

    /**
     * Installs being prepared, see [preparing]. Also the lock under which a cancel and the
     * hand-over of a prepared install exclude each other.
     */
    private val preparations = mutableListOf<Preparation>()

    /** An install whose files are still being written into its session(s), nothing committed */
    protected class Preparation(val packageName: String) {
        /** Set by [cancelInstall], read and written under the lock of [preparations] */
        var cancelled = false
    }

    override fun install(download: Download) {
        this.download = download
    }

    /**
     * Runs [prepare], which writes the install of [packageName] into its session(s). Writing the
     * splits of a large app takes seconds, and a cancel meanwhile cannot take the sessions away
     * from the thread still writing them. It marks the preparation instead, and [handOver] then
     * refuses to commit it.
     */
    protected fun <T> preparing(packageName: String, prepare: (Preparation) -> T): T {
        val preparation = Preparation(packageName)
        synchronized(preparations) { preparations.add(preparation) }
        try {
            return prepare(preparation)
        } finally {
            synchronized(preparations) { preparations.remove(preparation) }
        }
    }

    /**
     * Hands the prepared install over with [commit], unless the user cancelled it meanwhile;
     * then the caller discards its sessions, nothing is reported as failed.
     *
     * [commit] runs under the lock [cancelInstall] takes, so a cancel comes either before it and
     * nothing is committed, or after it and finds what it queued, see [cancelHandedOver].
     * @return whether [commit] ran
     */
    protected fun handOver(preparation: Preparation, commit: () -> Unit = {}): Boolean {
        val handedOver = synchronized(preparations) {
            if (!preparation.cancelled) commit()
            !preparation.cancelled
        }
        if (!handedOver) {
            Log.i(TAG, "Install of ${preparation.packageName} cancelled while being prepared")
            removeFromInstallQueue(preparation.packageName)
        }
        return handedOver
    }

    final override fun cancelInstall(packageName: String) {
        synchronized(preparations) {
            preparations.filter { it.packageName == packageName }.forEach { it.cancelled = true }
            cancelHandedOver(packageName)
        }
    }

    /** Ends what was already handed over for [packageName], as far as the installer can */
    protected open fun cancelHandedOver(packageName: String) {}

    override fun clearQueue() {
        AuroraApp.enqueuedInstalls.clear()
    }

    override fun isAlreadyQueued(packageName: String): Boolean =
        AuroraApp.enqueuedInstalls.contains(packageName)

    override fun removeFromInstallQueue(packageName: String) {
        AuroraApp.enqueuedInstalls.remove(packageName)
    }

    fun onInstallationSuccess() {
        download?.let {
            notifyInstallation(context, it.displayName, it.packageName)
            if (Preferences.getBoolean(context, PREFERENCE_AUTO_DELETE, true)) {
                PathUtil.getAppDownloadDir(context, it.packageName, it.versionCode)
                    .deleteRecursively()
            }
        }
    }

    open fun postError(packageName: String, error: String?, extra: String?) {
        Log.e(TAG, "Installer Error :$error")
        AuroraApp.events.send(
            InstallerEvent.Failed(
                packageName = packageName,
                error = error,
                extra = extra
            )
        )
    }

    fun getFiles(
        packageName: String,
        versionCode: Long,
        sharedLibPackageName: String = ""
    ): List<File> {
        val downloadDir = if (sharedLibPackageName.isNotBlank()) {
            PathUtil.getLibDownloadDir(context, packageName, versionCode, sharedLibPackageName)
        } else {
            PathUtil.getAppDownloadDir(context, packageName, versionCode)
        }
        return downloadDir.listFiles()!!.filter { it.path.endsWith(".apk") }
    }

    fun getUri(file: File): Uri = FileProvider.getUriForFile(
        context,
        "${BuildConfig.APPLICATION_ID}.fileProvider",
        file
    )
}
