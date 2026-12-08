/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.helper

import android.content.Context
import android.util.Log
import com.aurora.gplayapi.PlayClient
import com.aurora.gplayapi.android.InstalledPatchBase
import com.aurora.gplayapi.model.App
import com.aurora.gplayapi.model.InstalledApp
import com.aurora.store.data.providers.AuthProvider
import com.aurora.store.data.room.update.Update
import com.aurora.store.data.room.update.UpdateDao
import com.aurora.store.module.NoAuth
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val TAG = "UpdateDetails"

/**
 * App details as the check for updates asks Play for them, also used to fetch the newest version
 * of a single update right before it is downloaded, see [newest].
 */
class UpdateDetails @Inject constructor(
    @ApplicationContext private val context: Context,
    private val authProvider: AuthProvider,
    private val playClient: PlayClient,
    @NoAuth private val noAuthPlayClient: PlayClient,
    private val phoneBuilds: PhoneBuilds,
    private val updateDao: UpdateDao
) {

    /**
     * Details of [packageNames], each sent with its installed copy so Play prices its update as a
     * patch. A dispensed account answers for its own country: see [detailsAccountlessFirst]. An
     * app Play does not deliver to this device comes as the phone build or not at all, except
     * those in [keep]: see [withPhoneBuilds].
     */
    suspend fun details(packageNames: List<String>, keep: Set<String> = emptySet()): List<Offer> =
        withContext(Dispatchers.IO) {
            val installed = installedApps(packageNames)
            fun detailsWith(client: PlayClient): suspend (List<String>) -> List<App> = { names ->
                client.apps.details(names, installed = installed.filter { it.packageName in names })
            }
            val usesDispensedAccount = authProvider.isAnonymous && authProvider.authData != null
            val apps = if (usesDispensedAccount) {
                detailsAccountlessFirst(
                    packageNames = packageNames,
                    accountless = detailsWith(noAuthPlayClient),
                    withAccount = detailsWith(playClient)
                )
            } else {
                detailsWith(playClient)(packageNames)
            }
            withPhoneBuilds(
                apps = apps,
                asPhone = detailsWith(phoneBuilds.client).takeIf { phoneBuilds.isAllowed },
                keep = keep
            )
        }

    /**
     * The update to download for [update]: a version Play offers by now that is newer than the
     * one an earlier check stored, or [update] itself. A newer version replaces the stored row, so
     * the Updates list shows what is being downloaded.
     */
    suspend fun newest(update: Update): Update {
        val newest = lookUpNewest(update)
        if (newest !== update) {
            Log.i(TAG, "${update.packageName}: ${newest.versionCode}, not ${update.versionCode}")
            updateDao.insertAll(listOf(newest))
        }
        return newest
    }

    /**
     * A version Play offers by now that is newer than [update], or [update] itself, also when Play
     * could not be asked. Unlike [newest] it leaves the stored row alone.
     */
    suspend fun lookUpNewest(update: Update): Update {
        if (update.isSelfUpdate(context)) return update
        var offer: Offer? = null
        return newestUpdate(
            update = update,
            newest = { packageName ->
                details(listOf(packageName)).firstOrNull().also { offer = it }?.app
            },
            toUpdate = { app ->
                withContext(Dispatchers.IO) {
                    Update.fromApp(
                        context,
                        app,
                        isIncompatible = update.isIncompatible,
                        asPhone = offer?.asPhone == true
                    )
                }
            }
        )
    }

    /**
     * The installed copy of each of [packageNames], sent with the details so Play prices each
     * update as a patch against it; a package whose copy cannot be read is asked for without one.
     * Reads each base APK's manifest and signing block, so call it off the main thread.
     */
    private fun installedApps(packageNames: List<String>): List<InstalledApp> =
        packageNames.distinct().mapNotNull { packageName ->
            try {
                InstalledPatchBase.installedApp(context, packageName)
            } catch (exception: Exception) {
                Log.w(TAG, "Failed to read the installed copy of $packageName", exception)
                null
            }
        }
}

/**
 * The update to download for [update], listed by an earlier check for updates: the [newest]
 * version Play offers now when it is newer, as [toUpdate] makes it, or else [update] itself, also
 * when Play could not be asked. Downloading the stored version installed an update that a newer
 * one had already replaced, so it showed up again with the next check.
 */
internal suspend fun newestUpdate(
    update: Update,
    newest: suspend (packageName: String) -> App?,
    toUpdate: suspend (App) -> Update,
    warn: (String, Exception) -> Unit = { message, exception -> Log.w(TAG, message, exception) }
): Update {
    val app = try {
        newest(update.packageName)
    } catch (exception: CancellationException) {
        throw exception
    } catch (exception: Exception) {
        warn("Failed to fetch the newest version of ${update.packageName}", exception)
        null
    }
    if (app == null || app.displayName.isEmpty() || app.versionCode <= update.versionCode) {
        return update
    }
    return toUpdate(app)
}
