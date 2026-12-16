/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.helper

import com.aurora.store.data.model.DownloadStatus
import com.aurora.store.data.room.download.Download
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SaveApkTest {

    private fun download(
        versionCode: Long = 5013,
        status: DownloadStatus = DownloadStatus.QUEUED,
        saveOnly: Boolean = false
    ) = Download(
        packageName = "ch.teleboy",
        versionCode = versionCode,
        offerType = 1,
        isInstalled = true,
        displayName = "Teleboy",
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
        sharedLibs = emptyList(),
        saveOnly = saveOnly
    )

    @Test
    fun aSavedDownloadIsNotInstalledOnceDownloaded() {
        assertThat(download(saveOnly = true).installsWhenDownloaded).isFalse()
        assertThat(download().installsWhenDownloaded).isTrue()
    }

    @Test
    fun savingAVersionThatIsAlreadyDownloadedSavesItsFilesAndInstallsNothing() {
        val existing = download(status = DownloadStatus.COMPLETED)

        val action = enqueueActionFor(existing, download(saveOnly = true), true)

        assertThat(action).isEqualTo(EnqueueAction.SAVE_EXISTING)
    }

    @Test
    fun installingAVersionThatIsAlreadyDownloadedInstallsIt() {
        val saved = download(status = DownloadStatus.COMPLETED, saveOnly = true)

        val action = enqueueActionFor(saved, download(), canInstallExisting = true)

        assertThat(action).isEqualTo(EnqueueAction.INSTALL_EXISTING)
    }

    @Test
    fun aRunningDownloadOfTheVersionIsLeftAlone() {
        val running = download(status = DownloadStatus.DOWNLOADING)

        assertThat(enqueueActionFor(running, download(saveOnly = true), false))
            .isEqualTo(EnqueueAction.SKIP)
    }

    @Test
    fun anotherVersionIsDownloaded() {
        val existing = download(versionCode = 5014, status = DownloadStatus.COMPLETED)

        assertThat(enqueueActionFor(existing, download(saveOnly = true), true))
            .isEqualTo(EnqueueAction.INSERT)
        assertThat(enqueueActionFor(null, download(saveOnly = true), false))
            .isEqualTo(EnqueueAction.INSERT)
    }

    @Test
    fun aSavedDownloadIsNoStalledInstall() {
        // On the next start, a stalled install would wait for the user's confirmation
        val saved = download(status = DownloadStatus.COMPLETED, saveOnly = true)

        assertThat(saved.isStalledInstall(hasFiles = true, isInstalledAtVersion = false)).isFalse()
    }

    @Test
    fun aDownloadThatWasToBeInstalledIsAStalledInstall() {
        val completed = download(status = DownloadStatus.COMPLETED)

        assertThat(completed.isStalledInstall(hasFiles = true, isInstalledAtVersion = false))
            .isTrue()
    }
}
