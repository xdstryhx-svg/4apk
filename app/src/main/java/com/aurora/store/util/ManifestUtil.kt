/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.util

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.aurora.store.data.installer.AppInstaller
import com.aurora.store.data.model.Installer
import java.util.concurrent.ConcurrentHashMap
import org.xmlpull.v1.XmlPullParser

/**
 * Reads an app's target SDK the way Android's install session does.
 *
 * A silent update ([android.content.pm.PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED])
 * needs the new APK to target a recent SDK. The session takes that value from the light-weight
 * parser (`ApkLiteParseUtils`), which looks the `uses-sdk` attribute up by its *name*
 * `targetSdkVersion`. Some build pipelines strip attribute names from the binary manifest and
 * keep only the resource ids. The full parser still reads the right target SDK there, but the
 * session falls back to the min SDK, or to 1 if that has no name either, so Android asks the user
 * to confirm every update, whoever installed the app. A missing name counts as unreadable here,
 * even with a named min SDK: at worst, such an update is notified instead of installed silently.
 */
object ManifestUtil {

    private const val TAG = "ManifestUtil"
    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"

    // Keyed by APK path, which changes with every install of the app
    private val cache = ConcurrentHashMap<String, Boolean>()

    /**
     * Whether the installed base APK of [packageName] names its target SDK so that the install
     * session can read it. `true` when this can't be told, so nothing changes for apps that
     * can't be inspected.
     */
    fun hasSessionReadableTargetSdk(context: Context, packageName: String): Boolean {
        val path = runCatching {
            context.packageManager.getApplicationInfo(packageName, 0).sourceDir
        }.getOrNull() ?: return true
        return cache.getOrPut(path) {
            hasSessionReadableTargetSdk(context.packageManager, path) ?: true
        }
    }

    /**
     * Those of [packageNames] that Android asks about on every update through the session
     * installer although Aurora installed them, because it can't read their target SDK. Empty
     * below Android 12, where every session install asks anyway, and with other installers.
     */
    fun alwaysPrompted(context: Context, packageNames: Collection<String>): Set<String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return emptySet()
        if (AppInstaller.getCurrentInstaller(context) != Installer.SESSION) return emptySet()
        return packageNames.filterNot { hasSessionReadableTargetSdk(context, it) }.toSet()
    }

    /**
     * Whether [apkPath]'s manifest carries a named `android:targetSdkVersion`, `null` if the
     * manifest can't be read.
     */
    fun hasSessionReadableTargetSdk(packageManager: PackageManager, apkPath: String): Boolean? =
        runCatching {
            val info = packageManager.getPackageArchiveInfo(apkPath, 0)?.applicationInfo
                ?: return null
            info.sourceDir = apkPath
            info.publicSourceDir = apkPath
            val assets = packageManager.getResourcesForApplication(info).assets
            assets.openXmlResourceParser("AndroidManifest.xml").use { parser ->
                var event = parser.next()
                while (event != XmlPullParser.END_DOCUMENT) {
                    if (event == XmlPullParser.START_TAG && parser.name == "uses-sdk") {
                        // Same lookup as ApkLiteParseUtils: by namespace and attribute name
                        return !parser.getAttributeValue(ANDROID_NS, "targetSdkVersion")
                            .isNullOrBlank()
                    }
                    event = parser.next()
                }
                false
            }
        }.onFailure { Log.w(TAG, "Failed to read the manifest of $apkPath", it) }.getOrNull()
}
