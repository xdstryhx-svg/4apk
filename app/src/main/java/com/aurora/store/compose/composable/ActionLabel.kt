/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.compose.composable

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp

/**
 * The label of a button whose action changes with the state of an app, e.g. "Update", then
 * "Downloading", then "Installing". The new label fades in over the old one, both centred: a
 * Crossfade keeps both at the start of a box as wide as the wider one, so a shorter new label
 * showed left of centre and jumped right once the old one was gone.
 *
 * A label too long for its button shrinks a little before it is cut: half-width buttons on a
 * phone fit "Update" at full size and a label of about 20 letters, e.g. "Install microG Bundle",
 * once it shrinks.
 */
@Composable
fun ActionLabel(label: String) {
    val fontSize = LocalTextStyle.current.fontSize
    AnimatedContent(
        targetState = label,
        contentAlignment = Alignment.Center,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "ActionLabel"
    ) { text ->
        Text(
            text = text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(
                minFontSize = MIN_FONT_SIZE,
                maxFontSize = fontSize,
                stepSize = STEP
            )
        )
    }
}

private val MIN_FONT_SIZE = 11.sp
private val STEP = 0.5.sp
