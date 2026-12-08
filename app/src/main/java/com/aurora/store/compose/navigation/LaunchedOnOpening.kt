/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.compose.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

/**
 * Calls [onOpen] when [isOpen] turns true, and when it is true from the start. Coming back from a
 * screen opened on top is no opening: the NavDisplay drops the screens below the top one and
 * composes them anew on the way back, so an effect keyed on [isOpen] alone ran again. Whether it
 * was open is saved with the screen's state, which the NavDisplay's
 * `rememberSaveableStateHolderNavEntryDecorator` keeps until the screen leaves the back stack.
 */
@Composable
fun LaunchedOnOpening(isOpen: Boolean, onOpen: () -> Unit) {
    var wasOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(isOpen) {
        if (isOpen && !wasOpen) onOpen()
        wasOpen = isOpen
    }
}
