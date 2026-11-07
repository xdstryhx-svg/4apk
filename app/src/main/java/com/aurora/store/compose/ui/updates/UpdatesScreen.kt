/*
 * SPDX-FileCopyrightText: 2026 Aurora OSS
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.compose.ui.updates

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aurora.store.R
import com.aurora.store.compose.composable.Placeholder
import com.aurora.store.compose.composable.SectionHeader
import com.aurora.store.compose.composable.ShimmerUpdateItem
import com.aurora.store.compose.composable.app.AppUpdateItem
import com.aurora.store.compose.composition.LocalUI
import com.aurora.store.compose.composition.UI
import com.aurora.store.compose.navigation.Destination
import com.aurora.store.data.model.DownloadStatus
import com.aurora.store.data.room.download.Download
import com.aurora.store.data.room.update.Update
import com.aurora.store.viewmodel.all.UpdatesViewModel

@Composable
fun UpdatesScreen(
    viewModel: UpdatesViewModel = hiltViewModel(),
    onNavigateTo: (Destination) -> Unit = {},
    onRequestUpdate: (Update) -> Unit = {},
    onRequestUpdateAll: (List<Update>) -> Unit = {},
    onCancelUpdate: (String) -> Unit = {},
    onCancelAll: () -> Unit = {},
    checkingPackages: Set<String> = emptySet()
) {
    val context = LocalContext.current
    val updates by viewModel.updates.collectAsStateWithLifecycle()
    val ignoredUpdates by viewModel.ignoredUpdates.collectAsStateWithLifecycle()
    val downloads by viewModel.downloadsList.collectAsStateWithLifecycle()
    val failures by viewModel.failures.collectAsStateWithLifecycle()
    val fetchingUpdates by viewModel.fetchingUpdates.collectAsStateWithLifecycle()
    val installing by viewModel.installing.collectAsStateWithLifecycle()
    val alwaysPrompted by viewModel.alwaysPrompted.collectAsStateWithLifecycle()

    val updateMap = remember(updates, downloads, installing) {
        updates?.associateWith { update -> rowDownload(update, downloads, installing) }
    }

    val groupedUpdates = remember(updateMap, downloads, alwaysPrompted) {
        // A confirmed install keeps its stored AWAITING_INSTALL status while it runs and is only
        // shown as installing, so group by the stored status to keep its row in place.
        val awaitingDownloads = downloads.filter { it.isAwaitingInstall }
            .map { it.packageName to it.versionCode }
            .toSet()

        fun Download.isStoredAsAwaiting() = (packageName to versionCode) in awaitingDownloads

        val self = mutableListOf<Map.Entry<Update, Download?>>()
        val awaiting = mutableListOf<Map.Entry<Update, Download?>>()
        val main = mutableListOf<Map.Entry<Update, Download?>>()
        val approval = mutableListOf<Map.Entry<Update, Download?>>()
        val incompatible = mutableListOf<Map.Entry<Update, Download?>>()
        updateMap?.entries?.forEach { entry ->
            when {
                entry.key.isSelfUpdate(context) -> self += entry
                entry.value?.isStoredAsAwaiting() == true -> awaiting += entry
                // Also those Play does not deliver to this device, at the end, without an action
                entry.key.isIncompatible ||
                    entry.key.isUnavailableForDevice -> incompatible += entry
                // Android asks for these too: Aurora isn't their installer, or Android can't
                // read their target SDK
                entry.key.requiresApproval(context) ||
                    entry.key.packageName in alwaysPrompted -> approval += entry
                else -> main += entry
            }
        }
        listOf(
            self.toList(),
            awaiting.toList(),
            main.toList(),
            approval.toList(),
            incompatible.toList()
        )
    }
    val (selfEntries, awaitingEntries, mainEntries, approvalEntries, incompatibleEntries) =
        groupedUpdates

    val mainAnyActive = mainEntries.any { it.value.isActive() }
    // Focus starts on the first row of the list, whichever section it is in
    val firstRowKey = sequenceOf(
        selfEntries,
        awaitingEntries,
        mainEntries,
        approvalEntries,
        incompatibleEntries
    ).flatten().firstOrNull()?.let { updateKey(it.key) }

    // Rows added above the first visible one don't move a lazy list, so updates that just started
    // waiting for confirmation would stay hidden above a list that looks scrolled to the top.
    val listState = rememberLazyListState()
    LaunchedEffect(awaitingEntries.size) {
        val selfItems = if (selfEntries.isEmpty()) 0 else selfEntries.size + 1
        val mainHeaderIndex = selfItems + awaitingEntries.size + 1
        if (awaitingEntries.isNotEmpty() && listState.firstVisibleItemIndex <= mainHeaderIndex) {
            listState.animateScrollToItem(0)
        }
    }
    val approvalAnyActive = approvalEntries.any { it.value.isActive() }

    PullToRefreshBox(
        modifier = Modifier.fillMaxSize(),
        isRefreshing = fetchingUpdates,
        onRefresh = { viewModel.fetchUpdates() },
        // TV has no touch to pull with, but scrolling a focused item into view at the top of
        // the list reaches this box as user scrolling and would draw a half-pulled indicator
        enabled = LocalUI.current != UI.TV
    ) {
        when {
            updateMap == null -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(10) { ShimmerUpdateItem() }
                }
            }

            updateMap.isEmpty() && ignoredUpdates.isEmpty() -> {
                // PullToRefreshBox only sees a pull through a scrollable child
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    item {
                        Placeholder(
                            modifier = Modifier.fillParentMaxSize(),
                            painter = painterResource(R.drawable.ic_updates),
                            message = stringResource(R.string.details_no_updates),
                            actionLabel = stringResource(R.string.check_updates),
                            onAction = { viewModel.fetchUpdates() }
                        )
                    }
                }
            }

            else -> {
                LazyColumn(
                    // No focusRestorer: it sent focus coming down from the top bar back to the
                    // row it had left, past the "Update all" of the section in between. The way
                    // back from app details is FocusReturn's.
                    modifier = Modifier.fillMaxSize(),
                    state = listState
                ) {
                    if (selfEntries.isNotEmpty()) {
                        item(key = "header_self") {
                            SectionHeader(
                                title = stringResource(R.string.updates_self_header),
                                subtitle = stringResource(R.string.updates_self_desc)
                            )
                        }
                        items(
                            items = selfEntries,
                            key = { updateKey(it.key) }
                        ) { (update, download) ->
                            AppUpdateItem(
                                update = update,
                                download = download,
                                isChecking = update.packageName in checkingPackages,
                                errorMessage = failures[update.packageName],
                                // Served from the Aurora OSS feed, not Play — there is
                                // no app details page to open.
                                onClick = {},
                                onUpdate = { onRequestUpdate(update) },
                                onCancel = { onCancelUpdate(update.packageName) },
                                onInstall = { viewModel.installPending(update.packageName) },
                                isFirstRow = updateKey(update) == firstRowKey
                            )
                        }
                    }

                    // Downloads still waiting for the user's confirmation come first: the
                    // notification asking for it is easy to miss, especially on Android TV.
                    if (awaitingEntries.isNotEmpty()) {
                        item(key = "header_awaiting") {
                            SectionHeader(
                                // Each row already says "Waiting for confirmation"
                                title = stringResource(R.string.action_pending),
                                subtitle = stringResource(R.string.install_favourites_warning),
                                trailing = {
                                    // Leave out installs already confirmed and running
                                    val pending = awaitingEntries
                                        .filter { it.value?.isAwaitingInstall == true }
                                        .map { it.key.packageName }
                                    TextButton(
                                        enabled = pending.isNotEmpty(),
                                        onClick = { viewModel.installAllPending(pending) }
                                    ) { Text(stringResource(R.string.action_install_all)) }
                                }
                            )
                        }
                        updateItems(
                            entries = awaitingEntries,
                            failures = failures,
                            onNavigateTo = onNavigateTo,
                            onRequestUpdate = onRequestUpdate,
                            onCancelUpdate = onCancelUpdate,
                            onInstallPending = viewModel::installPending,
                            checkingPackages = checkingPackages,
                            firstRowKey = firstRowKey
                        )
                    }

                    if (mainEntries.isNotEmpty()) {
                        item(key = "header_main") {
                            val title = "${mainEntries.size} " + stringResource(
                                if (mainEntries.size == 1) {
                                    R.string.update_available
                                } else {
                                    R.string.updates_available
                                }
                            )
                            val actionLabel = stringResource(
                                if (mainAnyActive) {
                                    R.string.download_cancel_all
                                } else {
                                    R.string.action_update_all
                                }
                            )
                            SectionHeader(
                                title = title,
                                trailing = {
                                    TextButton(
                                        onClick = {
                                            if (mainAnyActive) {
                                                onCancelAll()
                                            } else {
                                                onRequestUpdateAll(mainEntries.map { it.key })
                                            }
                                        }
                                    ) { Text(actionLabel) }
                                }
                            )
                        }
                        updateItems(
                            entries = mainEntries,
                            failures = failures,
                            onNavigateTo = onNavigateTo,
                            onRequestUpdate = onRequestUpdate,
                            onCancelUpdate = onCancelUpdate,
                            onInstallPending = viewModel::installPending,
                            checkingPackages = checkingPackages,
                            firstRowKey = firstRowKey
                        )
                    }

                    if (approvalEntries.isNotEmpty()) {
                        item(key = "header_approval") {
                            val actionLabel = stringResource(
                                if (approvalAnyActive) {
                                    R.string.download_cancel_all
                                } else {
                                    R.string.action_update_all
                                }
                            )
                            SectionHeader(
                                title = stringResource(R.string.updates_approval_header),
                                subtitle = stringResource(R.string.updates_approval_desc),
                                trailing = {
                                    TextButton(
                                        onClick = {
                                            if (approvalAnyActive) {
                                                onCancelAll()
                                            } else {
                                                onRequestUpdateAll(
                                                    approvalEntries.map { it.key }
                                                )
                                            }
                                        }
                                    ) { Text(actionLabel) }
                                }
                            )
                        }
                        updateItems(
                            entries = approvalEntries,
                            failures = failures,
                            onNavigateTo = onNavigateTo,
                            onRequestUpdate = onRequestUpdate,
                            onCancelUpdate = onCancelUpdate,
                            onInstallPending = viewModel::installPending,
                            checkingPackages = checkingPackages,
                            firstRowKey = firstRowKey
                        )
                    }

                    if (incompatibleEntries.isNotEmpty()) {
                        item(key = "header_incompatible") {
                            val anyUnavailable = incompatibleEntries.any {
                                it.key.isUnavailableForDevice
                            }
                            SectionHeader(
                                title = stringResource(R.string.updates_incompatible_header),
                                subtitle = stringResource(
                                    if (anyUnavailable) {
                                        R.string.updates_unavailable_desc
                                    } else {
                                        R.string.updates_incompatible_desc
                                    }
                                )
                            )
                        }
                        updateItems(
                            entries = incompatibleEntries,
                            failures = failures,
                            onNavigateTo = onNavigateTo,
                            onRequestUpdate = onRequestUpdate,
                            onCancelUpdate = onCancelUpdate,
                            onInstallPending = viewModel::installPending,
                            checkingPackages = checkingPackages,
                            firstRowKey = firstRowKey
                        )
                    }

                    if (ignoredUpdates.isNotEmpty()) {
                        item(key = "header_ignored") {
                            SectionHeader(
                                title = stringResource(R.string.updates_ignored_header),
                                subtitle = stringResource(R.string.updates_ignored_desc)
                            )
                        }
                        items(
                            items = ignoredUpdates,
                            key = { "ignored-${it.packageName}" }
                        ) { update ->
                            AppUpdateItem(
                                update = update,
                                onClick = {},
                                onUnignore = { viewModel.unignore(update.packageName) }
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * The same key in every section: an update moving to another one, e.g. to the pending ones once
 * downloaded, stays the same row and keeps D-pad focus. With a key per section the row was
 * recreated, and focus fell to the first element on screen, the search of the navigation rail.
 * An update shows in one section only.
 */
