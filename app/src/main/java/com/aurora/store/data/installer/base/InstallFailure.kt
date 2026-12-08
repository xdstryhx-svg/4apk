/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.installer.base

/**
 * An install failure that its status alone does not explain. Android folds many failures into one
 * public status, e.g. a version downgrade into `STATUS_FAILURE_INVALID` ("Invalid or corrupted
 * APK"); the detail is only in the status message
 * ([android.content.pm.PackageInstaller.EXTRA_STATUS_MESSAGE]), which starts with the internal
 * `INSTALL_FAILED_*` name.
 */
sealed interface InstallFailure {

    /** The APK is older than the installed version, which Android only allows after uninstalling */
    data object Downgrade : InstallFailure
}

/**
 * The failure named in [statusMessage], the installer's detail message or the output of `pm`, or
 * null when its status explains it as well as Aurora can.
 */
internal fun installFailureOf(statusMessage: String?): InstallFailure? = when {
    statusMessage == null -> null
    "INSTALL_FAILED_VERSION_DOWNGRADE" in statusMessage -> InstallFailure.Downgrade
    else -> null
}

/**
 * Whether [versionCode] is older than the installed [installedVersionCode] (null when the app is
 * not installed). Android refuses such an install unless the app is uninstalled first, which
 * loses its data, or the device is rooted and modified for it. None of Aurora's installers asks
 * Android to allow a downgrade, the root installer neither (`pm install-create -r` without `-d`).
 */
fun isDowngrade(versionCode: Long, installedVersionCode: Long?): Boolean =
    installedVersionCode != null && versionCode < installedVersionCode
