/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.viewmodel.details

import com.aurora.store.data.model.AppState
import com.aurora.store.data.model.DownloadStatus
import com.aurora.store.data.room.download.Download
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DownloadStateTest {

    private fun download(status: DownloadStatus, saveOnly: Boolean = false) = Download(
        packageName = "com.example.app",
        versionCode = 5014,
        offerType = 1,
        isInstalled = true,
        displayName = "Example",
        iconURL = "",
        size = 1,
        id = 0,
        status = status,
        progress = 100,
        speed = 0,
        timeRemaining = 0,
        totalFiles = 1,
        downloadedFiles = 1,
        fileList = emptyList(),
        sharedLibs = emptyList(),
        saveOnly = saveOnly
    )

    private fun state(download: Download, installedVersionCode: Long?) =
        downloadState(download, installedVersionCode, default = { AppState.Updatable })

    @Test
    fun aDownloadedUpdateShowsAsInstallingNotAsUpdatable() {
        // The older version is installed until the installer's first progress arrives
        assertThat(state(download(DownloadStatus.COMPLETED), installedVersionCode = 5013))
            .isEqualTo(AppState.Installing(0F))
    }

    @Test
    fun anUpdateBeingInstalledShowsAsInstallingNotAsUpdatable() {
        assertThat(state(download(DownloadStatus.INSTALLING), installedVersionCode = 5013))
            .isEqualTo(AppState.Installing(0F))
    }

    @Test
    fun aDownloadedAppNotInstalledYetShowsAsInstalling() {
        assertThat(state(download(DownloadStatus.COMPLETED), installedVersionCode = null))
            .isEqualTo(AppState.Installing(0F))
    }

    @Test
    fun aDownloadWhoseVersionIsInstalledShowsTheAppAsItIs() {
        assertThat(state(download(DownloadStatus.COMPLETED), installedVersionCode = 5014))
            .isEqualTo(AppState.Updatable)
        assertThat(state(download(DownloadStatus.INSTALLING), installedVersionCode = 5014))
            .isEqualTo(AppState.Updatable)
    }

    @Test
    fun savedFilesShowTheAppAsItIs() {
        val saved = download(DownloadStatus.COMPLETED, saveOnly = true)

        assertThat(state(saved, installedVersionCode = 5013)).isEqualTo(AppState.Updatable)
    }
}