private fun updateKey(update: Update): String = "update-${update.packageName}"

private fun Download?.isActive(): Boolean {
    if (this == null) return false
    if (isAwaitingInstall) return false
    return !isFinished || status == DownloadStatus.COMPLETED
}

private fun LazyListScope.updateItems(
    entries: List<Map.Entry<Update, Download?>>,
    failures: Map<String, String>,
    onNavigateTo: (Destination) -> Unit,
    onRequestUpdate: (Update) -> Unit,
    onCancelUpdate: (String) -> Unit,
    onInstallPending: (String) -> Unit,
    checkingPackages: Set<String>,
    firstRowKey: String?
) {
    items(
        items = entries,
        key = { updateKey(it.key) }
    ) { (update, download) ->
        AppUpdateItem(
            update = update,
            download = download,
            isChecking = update.packageName in checkingPackages,
            errorMessage = failures[update.packageName],
            unavailableReason = update.unavailableReason?.let { stringResource(it) },
            onClick = {
                onNavigateTo(Destination.AppUpdate(update))
            },
            onUpdate = { onRequestUpdate(update) },
            onCancel = { onCancelUpdate(update.packageName) },
            onInstall = { onInstallPending(update.packageName) },
            isFirstRow = updateKey(update) == firstRowKey
        )
    }
}
