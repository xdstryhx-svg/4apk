/*
 * SPDX-FileCopyrightText: 2026 Aurora OSS
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.compose.composable.app

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewWrapper
import com.aurora.extensions.disabledLook
import com.aurora.extensions.endOfRow
import com.aurora.extensions.lookingDisabled
import com.aurora.extensions.scrollsAsOneRow
import com.aurora.store.R
import com.aurora.store.compose.composable.ActionLabel
import com.aurora.store.compose.navigation.FocusRole
import com.aurora.store.compose.navigation.focusReturnTarget
import com.aurora.store.compose.preview.ThemePreviewProvider
import com.aurora.store.data.model.DownloadStatus
import com.aurora.store.data.room.download.Download
import com.aurora.store.data.room.update.Update
import com.aurora.store.util.CommonUtil

@Composable
fun AppUpdateItem(
    modifier: Modifier = Modifier,
    update: Update,
    download: Download? = null,
    isChecking: Boolean = false,
    errorMessage: String? = null,
    unavailableReason: String? = null,
    onClick: () -> Unit = {},
    onUpdate: () -> Unit = {},
    onCancel: () -> Unit = {},
    onInstall: () -> Unit = {},
    onUnignore: (() -> Unit)? = null,
    isFirstRow: Boolean = false
) {
    val hasAction = unavailableReason == null || onUnignore != null
    // Only the INSTALLING status shows as "Installing"; a downloaded-but-not-installed
    // (COMPLETED) app falls back to the "Update" action. isChecking is the pre-download
    // tracker check, shown with the same indeterminate progress + Cancel as an active download.
    val inProgress = isChecking ||
        (download != null && !download.isFinished && !download.isAwaitingInstall)
    val installing = download?.status == DownloadStatus.INSTALLING
    // Downloaded, but the system still needs the user to confirm the install (or it was never
    // shown, e.g. while Aurora was in the background): say so and offer to install it now.
    val awaitingInstall = download?.isAwaitingInstall == true
    val failed = download?.status == DownloadStatus.FAILED
    val version = rowVersion(update, download)
    val progress = if (download?.status == DownloadStatus.DOWNLOADING) {
        download.progress.toFloat()
    } else {
        0f
    }

    // The clickable area and the trailing action are siblings rather than parent and child: a
    // D-pad focus search only looks for targets beyond the focused bounds, so a button nested
    // inside a clickable row can never be reached with "right" on TVs or keyboards.
    Row(
        modifier = modifier
            .scrollsAsOneRow()
            .fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .focusReturnTarget(
                    group = ROW,
                    // A row without an action, see below, is where its list starts
                    role = if (isFirstRow && !hasAction) FocusRole.Primary else FocusRole.Normal
                )
                .clickable(onClick = onClick)
                .padding(
                    start = dimensionResource(R.dimen.spacing_medium),
                    top = dimensionResource(R.dimen.spacing_small),
                    end = dimensionResource(R.dimen.spacing_small),
                    bottom = dimensionResource(R.dimen.spacing_small)
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.requiredSize(dimensionResource(R.dimen.icon_size_medium))) {
                AnimatedAppIcon(
                    modifier = Modifier.requiredSize(dimensionResource(R.dimen.icon_size_medium)),
                    iconUrl = update.iconURL,
                    inProgress = inProgress,
                    progress = progress
                )
            }
            Spacer(Modifier.width(dimensionResource(R.dimen.spacing_medium)))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = update.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = listOf(update.developerName, update.updatedOn)
                        .filter { it.isNotBlank() }
                        .joinToString("  •  "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = listOfNotNull(version.name, version.size?.let(CommonUtil::addSiPrefix))
                        .joinToString("  •  "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                when {
                    // Play does not deliver it to this device: say why, there is nothing to do
                    unavailableReason != null -> Text(
                        text = unavailableReason,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    // A failed install keeps its files and waits again; still say why it failed
                    failed || (awaitingInstall && errorMessage != null) -> Text(
                        text = errorMessage ?: stringResource(R.string.download_failed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    awaitingInstall -> Text(
                        text = stringResource(R.string.status_awaiting_install),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        // An update Play does not deliver to this device has no action
        if (!hasAction) {
            Spacer(Modifier.width(dimensionResource(R.dimen.spacing_medium)))
            return@Row
        }
        // One button for every state, with the label of the current one: a focused button
        // swapped for another, e.g. "Update" for "Cancel" once pressed, lost D-pad focus to the
        // first element on screen, the search of the navigation rail
        val action = when {
            onUnignore != null -> RowAction(R.string.action_unignore, onUnignore, isOutlined = true)
            installing -> RowAction(R.string.action_installing, null, isOutlined = true)
            inProgress -> RowAction(R.string.action_cancel, onCancel, isOutlined = true)
            awaitingInstall -> RowAction(R.string.action_install, onInstall)
            failed -> RowAction(R.string.action_retry, onUpdate)
            else -> RowAction(R.string.action_update, onUpdate)
        }
        val isEnabled = action.onClick != null
        val colors = if (action.isOutlined) {
            ButtonDefaults.outlinedButtonColors()
        } else {
            ButtonDefaults.buttonColors()
        }
        Box(modifier = Modifier.endOfRow()) {
            Button(
                // The update list starts on the button of its first row. Once a row is gone, e.g.
                // after its update, focus moves on to the button of the row that takes its place.
                modifier = Modifier
                    .focusReturnTarget(
                        key = ACTION,
                        role = if (isFirstRow) FocusRole.Primary else FocusRole.Normal,
                        group = ACTION
                    )
                    .disabledLook(isEnabled),
                onClick = { action.onClick?.invoke() },
                colors = colors.lookingDisabled(!isEnabled),
                border = if (action.isOutlined) {
                    ButtonDefaults.outlinedButtonBorder(isEnabled)
                } else {
                    null
                }
            ) {
                ActionLabel(stringResource(action.label))
            }
        }
        Spacer(Modifier.width(dimensionResource(R.dimen.spacing_medium)))
    }
}

private class RowAction(
    @StringRes val label: Int,
    val onClick: (() -> Unit)?,
    val isOutlined: Boolean = false
)

/** What the row of an update names of the version it offers or downloads, see [rowVersion] */
internal data class RowVersion(val name: String, val size: Long?)

