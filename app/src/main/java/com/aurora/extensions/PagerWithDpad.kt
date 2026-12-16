/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.extensions

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.focusable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.launch

/**
 * Lets a D-pad or the arrow keys turn the pages of a pager whose pages have nothing to focus,
 * such as screenshots or featured reviews. Otherwise only a swipe turns them.
 *
 * The pager takes focus and shows the focus indication. Left and right turn to the previous or
 * next page; at the first or last page they move focus on as usual.
 */
@Composable
fun Modifier.pagerWithDpad(pagerState: PagerState): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    val coroutineScope = rememberCoroutineScope()
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val inputModeManager = LocalInputModeManager.current
    return this
        .onKeyEvent { event ->
            val forward = when (event.key) {
                Key.DirectionRight -> !isRtl
                Key.DirectionLeft -> isRtl
                else -> return@onKeyEvent false
            }
            // targetPage rather than currentPage, so quick presses don't get lost mid-animation
            val target = pagerState.targetPage + if (forward) 1 else -1
            if (target !in 0 until pagerState.pageCount) return@onKeyEvent false
            if (event.type == KeyEventType.KeyDown) {
                coroutineScope.launch { pagerState.animateScrollToPage(target) }
            }
            true
        }
        // Like clickable elements, only outside of touch mode, where a swipe turns the pages
        .focusProperties { canFocus = inputModeManager.inputMode == InputMode.Keyboard }
        .focusable(interactionSource = interactionSource)
        .indication(interactionSource, LocalIndication.current)
}
