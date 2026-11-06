/*
 * SPDX-FileCopyrightText: 2026 Aurora OSS
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.compose.ui.main

import android.text.format.DateUtils
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.aurora.store.compose.composition.LocalUI
import com.aurora.store.compose.composition.UI
import com.aurora.store.compose.navigation.Destination
import com.aurora.store.compose.navigation.FocusArea
import com.aurora.store.compose.navigation.FocusRole
import com.aurora.store.compose.navigation.LaunchedOnOpening
import com.aurora.store.compose.navigation.focusReturnTarget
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

    // A bottom bar sits below endlessly loading streams, so a D-pad never reaches it. TVs get
    // a navigation rail instead, one press to the left from anywhere.
    val useNavigationRail = LocalUI.current == UI.TV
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
    // With a D-pad, coming back from a screen opened in the sheet reopens the sheet, with focus
    // on the entry it was opened from (see FocusReturn)
    var reopenMoreSheet by rememberSaveable { mutableStateOf(false) }
    val inputModeManager = LocalInputModeManager.current
    LaunchedEffect(Unit) {
        if (reopenMoreSheet) {
            reopenMoreSheet = false
            showMoreSheet = true
        }
    }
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
            // Closed without opening a screen, focus returns to the button below (see FocusReturn)
            onDismiss = { showMoreSheet = false },
            onNavigateTo = { destination ->
                showMoreSheet = false
                reopenMoreSheet = inputModeManager.inputMode == InputMode.Keyboard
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
                    // TV has no pull-to-refresh (see UpdatesScreen), so its Updates tab offers
                    // the check here, where the D-pad reaches it from the top of the list. Next
                    // to it shows when the last check finished: by default, periodic checks wait
                    // until the device is idle, so the list can be older than the interval.
                    val isUpdatesTab = MainTab.entries[pagerState.currentPage] == MainTab.UPDATES
                    if (LocalUI.current == UI.TV && isUpdatesTab) {
                        val lastChecked by updatesViewModel.lastChecked
                            .collectAsStateWithLifecycle()
                        if (lastChecked > 0) {
                            Text(
                                text = stringResource(
                                    R.string.updates_last_checked,
                                    DateUtils.getRelativeDateTimeString(
                                        LocalContext.current,
                                        lastChecked,
                                        DateUtils.DAY_IN_MILLIS,
                                        DateUtils.WEEK_IN_MILLIS,
                                        0
                                    )
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { updatesViewModel.fetchUpdates() }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_refresh),
                                contentDescription = stringResource(R.string.check_updates)
                            )
                        }
                    }
                    IconButton(
                        modifier = Modifier.focusReturnTarget(),
                        onClick = { onNavigateTo(Destination.Notifications) }
                    ) {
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
                    IconButton(
                        modifier = Modifier.focusReturnTarget(),
                        onClick = { onNavigateTo(Destination.Downloads) }
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_download_manager),
                            contentDescription = stringResource(R.string.title_download_manager)
                        )
                    }
                    IconButton(
                        modifier = Modifier.focusReturnTarget(),
                        onClick = { showMoreSheet = true }
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_settings_account),
                            contentDescription = stringResource(R.string.title_more)
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            if (!useNavigationRail) {
                FloatingActionButton(onClick = { onNavigateTo(Destination.Search) }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_round_search),
                        contentDescription = stringResource(R.string.action_search)
                    )
                }
            }
        },
        bottomBar = {
            if (!useNavigationRail) {
                NavigationBar {
                    MainTab.entries.forEachIndexed { index, tab ->
                        NavigationBarItem(
                            selected = pagerState.currentPage == index,
                            onClick = {
                                coroutineScope.launch { pagerState.animateScrollToPage(index) }
                            },
                            icon = { TabIcon(tab = tab, updateCount = updateCount) },
                            label = { Text(stringResource(tab.labelRes)) }
                        )
                    }
                }
            }
        }
    ) { paddingValues ->
        Row(
            modifier = Modifier
                .padding(paddingValues)
                .consumeWindowInsets(paddingValues)
                .fillMaxSize()
        ) {
            if (useNavigationRail) {
                NavigationRail(modifier = Modifier.fillMaxHeight()) {
                    // Search and the tabs as one evenly spaced column. The rail's header slot put
                    // 8 dp more below search than between the tabs. The tiles keep the 16 dp the
                    // app icons in the rows next to them keep between each other. The column
                    // starts 4 dp lower, so "Apps" lines up with the first row of apps on the
                    // Apps and Games tabs, and keeps 8 dp to the sides, which widens the rail
                    // for the tiles and moves the content along.
                    // Coming back from the content, focus lands on the open tab rather than on
                    // whichever item happens to be level with the focused row (see FocusArea)
                    FocusArea(key = "rail", returnsToLeft = false) {
                        Column(
                            modifier = Modifier.padding(start = 8.dp, top = 4.dp, end = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            RailTile(
                                label = stringResource(R.string.action_search),
                                filled = true,
                                onClick = { onNavigateTo(Destination.Search) },
                                modifier = Modifier.focusReturnTarget()
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_round_search),
                                    contentDescription = null
                                )
                            }
                            MainTab.entries.forEachIndexed { index, tab ->
                                RailTile(
                                    label = stringResource(tab.labelRes),
                                    filled = pagerState.currentPage == index,
                                    selected = pagerState.currentPage == index,
                                    onClick = {
                                        coroutineScope.launch {
                                            pagerState.animateScrollToPage(index)
                                        }
                                    },
                                    modifier = Modifier.focusReturnTarget(
                                        key = tab,
                                        role = if (pagerState.currentPage == index) {
                                            FocusRole.Selected
                                        } else {
                                            FocusRole.Normal
                                        }
                                    )
                                ) {
                                    TabIcon(tab = tab, updateCount = updateCount)
                                }
                            }
                        }
                    }
                }
            }

            // Neighbouring tabs stay composed so switching is instant. They are focusable too,
            // though: a D-pad moving focus into one scrolls the pager there, which switched tabs
            // unasked and made Back from app details land on another tab. ViewModels and saved
            // state survive, so TVs only compose the visible tab.
            val composedNeighbours = if (useNavigationRail) 0 else MainTab.entries.size - 1
            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                HorizontalPager(
                    state = pagerState,
                    userScrollEnabled = false,
                    beyondViewportPageCount = composedNeighbours,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    // With the D-pad, coming back from the rail returns to where focus left the
                    // tab, or to where the tab starts, rather than to whatever lies level with the
                    // rail's item, e.g. a section title. The open tab is also where focus starts.
                    FocusArea(
                        key = MainTab.entries[page],
                        startsScreen = page == pagerState.currentPage
                    ) {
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

/**
 * An entry of the TV navigation rail: icon and label inside one tile shaped like the search
 * button, so every entry reads as a button of its own. The tiles lead to whole sections and are
 * as large as the app icons next to them rather than smaller. Open tab and search are filled,
 * the others outlined. Long translations shrink rather than spill out of the tile.
 *
 * @param selected whether this tab is open, or null for an entry that is no tab
 */
