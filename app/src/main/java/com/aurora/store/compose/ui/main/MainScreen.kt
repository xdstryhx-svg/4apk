/*
 * SPDX-FileCopyrightText: 2026 Aurora OSS
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.compose.ui.main

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aurora.extensions.requiresObbDir
import com.aurora.extensions.toast
import com.aurora.store.MainViewModel
import com.aurora.store.R
import com.aurora.store.compose.composable.InsufficientStorageDialog
import com.aurora.store.compose.composable.PermissionUpdateWarningDialog
import com.aurora.store.compose.composable.TopAppBar
import com.aurora.store.compose.composable.TrackerUpdateWarningDialog
import com.aurora.store.compose.composition.LocalNetworkStatus
import com.aurora.store.compose.navigation.Destination
import com.aurora.store.compose.navigation.LaunchedOnOpening
import com.aurora.store.compose.ui.apps.AppsGamesScreen
import com.aurora.store.compose.ui.commons.MoreSheet
import com.aurora.store.compose.ui.commons.NetworkScreen
import com.aurora.store.compose.ui.sheets.AppUpdateSheet
import com.aurora.store.compose.ui.updates.UpdatesScreen
import com.aurora.store.data.model.NetworkStatus
import com.aurora.store.data.model.PermissionType
import com.aurora.store.data.model.StorageRequirement
import com.aurora.store.data.providers.PermissionProvider.Companion.isGranted
import com.aurora.store.data.room.update.Update
import com.aurora.store.util.Preferences
import com.aurora.store.util.Preferences.PREFERENCE_UPDATES_WARN_PERMISSIONS
import com.aurora.store.util.Preferences.PREFERENCE_UPDATES_WARN_TRACKERS
import com.aurora.store.util.StorageUtil
import com.aurora.store.viewmodel.all.UpdatesViewModel
import com.aurora.store.viewmodel.notifications.NotificationsViewModel
import kotlinx.coroutines.launch

private enum class MainTab(
    @StringRes val labelRes: Int,
    @DrawableRes val iconRes: Int
) {
    APPS(R.string.title_apps, R.drawable.ic_apps),
    GAMES(R.string.title_games, R.drawable.ic_games),
    UPDATES(R.string.title_updates, R.drawable.ic_updates)
}

@Composable
fun MainScreen(
    initialTab: Int = 0,
    mainViewModel: MainViewModel = hiltViewModel(),
    updatesViewModel: UpdatesViewModel = hiltViewModel(),
    notificationsViewModel: NotificationsViewModel = hiltViewModel(),
    onNavigateTo: (Destination) -> Unit = {}
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val networkStatus = LocalNetworkStatus.current
    val updates by mainViewModel.updateHelper.updates.collectAsStateWithLifecycle(
        initialValue = null
    )
    val updateCount = updates?.size ?: 0
    val notificationCount by notificationsViewModel.unreadCount.collectAsStateWithLifecycle()
    val downloads by updatesViewModel.downloadsList.collectAsStateWithLifecycle()

    val coroutineScope = rememberCoroutineScope()
    val pagerState = rememberPagerState(
        initialPage = initialTab.coerceIn(
            0,
            MainTab.entries.size - 1
        )
    ) {
        MainTab.entries.size
    }

    var showMoreSheet by remember { mutableStateOf(false) }
    val warnPermissions = remember {
        Preferences.getBoolean(context, PREFERENCE_UPDATES_WARN_PERMISSIONS, false)
    }
    var appUpdateTarget by remember { mutableStateOf<Update?>(null) }
    var permissionWarning by remember { mutableStateOf<Update?>(null) }
    var storageWarning by remember { mutableStateOf<StorageRequirement?>(null) }
    val checks = updatesViewModel.checks
    val checkingPackages by checks.checking.collectAsStateWithLifecycle()
    // Updates held back because they add trackers, confirmed one at a time
    val heldUpdates by checks.held.collectAsStateWithLifecycle()

    // Opening Updates checks for updates, unless a check is running already. Coming back to it
    // from a screen opened on top, e.g. app details, is no opening (see LaunchedOnOpening).
    val showsUpdates = MainTab.entries[pagerState.currentPage] == MainTab.UPDATES
    LaunchedOnOpening(isOpen = showsUpdates) { updatesViewModel.fetchUpdates() }

    LaunchedEffect(Unit) {
        updatesViewModel.storageWarning.collect { storageWarning = it }
    }

    fun handleNavigation(destination: Destination) {
        when (destination) {
            is Destination.AppUpdate -> appUpdateTarget = destination.update
            else -> onNavigateTo(destination)
        }
    }

    fun checkTrackersThenUpdate(update: Update) {
        // Asked before the check, as "Update all" does: the check runs outside this screen (see
        // UpdateStarter), which cannot open the permission's screen once it is done
        if (update.fileList.requiresObbDir() &&
            !isGranted(context, PermissionType.STORAGE_MANAGER)
        ) {
            onNavigateTo(
                Destination.PermissionRationale(setOf(PermissionType.STORAGE_MANAGER))
            )
        } else if (!Preferences.getBoolean(context, PREFERENCE_UPDATES_WARN_TRACKERS, false)) {
            updatesViewModel.download(update)
        } else {
            checks.checkThenUpdate(update)
        }
    }

    /**
     * With the tracker warning on, each update is checked first, a few at a time, and each row
     * shows its check and can cancel it. An update that adds no trackers is downloaded once its
     * own check and those of the updates above it are done, so the list is downloaded from the
     * top; the others wait for the same confirmation as a single update.
     */
    fun performUpdateAll(updates: List<Update>) {
        if (!Preferences.getBoolean(context, PREFERENCE_UPDATES_WARN_TRACKERS, false)) {
            updatesViewModel.downloadAll(updates)
        } else {
            checks.updateAll(updates)
        }
    }

    if (networkStatus == NetworkStatus.UNAVAILABLE) {
        NetworkScreen()
        return
    }

    if (showMoreSheet) {
        MoreSheet(
            onDismiss = { showMoreSheet = false },
            onNavigateTo = { destination ->
                showMoreSheet = false
                onNavigateTo(destination)
            }
        )
    }

    appUpdateTarget?.let { app ->
        AppUpdateSheet(
            update = app,
            onDismiss = { appUpdateTarget = null },
            onNavigateTo = { destination ->
                appUpdateTarget = null
                onNavigateTo(destination)
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(MainTab.entries[pagerState.currentPage].labelRes),
                showNavigationIcon = false,
                actions = {
                    IconButton(onClick = { onNavigateTo(Destination.Notifications) }) {
                        BadgedBox(
                            badge = {
                                if (notificationCount > 0) Badge { Text("$notificationCount") }
                            }
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_notifications),
                                contentDescription = stringResource(R.string.title_notifications)
                            )
                        }
                    }
                    IconButton(onClick = { onNavigateTo(Destination.Downloads) }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_download_manager),
                            contentDescription = stringResource(R.string.title_download_manager)
                        )
                    }
                    IconButton(onClick = { showMoreSheet = true }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_settings_account),
                            contentDescription = stringResource(R.string.title_more)
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { onNavigateTo(Destination.Search) }) {
                Icon(
                    painter = painterResource(R.drawable.ic_round_search),
                    contentDescription = stringResource(R.string.action_search)
                )
            }
        },
        bottomBar = {
            NavigationBar {
                MainTab.entries.forEachIndexed { index, tab ->
                    NavigationBarItem(
                        selected = pagerState.currentPage == index,
                        onClick = {
                            coroutineScope.launch { pagerState.animateScrollToPage(index) }
                        },
                        icon = {
                            if (tab == MainTab.UPDATES && updateCount > 0) {
                                BadgedBox(badge = { Badge { Text("$updateCount") } }) {
                                    Icon(
                                        painter = painterResource(tab.iconRes),
                                        contentDescription = null
                                    )
                                }
                            } else {
                                Icon(
                                    painter = painterResource(tab.iconRes),
                                    contentDescription = null
                                )
                            }
                        },
                        label = { Text(stringResource(tab.labelRes)) }
                    )
                }
            }
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .padding(paddingValues)
                .consumeWindowInsets(paddingValues)
                .fillMaxSize()
        ) {
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = false,
                beyondViewportPageCount = MainTab.entries.size - 1,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                when (MainTab.entries[page]) {
                    MainTab.APPS -> AppsGamesScreen(
                        pageType = 0,
                        onNavigateTo = onNavigateTo
                    )
                    MainTab.GAMES -> AppsGamesScreen(
                        pageType = 1,
                        onNavigateTo = ::handleNavigation
                    )
                    MainTab.UPDATES -> {
                        UpdatesScreen(
                            viewModel = updatesViewModel,
                            onNavigateTo = ::handleNavigation,
                            onRequestUpdate = { update ->
                                if (warnPermissions && update.newPermissions.isNotEmpty()) {
                                    permissionWarning = update
                                } else {
                                    checkTrackersThenUpdate(update)
                                }
                            },
                            onRequestUpdateAll = { selectedUpdates ->
                                val needsObb = selectedUpdates.any {
                                    it.fileList.requiresObbDir()
                                }
                                if (needsObb &&
                                    !isGranted(context, PermissionType.STORAGE_MANAGER)
                                ) {
                                    onNavigateTo(
                                        Destination.PermissionRationale(
                                            setOf(PermissionType.STORAGE_MANAGER)
                                        )
                                    )
                                } else {
                                    val (heldBack, toUpdate) = selectedUpdates.partition {
                                        warnPermissions && it.newPermissions.isNotEmpty()
                                    }
                                    if (heldBack.isNotEmpty()) {
                                        context.toast(
                                            resources.getQuantityString(
                                                R.plurals.updates_skipped_new_permissions,
                                                heldBack.size,
                                                heldBack.size
                                            )
                                        )
                                    }
                                    performUpdateAll(toUpdate)
                                }
                            },
                            onCancelUpdate = { packageName ->
                                if (downloads.any {
                                        it.packageName == packageName && !it.isFinished
                                    }
                                ) {
                                    checks.drop(packageName)
                                    updatesViewModel.cancelDownload(packageName)
                                } else {
                                    checks.cancel(packageName)
                                }
                            },
                            onCancelAll = {
                                checks.cancelAll()
                                updatesViewModel.cancelAll()
                            },
                            checkingPackages = checkingPackages
                        )
                    }
                }
            }
        }
    }

    permissionWarning?.let { update ->
        PermissionUpdateWarningDialog(
            permissions = update.newPermissions,
            onConfirm = {
                permissionWarning = null
                checkTrackersThenUpdate(update)
            },
            onDismiss = { permissionWarning = null }
        )
    }

    heldUpdates.firstOrNull()?.let { (update, trackers) ->
        TrackerUpdateWarningDialog(
            trackers = trackers,
            appName = update.displayName,
            onConfirm = { checks.confirmed(update) },
            onDismiss = { checks.declined(update) }
        )
    }

    storageWarning?.let { requirement ->
        InsufficientStorageDialog(
            requirement = requirement,
            onFreeUpSpace = {
                storageWarning = null
                StorageUtil.openFreeUpSpace(context)
            },
            onDismiss = { storageWarning = null }
        )
    }
}
