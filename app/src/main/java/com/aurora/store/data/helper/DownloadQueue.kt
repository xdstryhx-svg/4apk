/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.helper

import com.aurora.store.data.model.DownloadStatus
import com.aurora.store.data.room.download.Download

/**
 * Picks the download whose worker starts next. Downloads run one at a time, in the order they
 * were enqueued ([Download.queuePosition]), whatever order the database lists them in. Each
 * queued download starts its worker once: the table changes many times before a started worker
 * marks its download as purchasing, and until then no other download starts either.
 */
internal class DownloadQueue {

    private data class Key(val packageName: String, val versionCode: Long, val queuePosition: Long)

    private val Download.key get() = Key(packageName, versionCode, queuePosition)

    private val started = mutableSetOf<Key>()

    /** The download to start the worker of, or null while one runs or waits for its worker */
    @Synchronized
    fun next(downloads: List<Download>): Download? {
        val queued = downloads.filter { it.status == DownloadStatus.QUEUED }
        // A download that left the queue may come back, e.g. retried, and then starts again
        started.retainAll(queued.map { it.key }.toSet())
        if (downloads.any { it.status in DownloadStatus.processing }) return null
        if (queued.any { it.key in started }) return null

        val next = queued.minByOrNull { it.queuePosition } ?: return null
        started += next.key
        return next
    }
}

/**
 * Hands out [Download.queuePosition]s: the time of enqueueing, but strictly increasing, so a
 * block reserved for a whole list keeps that list's order whenever each of its downloads is
 * enqueued, and every later download comes after it.
 */
internal class QueuePositions(private val clock: () -> Long = System::currentTimeMillis) {

    private var last = Long.MIN_VALUE

    /** Reserves [count] consecutive positions and returns the first */
    @Synchronized
    fun reserve(count: Int): Long {
        val first = maxOf(clock(), last + 1)
        last = first + count - 1
        return first
    }
}