/**
 * The version the row of [update] names, with its size. While the row's [download] is one of
 * another version, see rowDownload, the row's progress and Cancel are that download's, so the row
 * names that version. A download keeps no version name: it is named by its version code, as the
 * version picker names a version without one. Its size is that of the files Play sent for it,
 * unknown before: the size it was enqueued with is that of the version on the app's details, also
 * when manual download picked another one.
 */
internal fun rowVersion(update: Update, download: Download?): RowVersion {
    if (download == null || download.versionCode == update.versionCode) {
        return RowVersion(
            update.versionName,
            if (update.downloadSize > 0) update.downloadSize else update.size
        )
    }
    val size = download.fileList.sumOf { it.size } +
        download.sharedLibs.sumOf { lib -> lib.fileList.sumOf { it.size } }
    return RowVersion(download.versionCode.toString(), size.takeIf { it > 0 })
}

private const val ACTION = "action"
private const val ROW = "row"

@PreviewWrapper(ThemePreviewProvider::class)
@Preview(showBackground = true)
@Composable
private fun AppUpdateItemPreview() {
    val update = Update(
        packageName = "com.example.app",
        versionCode = 100,
        versionName = "1.0.0",
        displayName = "Example App",
        iconURL = "",
        changelog = "• Bug fixes<br>• Performance improvements",
        id = 1,
        developerName = "Developer",
        size = 5_000_000,
        updatedOn = "May 2025",
        hasValidCert = true,
        offerType = 1,
        fileList = emptyList(),
        sharedLibs = emptyList()
    )
    AppUpdateItem(update = update)
}

@PreviewWrapper(ThemePreviewProvider::class)
@Preview(showBackground = true)
@Composable
private fun AppUpdateItemDownloadingPreview() {
    val update = Update(
        packageName = "com.example.app",
        versionCode = 100,
        versionName = "1.0.0",
        displayName = "Example App",
        iconURL = "",
        changelog = "",
        id = 1,
        developerName = "Developer",
        size = 5_000_000,
        updatedOn = "May 2025",
        hasValidCert = true,
        offerType = 1,
        fileList = emptyList(),
        sharedLibs = emptyList()
    )
    val download = Download.fromUpdate(update).copy(
        status = DownloadStatus.DOWNLOADING,
        progress = 45
    )
    AppUpdateItem(update = update, download = download)
}

@PreviewWrapper(ThemePreviewProvider::class)
@Preview(showBackground = true)
@Composable
private fun AppUpdateItemAwaitingInstallPreview() {
    val update = Update(
        packageName = "com.example.app",
        versionCode = 100,
        versionName = "1.0.0",
        displayName = "Example App",
        iconURL = "",
        changelog = "",
        id = 1,
        developerName = "Developer",
        size = 5_000_000,
        updatedOn = "May 2025",
        hasValidCert = true,
        offerType = 1,
        fileList = emptyList(),
        sharedLibs = emptyList()
    )
    val download = Download.fromUpdate(update).copy(status = DownloadStatus.AWAITING_INSTALL)
    AppUpdateItem(update = update, download = download)
}

@PreviewWrapper(ThemePreviewProvider::class)
@Preview(showBackground = true)
@Composable
private fun AppUpdateItemFailedPreview() {
    val update = Update(
        packageName = "com.example.app",
        versionCode = 100,
        versionName = "1.0.0",
        displayName = "Example App",
        iconURL = "",
        changelog = "",
        id = 1,
        developerName = "Developer",
        size = 5_000_000,
        updatedOn = "May 2025",
        hasValidCert = true,
        offerType = 1,
        fileList = emptyList(),
        sharedLibs = emptyList()
    )
    val download = Download.fromUpdate(update).copy(status = DownloadStatus.FAILED)
    AppUpdateItem(update = update, download = download, errorMessage = "Server busy")
}
