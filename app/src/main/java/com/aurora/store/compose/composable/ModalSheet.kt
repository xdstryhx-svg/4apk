/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.compose.composable

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager

/**
 * A [ModalBottomSheet] that opens on its first entry with a D-pad or keyboard.
 *
 * The sheet's drag handle is clickable. With keys it is the first element to take focus when the
 * sheet opens, and OK on it, the obvious first press, closes the sheet again. With keys, the
 * handle is only drawn, so focus starts on the first entry. Touch keeps the handle as it is.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModalSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState(),
    properties: ModalBottomSheetProperties = ModalBottomSheetProperties(),
    content: @Composable ColumnScope.() -> Unit
) {
    val usesKeys = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        properties = properties,
        dragHandle = if (usesKeys) null else ({ BottomSheetDefaults.DragHandle() })
    ) {
        if (usesKeys) {
            BottomSheetDefaults.DragHandle(modifier = Modifier.align(Alignment.CenterHorizontally))
        }
        content()
    }
}
