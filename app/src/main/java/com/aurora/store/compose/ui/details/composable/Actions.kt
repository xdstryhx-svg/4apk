/*
 * SPDX-FileCopyrightText: 2026 Aurora OSS
 * SPDX-FileCopyrightText: 2025 The Calyx Institute
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.compose.ui.details.composable

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.adaptive.WindowAdaptiveInfo
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewWrapper
import com.aurora.extensions.disabledLook
import com.aurora.extensions.isWindowCompact
import com.aurora.extensions.lookingDisabled
import com.aurora.store.R
import com.aurora.store.compose.composable.ActionLabel
import com.aurora.store.compose.navigation.focusReturnTarget
import com.aurora.store.compose.preview.ThemePreviewProvider

/**
 * Composable to display primary and secondary actions available for the app, supposed to be used
 * as a part of the Column with proper vertical arrangement spacing in the AppDetailsScreen.
 * Keep calling it in one place while the state of the app changes and pass new labels: the
 * buttons then stay where they are, and with them D-pad focus.
 * @param primaryActionDisplayName Name of the primary action
 * @param secondaryActionDisplayName Name of the secondary action
 * @param isPrimaryActionEnabled Whether the primary action is enabled
 * @param isSecondaryActionEnabled Whether the secondary action is enabled
 * @param onPrimaryAction Callback when the primary action is clicked
 * @param onSecondaryAction Callback when the secondary action is clicked
 * @param primaryActionModifier Modifier for the primary action's button
 * @param windowAdaptiveInfo Adaptive window information
 */
@Composable
fun Actions(
    primaryActionDisplayName: String,
    secondaryActionDisplayName: String,
    isPrimaryActionEnabled: Boolean = true,
    isSecondaryActionEnabled: Boolean = true,
    onPrimaryAction: () -> Unit = {},
    onSecondaryAction: () -> Unit = {},
    primaryActionModifier: Modifier = Modifier,
    windowAdaptiveInfo: WindowAdaptiveInfo = currentWindowAdaptiveInfoV2()
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(PaddingValues(horizontal = dimensionResource(R.dimen.spacing_medium))),
        horizontalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.spacing_medium))
    ) {
        val buttonWidthModifier = when {
            windowAdaptiveInfo.isWindowCompact -> Modifier.weight(1F)
            else -> Modifier.widthIn(min = dimensionResource(R.dimen.width_button))
        }

        // Disabled actions stay D-pad targets, see disabledLook
        val secondaryColors = ButtonDefaults.filledTonalButtonColors()
        FilledTonalButton(
            modifier = buttonWidthModifier
                .focusReturnTarget(SECONDARY)
                .disabledLook(isSecondaryActionEnabled),
            onClick = { if (isSecondaryActionEnabled) onSecondaryAction() },
            colors = secondaryColors.lookingDisabled(!isSecondaryActionEnabled)
        ) {
            ActionLabel(secondaryActionDisplayName)
        }

        val primaryColors = ButtonDefaults.buttonColors()
        Button(
            modifier = buttonWidthModifier
                .then(primaryActionModifier)
                .focusReturnTarget(PRIMARY)
                .disabledLook(isPrimaryActionEnabled),
            onClick = { if (isPrimaryActionEnabled) onPrimaryAction() },
            colors = primaryColors.lookingDisabled(!isPrimaryActionEnabled)
        ) {
            ActionLabel(primaryActionDisplayName)
        }
    }
}

private const val PRIMARY = "primary"
private const val SECONDARY = "secondary"

@PreviewWrapper(ThemePreviewProvider::class)
@Preview(showBackground = true)
@Composable
private fun ActionsPreview() {
    Column(
        verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.spacing_medium))
    ) {
        Actions(
            primaryActionDisplayName = stringResource(R.string.action_install),
            secondaryActionDisplayName = stringResource(R.string.title_manual_download)
        )
    }
}
