/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.helper

import android.util.Log
import com.aurora.gplayapi.PlayException
import com.aurora.gplayapi.model.App

private const val TAG = "AccountlessFirstDetails"

/**
 * App details for a dispensed account, asked without an account first.
 *
 * A dispensed account is one of many Google accounts from all over the world, handed out at
 * random, and Play answers for that account's country. An app it doesn't offer there comes back
 * without a version: its update never shows in the update list, and its details page offers no
 * update. Without an account Play answers for the country the device is in, as the Play Store
 * does, and that is also where downloads come from (see `DownloadWorker.playClientFor`). Only
 * what comes back without a version that way is asked with the account.
 *
 * @param packageNames The apps to fetch.
 * @param accountless Fetches details without an account.
 * @param withAccount Fetches details with the dispensed account.
 * @param warn Reports a lane that failed, so the other one answered.
 * @return One [App] per package either lane knows, with a version where one of them has it.
 */
internal suspend fun detailsAccountlessFirst(
    packageNames: List<String>,
    accountless: suspend (List<String>) -> List<App>,
    withAccount: suspend (List<String>) -> List<App>,
    warn: (String, Exception) -> Unit = { message, exception -> Log.w(TAG, message, exception) }
): List<App> {
    val requested = packageNames.distinct()
    val withoutAccount = try {
        accountless(requested)
    } catch (exception: PlayException) {
        warn("Details without an account failed, asking with the account", exception)
        return withAccount(requested)
    }.filter { it.packageName in requested }.associateBy { it.packageName }

    val complete = withoutAccount.values.filter { it.hasVersion() }
    val missing = requested.filterNot { withoutAccount[it]?.hasVersion() == true }
    if (missing.isEmpty()) return complete

    val fromAccount = try {
        withAccount(missing).associateBy { it.packageName }
    } catch (exception: PlayException) {
        warn("Details with the account failed for ${missing.size} apps", exception)
        emptyMap()
    }
    return complete + missing.mapNotNull { packageName ->
        fromAccount[packageName]?.takeIf { it.hasVersion() }
            ?: withoutAccount[packageName]
            ?: fromAccount[packageName]
    }
}

private fun App.hasVersion() = versionCode > 0 && displayName.isNotEmpty()
