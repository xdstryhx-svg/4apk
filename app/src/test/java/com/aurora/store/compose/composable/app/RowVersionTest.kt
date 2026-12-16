/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.compose.composable.app

import com.aurora.gplayapi.model.AppFile
import com.aurora.store.data.model.DownloadStatus
import com.aurora.store.data.room.download.Download
import com.aurora.store.data.room.download.SharedLib
import com.aurora.store.data.room.update.Update
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RowVersionTest {

    private val update = Update(
        packageName = "com.example.app",
        versionCode = 200,
        versionName = "2.0",
        displayName = "Example",
        iconURL = "",
        changelog = "",
        id = 0,
        developerName = "",
        size = 5_000,
        updatedOn = "",
        hasValidCert = true,
        offerType = 1,
        fileList = emptyList(),
        sharedLibs = emptyList(),
        downloadSize = 1_200
    )

    private fun download(
        versionCode: Long,
        fileList: List<AppFile> = emptyList(),
        sharedLibs: List<SharedLib> = emptyList()
    ) = Download(
        packageName = update.packageName,
        versionCode = versionCode,
        offerType = 1,
        isInstalled = true,
        displayName = "Example",
        iconURL = "",
        // Enqueued from the app's details, with the size of the version shown there
        size = 5_000,
        id = 0,
        status = DownloadStatus.DOWNLOADING,
        progress = 0,
        speed = 0,
        timeRemaining = 0,
        totalFiles = 1,
        downloadedFiles = 0,
        fileList = fileList,
        sharedLibs = sharedLibs
    )

    @Test
    fun withoutADownloadTheRowNamesTheListedUpdate() {
        assertThat(rowVersion(update, null)).isEqualTo(RowVersion("2.0", 1_200))
        // Play sent no file sizes to estimate the download with
        assertThat(rowVersion(update.copy(downloadSize = 0), null))
            .isEqualTo(RowVersion("2.0", 5_000))
    }

    @Test
    fun aDownloadOfTheListedVersionKeepsTheListedNameAndSize() {
        val download = download(200, fileList = listOf(AppFile(name = "base.apk", size = 4_000)))

        assertThat(rowVersion(update, download)).isEqualTo(RowVersion("2.0", 1_200))
    }

    @Test
    fun aDownloadOfAnotherVersionNamesItsVersionAndTheSizeOfItsFiles() {
        // E.g. an older version picked by manual download, once Play sent its files
        val download = download(
            150,
            fileList = listOf(
                AppFile(name = "base.apk", size = 3_000),
                AppFile(name = "config.xhdpi.apk", type = AppFile.Type.SPLIT, size = 500)
            ),
            sharedLibs = listOf(
                SharedLib("com.example.lib", 150, listOf(AppFile(name = "lib.apk", size = 1_000)))
            )
        )

        assertThat(rowVersion(update, download)).isEqualTo(RowVersion("150", 4_500))
    }

    @Test
    fun aDownloadOfAnotherVersionNamesNoSizeBeforePlaySentItsFiles() {
        assertThat(rowVersion(update, download(150))).isEqualTo(RowVersion("150", null))
    }
}
