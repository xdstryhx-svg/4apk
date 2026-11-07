/*
 * SPDX-FileCopyrightText: 2026 Aurora OSS
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.compose.composable

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewWrapper
import androidx.compose.ui.unit.Dp
import com.aurora.extensions.endOfRow
import com.aurora.extensions.scrollsAsOneRow
import com.aurora.store.R
import com.aurora.store.compose.navigation.focusReturnTarget
import com.aurora.store.compose.preview.ThemePreviewProvider

/**
 * Single shared layout for every list-row in the app. A leading slot (icon, image…), a
 * stacked headline + supporting + tertiary text column, and a trailing slot (checkbox,
 * button, chip…). [headlineStyle] toggles between data-row (bodyMedium) and settings-row
 * (bodyLarge) typography while keeping every other dimension consistent.
 *
 * Every text slot wraps rather than truncating; nothing here is worth hiding.
 *
 * @param trailingIsAction whether [trailing] holds an action of its own (a button) rather than
 * a status or a control for [onClick]. It then sits next to the clickable area instead of inside
 * it: a D-pad focus search only looks for targets beyond the focused bounds, so it never reaches
 * a button inside the focused row. The row looks and responds to touch the same either way.
 */
@Composable
fun AuroraListItem(
    modifier: Modifier = Modifier,
    headline: String,
    supporting: String? = null,
    tertiary: String? = null,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    selected: Boolean = false,
    verticalPadding: Dp = dimensionResource(R.dimen.spacing_xsmall),
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    trailingIsAction: Boolean = false,
    headlineStyle: TextStyle = MaterialTheme.typography.bodyLarge
) {
    val clickable = when {
        onLongClick != null -> Modifier.focusReturnTarget().combinedClickable(
            enabled = enabled,
            onClick = { onClick?.invoke() },
            onLongClick = onLongClick
        )

        onClick != null -> Modifier.focusReturnTarget()
            .clickable(enabled = enabled, onClick = onClick)
        else -> Modifier
    }
    val background = if (selected) {
        Modifier.background(MaterialTheme.colorScheme.secondaryContainer)
    } else {
        Modifier
    }
    val spacingSmall = dimensionResource(R.dimen.spacing_small)
    val spacingMedium = dimensionResource(R.dimen.spacing_medium)

    @Composable
    fun RowScope.Content(trailing: (@Composable () -> Unit)?) {
        if (leading != null) leading()
        Column(modifier = Modifier.weight(1f)) {
            Text(text = headline, style = headlineStyle)
            if (!supporting.isNullOrBlank()) {
                Text(
                    text = supporting,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (!tertiary.isNullOrBlank()) {
                Text(
                    text = tertiary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (trailing != null) trailing()
    }

    if (trailing != null && trailingIsAction && (onClick != null || onLongClick != null)) {
        Row(
            modifier = modifier
                .scrollsAsOneRow()
                .fillMaxWidth()
                .then(background)
                .height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .then(clickable)
                    .padding(
                        start = spacingMedium,
                        end = spacingSmall,
                        top = verticalPadding,
                        bottom = verticalPadding
                    ),
                horizontalArrangement = Arrangement.spacedBy(spacingSmall),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Content(trailing = null)
            }
            Box(
                modifier = Modifier
                    .endOfRow()
                    .padding(end = spacingMedium, top = verticalPadding, bottom = verticalPadding)
            ) {
                trailing()
            }
        }
    } else {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .then(clickable)
                .then(background)
                .padding(horizontal = spacingMedium, vertical = verticalPadding),
            horizontalArrangement = Arrangement.spacedBy(spacingSmall),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Content(trailing = trailing)
        }
    }
}

@PreviewWrapper(ThemePreviewProvider::class)
@Preview(showBackground = true)
@Composable
private fun AuroraListItemPreview() {
    AuroraListItem(
        headline = "Example app",
        supporting = "com.example.app",
        tertiary = "v1.0.0 (100)"
    )
}
