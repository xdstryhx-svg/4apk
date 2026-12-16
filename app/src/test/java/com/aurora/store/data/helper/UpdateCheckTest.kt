/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.helper

import androidx.work.WorkInfo
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class UpdateCheckTest {

    @Test
    fun aRunningCheckKeepsRunningWhenUpdatesIsOpenedAgain() {
        assertThat(shouldStartUpdateCheck(listOf(WorkInfo.State.RUNNING))).isFalse()
        // The periodic check counts too: never two checks at once
        assertThat(
            shouldStartUpdateCheck(listOf(WorkInfo.State.SUCCEEDED, WorkInfo.State.RUNNING))
        ).isFalse()
    }

    @Test
    fun openingUpdatesStartsACheckWhenNoneIsRunning() {
        assertThat(shouldStartUpdateCheck(emptyList())).isTrue()
        assertThat(
            shouldStartUpdateCheck(listOf(WorkInfo.State.SUCCEEDED, WorkInfo.State.FAILED))
        ).isTrue()
    }

    @Test
    fun aCheckWaitingToRetryIsReplacedByANewOne() {
        // Parked in a retry backoff for hours otherwise
        assertThat(shouldStartUpdateCheck(listOf(WorkInfo.State.ENQUEUED))).isTrue()
    }
}
