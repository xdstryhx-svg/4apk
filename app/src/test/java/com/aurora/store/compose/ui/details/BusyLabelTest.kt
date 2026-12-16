/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.compose.ui.details

import com.aurora.store.R
import com.aurora.store.data.model.AppState
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * While an update is on its way, the primary button of the app details names the step, like
 * the button in the update list, instead of a greyed-out "Open".
 */
class BusyLabelTest {

    @Test
    fun eachStepOfAnUpdateNamesItself() {
        assertThat(busyLabel(AppState.Updatable, isChecking = true))
            .isEqualTo(R.string.action_preparing)
        assertThat(busyLabel(AppState.Queued, isChecking = false))
            .isEqualTo(R.string.status_queued)
        assertThat(busyLabel(AppState.Purchasing, isChecking = false))
            .isEqualTo(R.string.action_preparing)
        assertThat(busyLabel(AppState.Downloading(0.4f, 0L, 0L), isChecking = false))
            .isEqualTo(R.string.status_downloading)
        assertThat(busyLabel(AppState.Verifying, isChecking = false))
            .isEqualTo(R.string.status_verifying)
        assertThat(busyLabel(AppState.Installing(0f), isChecking = false))
            .isEqualTo(R.string.action_installing)
    }

    @Test
    fun aStepAlreadyUnderWayWinsOverTheChecksThatStartedIt() {
        // The checks end once the download took over the state, one frame later
        assertThat(busyLabel(AppState.Downloading(0.1f, 0L, 0L), isChecking = true))
            .isEqualTo(R.string.status_downloading)
    }

    @Test
    fun nothingUnderWayLeavesTheButtonToItsState() {
        assertThat(busyLabel(AppState.Updatable, isChecking = false)).isNull()
        assertThat(busyLabel(AppState.Installed("1.0", 1L), isChecking = false)).isNull()
        assertThat(busyLabel(AppState.Unavailable, isChecking = false)).isNull()
    }
}
