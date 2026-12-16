/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.helper

import com.aurora.store.data.model.DownloadStatus
import com.aurora.store.data.room.download.Download
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DownloadQueueTest {

    private val queue = DownloadQueue()

    private fun download(
        packageName: String,
        queuePosition: Long,
        status: DownloadStatus = DownloadStatus.QUEUED
    ) = Download(
        packageName = packageName,
        versionCode = 1,
        offerType = 1,
        isInstalled = true,
        displayName = packageName,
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
        queuePosition = queuePosition
    )

    @Test
    fun theDownloadEnqueuedFirstStartsFirstWhateverOrderTheDatabaseListsThemIn() {
        // "Update all" of NordVPN, CBS, Proton: the database lists them in another order
        val list = listOf(
            download("proton", 3),
            download("nordvpn", 1),
            download("cbs", 2)
        )

        assertThat(queue.next(list)?.packageName).isEqualTo("nordvpn")
    }

    @Test
    fun eachQueuedDownloadStartsItsWorkerOnce() {
        val list = listOf(download("nordvpn", 1), download("cbs", 2))
        assertThat(queue.next(list)?.packageName).isEqualTo("nordvpn")

        // Another change of the table before the worker marks NordVPN as purchasing
        assertThat(queue.next(list)).isNull()
    }

    @Test
    fun noOtherDownloadStartsWhileAStartedOneWaitsForItsWorker() {
        assertThat(queue.next(listOf(download("cbs", 2)))?.packageName).isEqualTo("cbs")

        // NordVPN comes first in the list, but CBS's worker already got the queue
        val list = listOf(download("nordvpn", 1), download("cbs", 2))

        assertThat(queue.next(list)).isNull()
    }

    @Test
    fun theNextDownloadStartsOnceTheRunningOneIsDone() {
        queue.next(listOf(download("nordvpn", 1), download("cbs", 2)))
        assertThat(
            queue.next(
                listOf(
                    download("nordvpn", 1, DownloadStatus.DOWNLOADING),
                    download("cbs", 2)
                )
            )
        ).isNull()

        val list = listOf(
            download("nordvpn", 1, DownloadStatus.COMPLETED),
            download("cbs", 2)
        )

        assertThat(queue.next(list)?.packageName).isEqualTo("cbs")
    }

    @Test
    fun aRetriedDownloadStartsAgain() {
        queue.next(listOf(download("nordvpn", 1)))
        queue.next(listOf(download("nordvpn", 1, DownloadStatus.FAILED)))

        assertThat(queue.next(listOf(download("nordvpn", 4)))?.packageName).isEqualTo("nordvpn")
    }

    @Test
    fun reservedQueuePositionsStrictlyIncreaseWhileTheClockStandsStill() {
        val positions = QueuePositions(clock = { 1_000L })

        val updateAll = positions.reserve(3)
        val single = positions.reserve(1)

        assertThat(updateAll).isEqualTo(1_000L)
        // The three of "Update all" take 1000, 1001 and 1002
        assertThat(single).isEqualTo(1_003L)
    }
}
