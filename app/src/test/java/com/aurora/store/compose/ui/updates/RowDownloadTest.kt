/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.compose.ui.updates

import com.aurora.store.data.model.DownloadStatus
import com.aurora.store.data.room.download.Download
import com.aurora.store.data.room.update.Update
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class RowDownloadTest {

    private val update = Update(
        packageName = "com.example.app",
        versionCode = 200,
        versionName = "2.0",
        displayName = "Example",
        iconURL = "",
        changelog = "",
        id = 0,
        developerName = "",
        size = 1,
        updatedOn = "",
        hasValidCert = true,
        offerType = 1,
        fileList = emptyList(),
        sharedLibs = emptyList()
    )

    private fun download(
        status: DownloadStatus,
        versionCode: Long = update.versionCode,
        packageName: String = update.packageName
    ) = Download(
        packageName = packageName,
        versionCode = versionCode,
        offerType = 1,
        isInstalled = true,
        displayName = "Example",
        iconURL = "",
        size = 1,
        id = 0,
        status = status,
        progress = 0,
        speed = 0,
        timeRemaining = 0,
        totalFiles = 1,
        downloadedFiles = 0,
        fileList = emptyList(),
        sharedLibs = emptyList()
    )

    private val activeStates = listOf(
        DownloadStatus.QUEUED,
        DownloadStatus.PURCHASING,
        DownloadStatus.DOWNLOADING,
        DownloadStatus.VERIFYING,
        DownloadStatus.INSTALLING,
        DownloadStatus.AWAITING_INSTALL
    )

    @Test
    fun aDownloadOfTheListedVersionBelongsToItsRowInEveryState() {
        DownloadStatus.entries.forEach { status ->
            val download = download(status)

            assertWithMessage(status.name)
                .that(rowDownload(update, listOf(download), emptySet()))
                .isEqualTo(download)
        }
    }

    @Test
    fun anActiveDownloadOfAnotherVersionBelongsToTheRow() {
        // Started from the app's details, e.g. an older version through manual download
        activeStates.forEach { status ->
            val download = download(status, versionCode = 150)

            assertWithMessage(status.name)
                .that(rowDownload(update, listOf(download), emptySet()))
                .isEqualTo(download)
        }
    }

    @Test
    fun aFinishedDownloadOfAnotherVersionDoesNotBelongToTheRow() {
        (DownloadStatus.entries - activeStates.toSet()).forEach { status ->
            val download = download(status, versionCode = 150)

            assertWithMessage(status.name)
                .that(rowDownload(update, listOf(download), emptySet()))
                .isNull()
        }
    }

    @Test
    fun aDownloadOfAnotherPackageNeverBelongsToTheRow() {
        val other = download(DownloadStatus.DOWNLOADING, packageName = "com.example.other")

        assertThat(rowDownload(update, listOf(other), emptySet())).isNull()
    }

    @Test
    fun aConfirmedInstallOfAnotherVersionShowsAsInstalling() {
        val awaiting = download(DownloadStatus.AWAITING_INSTALL, versionCode = 150)

        val shown = rowDownload(update, listOf(awaiting), installing = setOf(update.packageName))

        assertThat(shown?.status).isEqualTo(DownloadStatus.INSTALLING)
        assertThat(shown?.versionCode).isEqualTo(150)
    }
}
