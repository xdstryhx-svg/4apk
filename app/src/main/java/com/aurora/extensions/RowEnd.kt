/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.extensions

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.relocation.BringIntoViewResponder
import androidx.compose.foundation.relocation.bringIntoViewResponder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.toSize

/**
 * For the actions at the end of a row that spans the screen, e.g. the button of a list item:
 * the D-pad doesn't leave them towards the end.
 *
 * Nothing lies beyond such a row. Focus search then takes any element above or below that ends a
 * little further out, mostly an action of the top bar, so "right" on the last button of a row
 * far down a list jumped up to the top of the screen. Moving between the actions and leaving
 * them towards the start still work.
 */
@Composable
fun Modifier.endOfRow(): Modifier {
    val towardsEnd = when (LocalLayoutDirection.current) {
        LayoutDirection.Ltr -> FocusDirection.Right
        LayoutDirection.Rtl -> FocusDirection.Left
    }
    return this
        .focusProperties {
            onExit = { if (requestedFocusDirection == towardsEnd) cancelFocusChange() }
        }
        .focusGroup()
}

/**
 * For a row of a list whose parts take focus one by one, e.g. a list item and its button: the list
 * scrolls the same for each of them, so it doesn't move up or down when focus moves along the row.
 *
 * On TVs, Compose scrolls a list so that the focused element starts at a fixed height, 30 % down
 * the screen. A button lower inside its row than the row itself then moved the whole list by the
 * difference. Here, bringing any part of the row into view brings the whole row.
 */
@Composable
fun Modifier.scrollsAsOneRow(): Modifier {
    val responder = remember { WholeRowResponder() }
    return this
        .onSizeChanged { responder.size = it }
        .bringIntoViewResponder(responder)
}

private class WholeRowResponder : BringIntoViewResponder {
    var size = IntSize.Zero

    override fun calculateRectForParent(localRect: Rect): Rect =
        if (size == IntSize.Zero) localRect else Rect(Offset.Zero, size.toSize())

    // Nothing inside the row scrolls on its own
    override suspend fun bringChildIntoView(localRect: () -> Rect?) = Unit
}
