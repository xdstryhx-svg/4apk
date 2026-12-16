/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.compose.ui.updates

import com.aurora.store.data.model.DownloadStatus
import com.aurora.store.data.room.download.Download
import com.aurora.store.data.room.update.Update

/**
 * The download the row of [update] shows in the Updates list, from [downloads]: the one of the
 * listed version in any state, or one of another version that is still under way, from queued
 * to installing, including the wait for the user's confirmation. A package has one download at
 * a time, so such a download, e.g. of a version picked on the app's details, is the one the
 * row's Cancel and "Cancel all" act on, and starting the listed version would replace it. A
 * finished or failed download of another version is history and leaves the row as it is. A
 * confirmed install keeps its stored status [DownloadStatus.AWAITING_INSTALL] until it is done;
 * packages in [installing] show as installing meanwhile.
 */
internal fun rowDownload(
    update: Update,
    downloads: List<Download>,
    installing: Set<String>
): Download? = downloads.find {
    it.packageName == update.packageName &&
        (it.versionCode == update.versionCode || it.isUnderWay)
}?.let {
    if (it.isAwaitingInstall && it.packageName in installing) {
        it.copy(status = DownloadStatus.INSTALLING)
    } else {
        it
    }
}

private val Download.isUnderWay: Boolean
    get() = isActive || status == DownloadStatus.INSTALLING || isAwaitingInstall