@Composable
private fun RailTile(
    label: String,
    filled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean? = null,
    icon: @Composable () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.large
    val color = if (filled) colors.primaryContainer else colors.surfaceContainer
    val contentColor = if (filled) colors.onPrimaryContainer else colors.onSurfaceVariant
    val border = if (filled) null else BorderStroke(1.dp, colors.outline)
    val size = dimensionResource(R.dimen.icon_size_large)
    val content: @Composable () -> Unit = {
        Column(
            modifier = Modifier.padding(horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            icon()
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 12.sp)
            )
        }
    }
    if (selected == null) {
        Surface(
            onClick = onClick,
            modifier = modifier.size(size),
            shape = shape,
            color = color,
            contentColor = contentColor,
            border = border,
            content = content
        )
    } else {
        Surface(
            selected = selected,
            onClick = onClick,
            modifier = modifier.size(size),
            shape = shape,
            color = color,
            contentColor = contentColor,
            border = border,
            content = content
        )
    }
}

@Composable
private fun TabIcon(tab: MainTab, updateCount: Int) {
    if (tab == MainTab.UPDATES && updateCount > 0) {
        BadgedBox(badge = { Badge { Text("$updateCount") } }) {
            Icon(painter = painterResource(tab.iconRes), contentDescription = null)
        }
    } else {
        Icon(painter = painterResource(tab.iconRes), contentDescription = null)
    }
}
