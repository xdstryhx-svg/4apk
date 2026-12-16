/*
 * SPDX-FileCopyrightText: 2021 Aurora OSS
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.aurora.store.AuroraApp
import com.aurora.store.data.event.InstallerEvent
import com.aurora.store.data.installer.AppInstaller
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
open class PackageManagerReceiver : BroadcastReceiver() {

    @Inject
    lateinit var appInstaller: AppInstaller

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != null && intent.data != null) {
            val packageName = intent.data!!.encodedSchemeSpecificPart

            installerEventFor(
                action = intent.action,
                packageName = packageName,
                isReplacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
            )?.let { AuroraApp.events.send(it) }

            // Clear installation queue
            appInstaller.getPreferredInstaller().removeFromInstallQueue(packageName)
        }
    }
}

/**
 * The installer event of a broadcast about [packageName]. Android replaces an installed app with
 * another version by removing and adding it again, both broadcasts with EXTRA_REPLACING
 * ([isReplacing]): that is an install, not an uninstall. Reported as one, it deleted the app's row
 * in the Updates list (see UpdateHelper), also after installing a version older than the row's,
 * so the app vanished until the next check for updates.
 */
internal fun installerEventFor(
    action: String?,
    packageName: String,
    isReplacing: Boolean
): InstallerEvent? = when (action) {
    Intent.ACTION_PACKAGE_ADDED -> InstallerEvent.Installed(packageName)
    Intent.ACTION_PACKAGE_REMOVED ->
        if (isReplacing) null else InstallerEvent.Uninstalled(packageName)
    else -> null
}
