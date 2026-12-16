/*
 * SPDX-FileCopyrightText: 2021 Aurora OSS
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.installer

import android.content.Context
import android.os.Process
import android.util.Log
import androidx.annotation.VisibleForTesting
import com.aurora.extensions.TAG
import com.aurora.store.AuroraApp
import com.aurora.store.R
import com.aurora.store.data.event.InstallerEvent
import com.aurora.store.data.installer.base.InstallerBase
import com.aurora.store.data.model.Installer
import com.aurora.store.data.model.InstallerInfo
import com.aurora.store.data.room.download.Download
import com.aurora.store.util.PackageUtil.isSharedLibraryInstalled
import com.topjohnwu.superuser.Shell
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.regex.Pattern
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RootInstaller @Inject constructor(
    @ApplicationContext private val context: Context
) : InstallerBase(context) {

    companion object {
        const val PLAY_PACKAGE_NAME = "com.android.vending"

        val installerInfo: InstallerInfo
            get() = InstallerInfo(
                id = 2,
                installer = Installer.ROOT,
                installerPackageNames = listOf(PLAY_PACKAGE_NAME),
                title = R.string.pref_install_mode_root,
                subtitle = R.string.root_installer_subtitle,
                description = R.string.root_installer_desc
            )
    }

    /** Whether the shell runs as root; tests put a stand-in here */
    @VisibleForTesting
    internal var hasRoot: () -> Boolean = { Shell.getShell().isRoot }

    /** Runs [command] in the root shell; tests put a stand-in here */
    @VisibleForTesting
    internal var shell: (command: String) -> Shell.Result = { Shell.cmd(it).exec() }

    override fun install(download: Download) {
        super.install(download)
        if (isAlreadyQueued(download.packageName)) {
            Log.i(TAG, "${download.packageName} already queued")
        } else {
            if (hasRoot()) {
                preparing(download.packageName) { preparation ->
                    download.sharedLibs.forEach {
                        // Shared library packages cannot be updated
                        if (!isSharedLibraryInstalled(context, it.packageName, it.versionCode)) {
                            xInstall(preparation, download.versionCode, it.packageName)
                        }
                    }
                    xInstall(preparation, download.versionCode)
                }
            } else {
                postError(
                    download.packageName,
                    context.getString(R.string.installer_status_failure),
                    context.getString(R.string.installer_root_unavailable)
                )
                Log.e(
                    TAG,
                    " >>>>>>>>>>>>>>>>>>>>>>>>>> NO ROOT ACCESS <<<<<<<<<<<<<<<<<<<<<<<<<<<<<"
                )
            }
        }
    }

    private fun xInstall(
        preparation: Preparation,
        versionCode: Long,
        sharedLibPkgName: String = ""
    ) {
        val packageName = preparation.packageName
        var totalSize = 0

        for (file in getFiles(packageName, versionCode, sharedLibPkgName)) {
            totalSize += file.length().toInt()
        }

        val userId = Process.myUid() / 100_000
        val result: Shell.Result =
            shell("pm install-create -i $PLAY_PACKAGE_NAME --user $userId -r -S $totalSize")

        val response = result.out

        val sessionIdPattern = Pattern.compile("(\\d+)")
        val sessionIdMatcher = sessionIdPattern.matcher(response[0])
        val found = sessionIdMatcher.find()

        if (found) {
            val sessionId = sessionIdMatcher.group(1)?.toInt()
            if (hasRoot() && sessionId != null) {
                for (file in getFiles(packageName, versionCode, sharedLibPkgName)) {
                    shell(
                        "cat \"${file.absoluteFile}\" | pm install-write -S ${file.length()} $sessionId \"${file.name}\""
                    )
                }

                // Only checked: the commit waits until the app is installed, which a cancel
                // cannot stop, and holding the cancel's lock that long would block it
                if (!handOver(preparation)) {
                    shell("pm install-abandon $sessionId")
                    return
                }

                val shellResult = shell("pm install-commit $sessionId")

                if (shellResult.isSuccess) {
                    // Installation is not yet finished if this is a shared library
                    if (packageName == download?.packageName) {
                        AppInstaller.recordPlayAttributedInstall(context, packageName)
                        onInstallationSuccess()
                    }
                } else {
                    removeFromInstallQueue(packageName)
                    AuroraApp.events.send(
                        InstallerEvent.Failed(
                            packageName = packageName,
                            error = parseError(shellResult)
                        )
                    )
                }
            } else {
                removeFromInstallQueue(packageName)
                postError(
                    packageName,
                    context.getString(R.string.installer_status_failure),
                    context.getString(R.string.installer_root_unavailable)
                )
            }
        } else {
            removeFromInstallQueue(packageName)
            postError(
                packageName,
                context.getString(R.string.installer_status_failure),
                context.getString(R.string.installer_status_failure_session)
            )
        }
    }

    private fun parseError(result: Shell.Result): String = result.err.joinToString(separator = "\n")
}
