/*
 * SPDX-FileCopyrightText: 2026 Aurora OSS
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.room.download

import com.aurora.store.data.model.DownloadStatus
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DownloadIdentityTest {

    @Test
    fun differentVersionsHaveDistinctIdentities() {
        val first = download(100)
        val second = download(101)

        assertThat(first.key).isNotEqualTo(second.key)
        assertThat(first.notificationId).isNotEqualTo(second.notificationId)
    }

    @Test
    fun progressAndStatusDoNotChangeIdentity() {
        val first = download(100)
        val updated = first.copy(progress = 50, status = DownloadStatus.DOWNLOADING)

        assertThat(updated.key).isEqualTo(first.key)
        assertThat(updated.notificationId).isEqualTo(first.notificationId)
    }

    private fun download(versionCode: Long) = Download(
        packageName = "com.example.app",
        versionCode = versionCode,
        offerType = 0,
        isInstalled = false,
        displayName = "Example",
        iconURL = "",
        size = 0,
        id = 0,
        status = DownloadStatus.QUEUED,
        progress = 0,
        speed = 0,
        timeRemaining = 0,
        totalFiles = 0,
        downloadedFiles = 0,
        fileList = emptyList(),
        sharedLibs = emptyList()
    )
}
