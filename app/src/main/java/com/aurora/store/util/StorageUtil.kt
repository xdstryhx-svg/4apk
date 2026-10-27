/*
 * SPDX-FileCopyrightText: 2026 Aurora OSS
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.util

import android.content.Context
import android.content.Intent
import android.os.storage.StorageManager
import android.provider.Settings
import android.util.Log
import com.aurora.extensions.TAG
import com.aurora.extensions.isNMR1AndAbove
import com.aurora.store.data.model.StorageRequirement
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object StorageUtil {

    private const val BUFFER_BYTES = 64L * 1024 * 1024

    /**
     * Play reports only the download size, so the install copy is approximated as the same
     * again. Returns 0 for an unknown size, so a 0-byte app is never blocked on a guess.
     */
    fun requiredBytes(downloadSizes: List<Long>): Long {
        val total = downloadSizes.filter { it > 0 }.sumOf { it * 2 }
        return if (total > 0) total + BUFFER_BYTES else 0
    }

    // Defaults of the system's low-storage threshold: 5 % of the volume, at most 500 MiB.
    private const val LOW_STORAGE_PERCENT = 5L
    private const val LOW_STORAGE_MAX_BYTES = 500L * 1024 * 1024

    /**
     * Space downloads may use: what is free without deleting any cache, minus what Android
     * keeps free by trimming app caches. Once free space falls below 150 % of its low-storage
     * threshold, the system trims caches back to 200 %, starting with the apps furthest above
     * their cache quota. Downloads live in this app's cache and exceed its quota, so they are
     * the first to go: a download crossing that line loses its own files, and so does a
     * download that is waiting to be installed. Counting other apps' cache as available, or
     * reserving space with [StorageManager.allocateBytes], has the same effect.
     */
    suspend fun availableBytes(context: Context): Long = withContext(Dispatchers.IO) {
        val dir = PathUtil.getDownloadDirectory(context).apply { mkdirs() }
        val lowBytes = minOf(dir.totalSpace / 100 * LOW_STORAGE_PERCENT, LOW_STORAGE_MAX_BYTES)
        (dir.usableSpace - lowBytes * 3 / 2).coerceAtLeast(0)
    }

    suspend fun check(
        context: Context,
        downloadSizes: List<Long>,
        appName: String? = null
    ): StorageRequirement = StorageRequirement(
        required = requiredBytes(downloadSizes),
        available = availableBytes(context),
        appName = appName,
        appCount = downloadSizes.size
    )

    /**
     * Check for apps that are downloaded one after another. Each download makes sure it fits when
     * it starts and first waits for pending installs to free their space, so a batch is only
     * refused when not even its smallest app fits on its own. Adding all sizes up would refuse
     * updates that fit one at a time, as downloaded APKs are deleted after install by default.
     *
     * @param apps name and download size of each app that still has to be downloaded
     */
    suspend fun checkQueue(context: Context, apps: List<Pair<String, Long>>): StorageRequirement {
        val smallest = apps.minByOrNull { it.second }
        return check(context, listOfNotNull(smallest?.second), smallest?.first)
    }

    fun openFreeUpSpace(context: Context) {
        val intent = if (isNMR1AndAbove) {
            Intent(StorageManager.ACTION_MANAGE_STORAGE)
        } else {
            Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
        }

        runCatching { context.startActivity(intent) }.recoverCatching {
            context.startActivity(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
        }.onFailure { Log.e(TAG, "Failed to open storage settings", it) }
    }
}
