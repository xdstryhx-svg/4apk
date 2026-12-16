/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.compose.composable

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SearchBarState
import androidx.compose.material3.SearchBarValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.launch

/**
 * Focus for the input field of a search bar that collapses onto a list, for touch as well as for
 * a D-pad or keyboard.
 *
 * With touch, the collapsed field can't take focus. Otherwise it grabs focus whenever focus is
 * restored (returning from details, dismissing the popup on Android 8, ...) and, since focus
 * expands it with touch, the search bar reopens on its own. Tapping still expands it.
 *
 * With a D-pad or keyboard, focus doesn't expand the field, so it stays focusable, and OK on it
 * expands it. Down moves on to the list below, or to [downTarget]. Material expands a collapsed
 * search bar on down instead, also from its icons, which left the list unreachable with a D-pad.
 * Below a centred field, plain focus search picked whatever lay below its middle.
 *
 * The icons inside the field lie within its bounds, where focus search never looks. With [icons],
 * left and right go from the field to the leading and trailing icon and back. Beyond them, left
 * and right move on to what is beside the field. The collapsed field isn't being edited, so its
 * text doesn't take them to move its cursor, which kept focus in the field.
 *
 * The expanded field is being edited: left and right move its cursor, and only at the start or
 * end of the [text] on to the icon there, e.g. to clear the text. Before, the icons could only
 * be reached once the field had collapsed. With [onLeaveDownward], down from the expanded field
 * goes there, e.g. to what lies below once it has collapsed; otherwise the field keeps it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Modifier.searchFieldFocus(
    searchBarState: SearchBarState,
    icons: SearchFieldIcons? = null,
    text: TextFieldState? = null,
    downTarget: FocusRequester? = null,
    onLeaveDownward: (() -> Unit)? = null
): Modifier {
    val isInTouchMode = LocalInputModeManager.current.inputMode == InputMode.Touch
    val focusManager = LocalFocusManager.current
    val coroutineScope = rememberCoroutineScope()
    // The field itself, not one of its icons, which get their key events through it as well
    var isFieldFocused by remember { mutableStateOf(false) }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    return this
        .then(if (icons != null) Modifier.focusRequester(icons.field) else Modifier)
        .focusProperties {
            canFocus = !isInTouchMode || searchBarState.targetValue == SearchBarValue.Expanded
        }
        .onFocusChanged { isFieldFocused = it.isFocused }
        .onPreviewKeyEvent { event ->
            val collapsed = searchBarState.targetValue == SearchBarValue.Collapsed
            if (isInTouchMode) return@onPreviewKeyEvent false
            val isDown = event.key == Key.DirectionDown || event.key == Key.NumPadDirectionDown
            if (!collapsed && isDown && isFieldFocused && onLeaveDownward != null) {
                if (event.type == KeyEventType.KeyDown) onLeaveDownward()
                return@onPreviewKeyEvent true
            }
            if (!collapsed) {
                return@onPreviewKeyEvent icons != null &&
                    moveOutOfText(event, icons, text, isFieldFocused, isRtl)
            }
            when (event.key) {
                Key.DirectionDown, Key.NumPadDirectionDown -> {
                    if (event.type == KeyEventType.KeyDown &&
                        downTarget?.requestFocus(FocusDirection.Enter) != true
                    ) {
                        focusManager.moveFocus(FocusDirection.Down)
                    }
                    true
                }

                Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                    if (!isFieldFocused) return@onPreviewKeyEvent false
                    if (event.type == KeyEventType.KeyUp) {
                        coroutineScope.launch { searchBarState.animateToExpanded() }
                    }
                    true
                }

                // Where no icon takes it, e.g. without text to clear, on to what is beside the field
                Key.DirectionLeft, Key.DirectionRight -> {
                    if (event.type == KeyEventType.KeyDown) {
                        val isRight = event.key == Key.DirectionRight
                        val towardsEnd = isRight != isRtl
                        val movedToIcon = icons?.move(towardsEnd, isFieldFocused) == true
                        if (!movedToIcon) {
                            focusManager.moveFocus(
                                if (isRight) FocusDirection.Right else FocusDirection.Left
                            )
                        }
                    }
                    true
                }

                else -> false
            }
        }
}

/**
 * Moves focus from the expanded field to its icon at the start or end of its text, and from an
 * icon back to the field; returns whether it took the key.
 */
private fun moveOutOfText(
    event: KeyEvent,
    icons: SearchFieldIcons,
    text: TextFieldState?,
    isFieldFocused: Boolean,
    isRtl: Boolean
): Boolean {
    val isRight = when (event.key) {
        Key.DirectionRight -> true
        Key.DirectionLeft -> false
        else -> return false
    }
    val towardsEnd = isRight != isRtl
    if (isFieldFocused) {
        val selection = text?.selection ?: return false
        val atEdge = selection.collapsed &&
            if (towardsEnd) selection.end == text.text.length else selection.start == 0
        if (!atEdge) return false
    }
    // Decide on the key down, and take its key up as well, so the cursor doesn't move on it
    if (event.type != KeyEventType.KeyDown) return icons.hasMoved.also { icons.hasMoved = false }
    icons.hasMoved = icons.move(towardsEnd, isFieldFocused)
    return icons.hasMoved
}

/**
 * The icons of a search field for [searchFieldFocus]: mark its icon buttons with
 * [leadingSearchIcon] and [trailingSearchIcon].
 */
@Stable
class SearchFieldIcons {
    internal val field = FocusRequester()
    private val leading = FocusRequester()
    private val trailing = FocusRequester()
    private var leadingFocused = false
    private var trailingFocused = false

    /** Whether the last key down moved focus out of the text, see [moveOutOfText] */
    internal var hasMoved = false

    /** Moves focus between the field and its icons, returns whether it moved. */
    internal fun move(towardsEnd: Boolean, fieldFocused: Boolean): Boolean = when {
        fieldFocused -> {
            val icon = if (towardsEnd) trailing else leading
            icon.requestFocus(FocusDirection.Enter)
        }
        leadingFocused && towardsEnd -> field.requestFocus(FocusDirection.Enter)
        trailingFocused && !towardsEnd -> field.requestFocus(FocusDirection.Enter)
        else -> false
    }

    /** Moves focus back to the field, e.g. after the trailing icon cleared it and disappears. */
    fun focusField() = field.requestFocus(FocusDirection.Enter)

    internal fun leading(modifier: Modifier) = modifier
        .focusRequester(leading)
        .onFocusChanged { leadingFocused = it.isFocused }

    internal fun trailing(modifier: Modifier) = modifier
        .focusRequester(trailing)
        .onFocusChanged { trailingFocused = it.isFocused }
}

@Composable
fun rememberSearchFieldIcons(): SearchFieldIcons = remember { SearchFieldIcons() }

/** Marks the leading icon button of a search field, see [SearchFieldIcons]. */
fun Modifier.leadingSearchIcon(icons: SearchFieldIcons): Modifier = icons.leading(this)

/** Marks the trailing icon button of a search field, see [SearchFieldIcons]. */
fun Modifier.trailingSearchIcon(icons: SearchFieldIcons): Modifier = icons.trailing(this)
