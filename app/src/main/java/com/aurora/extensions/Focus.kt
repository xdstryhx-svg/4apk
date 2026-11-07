/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.extensions

import androidx.compose.material3.ButtonColors
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics

/**
 * A disabled action that only looks and acts disabled; for Compose it stays enabled.
 *
 * Compose takes a disabled clickable out of focus. A focused button that turns disabled, e.g.
 * "Install" turning into a greyed out "Open" once pressed, so lost D-pad focus to the first
 * element on screen. Keeping the clickable keeps the focus where it is, and on a TV "right" still
 * reaches a greyed out action instead of skipping it. Leave out the action in onClick while not
 * [enabled], and draw the button with [lookingDisabled].
 */
fun Modifier.disabledLook(enabled: Boolean): Modifier =
    if (enabled) this else semantics { disabled() }

/** The colours of a disabled button for one that is only [disabled] in its look, see [disabledLook] */
fun ButtonColors.lookingDisabled(disabled: Boolean): ButtonColors = if (disabled) {
    copy(containerColor = disabledContainerColor, contentColor = disabledContentColor)
} else {
    this
}
