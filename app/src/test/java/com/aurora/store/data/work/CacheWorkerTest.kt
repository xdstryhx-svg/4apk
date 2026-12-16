/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.work

import com.aurora.store.data.model.DownloadStatus
import com.aurora.store.data.room.download.Download
import com.google.common.truth.Truth.assertThat
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import org.junit.Test

class CacheWorkerTest {

    private val now = 1_800_000_000_000L

    private fun download(packageName: String, status: DownloadStatus) = Download(
        packageName = packageName,
        versionCode = 7,
        offerType = 1,
        isInstalled = true,
        displayName = packageName,
        iconURL = "",
        size = 0,
        id = 0,
        status = status,
        progress = 0,
        speed = 0,
        timeRemaining = 0,
        totalFiles = 1,
        downloadedFiles = 1,
        fileList = emptyList(),
        sharedLibs = emptyList()
    )

    @Test
    fun filesYoungerThanTheCacheDurationAreKept() {
        val lastModified = now - 25.minutes.inWholeMilliseconds

        assertThat(CacheWorker.isExpired(lastModified, now, 6.hours)).isFalse()
    }

    @Test
    fun filesOlderThanTheCacheDurationExpire() {
        val lastModified = now - 7.hours.inWholeMilliseconds

        assertThat(CacheWorker.isExpired(lastModified, now, 6.hours)).isTrue()
    }

    @Test
    fun downloadsWaitingForTheInstallerKeepTheirFiles() {
        val downloads = listOf(
            download("com.example.awaiting", DownloadStatus.AWAITING_INSTALL),
            download("com.example.installing", DownloadStatus.INSTALLING),
            download("com.example.completed", DownloadStatus.COMPLETED),
            download("com.example.installed", DownloadStatus.INSTALLED)
        )

        assertThat(CacheWorker.protectedVersions(downloads)).containsExactly(
            "com.example.awaiting" to 7L,
            "com.example.installing" to 7L,
            "com.example.completed" to 7L
        )
    }
}
