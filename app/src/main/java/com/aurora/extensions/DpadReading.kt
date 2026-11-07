/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.extensions

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.focusable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalInputModeManager
import kotlinx.coroutines.launch

/**
 * Lets a D-pad or the arrow keys read content that has no action of its own, such as a
 * description, a review or a list of permissions.
 *
 * Compose lists scroll by moving focus. Without a focus target, such content is skipped or can't
 * be scrolled into view at all, which on Android TV leaves it unreadable. With this modifier it
 * takes focus and shows the focus indication. While it is taller than the part of it that is
 * visible, up and down first scroll through it, a little less than the visible height per press,
 * and only then move focus on.
 */
@Composable
fun Modifier.readableWithDpad(): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val coroutineScope = rememberCoroutineScope()
    val layout = remember { ReadingLayout() }
    val inputModeManager = LocalInputModeManager.current
    return this
        .onGloballyPositioned { layout.coordinates = it }
        .bringIntoViewRequester(bringIntoViewRequester)
        .onKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
            val down = when (event.key) {
                Key.DirectionDown -> true
                Key.DirectionUp -> false
                else -> return@onKeyEvent false
            }
            val next = layout.nextPart(down) ?: return@onKeyEvent false
            coroutineScope.launch { bringIntoViewRequester.bringIntoView(next) }
            true
        }
        // Like clickable elements, only outside of touch mode. On a touch screen the content
        // would otherwise take focus too, and a screen that opens would scroll to it.
        .focusProperties { canFocus = inputModeManager.inputMode == InputMode.Keyboard }
        .focusable(interactionSource = interactionSource)
        .indication(interactionSource, LocalIndication.current)
}

private class ReadingLayout {
    var coordinates: LayoutCoordinates? = null

    /**
     * The part to show after the visible one, in local coordinates, or null when the content is
     * visible up to its end in that direction. The parts overlap by a tenth, so no line is lost.
     */
    fun nextPart(down: Boolean): Rect? {
        val layout = coordinates?.takeIf { it.isAttached } ?: return null
        val visible = layout.boundsInWindow()
        if (visible.height <= 0f) return null
        val top = layout.windowToLocal(Offset(visible.left, visible.top)).y
        val bottom = layout.windowToLocal(Offset(visible.left, visible.bottom)).y
        val height = layout.size.height.toFloat()
        val width = layout.size.width.toFloat()
        val part = bottom - top
        val overlap = part * OVERLAP
        return if (down) {
            if (bottom >= height - EDGE_PX) return null
            val start = bottom - overlap
            Rect(0f, start, width, minOf(height, start + part))
        } else {
            if (top <= EDGE_PX) return null
            val end = top + overlap
            Rect(0f, maxOf(0f, end - part), width, end)
        }
    }

    private companion object {
        const val OVERLAP = 0.1f
        const val EDGE_PX = 1f
    }
}
