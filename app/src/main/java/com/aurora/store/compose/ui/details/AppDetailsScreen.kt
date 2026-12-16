/*
 * SPDX-FileCopyrightText: 2026 Aurora OSS
 * SPDX-FileCopyrightText: 2025 The Calyx Institute
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.compose.ui.details

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.adaptive.WindowAdaptiveInfo
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.layout.AdaptStrategy
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.PaneAdaptedValue
import androidx.compose.material3.adaptive.layout.SupportingPaneScaffoldDefaults
import androidx.compose.material3.adaptive.layout.SupportingPaneScaffoldRole
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.material3.adaptive.navigation.NavigableSupportingPaneScaffold
import androidx.compose.material3.adaptive.navigation.rememberSupportingPaneScaffoldNavigator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewScreenSizes
import androidx.compose.ui.tooling.preview.PreviewWrapper
import androidx.compose.ui.unit.LayoutDirection
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import com.aurora.extensions.appInfo
import com.aurora.extensions.openPlayStore
import com.aurora.extensions.requiresGMS
import com.aurora.extensions.requiresObbDir
import com.aurora.extensions.share
import com.aurora.extensions.toast
import com.aurora.gplayapi.model.App
import com.aurora.gplayapi.model.DataSafetyReport
import com.aurora.gplayapi.model.Review
import com.aurora.gplayapi.model.StreamBundle
import com.aurora.gplayapi.model.StreamCluster
import com.aurora.gplayapi.model.TopChart
import com.aurora.store.ComposeActivity
import com.aurora.store.R
import com.aurora.store.compose.composable.ClusterRow
import com.aurora.store.compose.composable.ContainedLoadingIndicator
import com.aurora.store.compose.composable.InsufficientStorageDialog
import com.aurora.store.compose.composable.PermissionUpdateWarningDialog
import com.aurora.store.compose.composable.Placeholder
import com.aurora.store.compose.composable.RowFocusAnchor
import com.aurora.store.compose.composable.ScrollHint
import com.aurora.store.compose.composable.SectionHeader
import com.aurora.store.compose.composable.ShimmerCarouselSection
import com.aurora.store.compose.composable.StreamCarousel
import com.aurora.store.compose.composable.TopAppBar
import com.aurora.store.compose.composable.TrackerUpdateWarningDialog
import com.aurora.store.compose.composable.rememberRowFocusAnchor
import com.aurora.store.compose.navigation.Destination
import com.aurora.store.compose.navigation.FocusArea
import com.aurora.store.compose.navigation.FocusRole
import com.aurora.store.compose.navigation.FocusStartsOnPrimary
import com.aurora.store.compose.navigation.LocalFocusArea
import com.aurora.store.compose.navigation.LocalFocusReturn
import com.aurora.store.compose.navigation.Screen
import com.aurora.store.compose.navigation.focusReturnTarget
import com.aurora.store.compose.preview.AppPreviewProvider
import com.aurora.store.compose.preview.ThemePreviewProvider
import com.aurora.store.compose.ui.commons.ForceRestartDialog
import com.aurora.store.compose.ui.commons.PermissionRationaleScreen
import com.aurora.store.compose.ui.details.composable.Actions
import com.aurora.store.compose.ui.details.composable.Changelog
import com.aurora.store.compose.ui.details.composable.Compatibility
import com.aurora.store.compose.ui.details.composable.DataSafety
import com.aurora.store.compose.ui.details.composable.Details
import com.aurora.store.compose.ui.details.composable.DeveloperDetails
import com.aurora.store.compose.ui.details.composable.PlayListing
import com.aurora.store.compose.ui.details.composable.Privacy
import com.aurora.store.compose.ui.details.composable.RatingAndReviews
import com.aurora.store.compose.ui.details.composable.Screenshots
import com.aurora.store.compose.ui.details.composable.Tags
import com.aurora.store.compose.ui.details.composable.Testing
import com.aurora.store.compose.ui.details.composable.UserReview
import com.aurora.store.compose.ui.details.menu.AppDetailsMenu
import com.aurora.store.compose.ui.details.menu.MenuItem
import com.aurora.store.compose.ui.details.navigation.ExtraScreen
import com.aurora.store.compose.ui.dev.DevProfileScreen
import com.aurora.store.compose.ui.sheets.AccountPickerSheet
import com.aurora.store.compose.ui.sheets.InstallErrorSheet
import com.aurora.store.data.installer.AppInstaller
import com.aurora.store.data.model.AppState
import com.aurora.store.data.model.ExodusTracker
import com.aurora.store.data.model.PermissionType
import com.aurora.store.data.model.Report
import com.aurora.store.data.model.Scores
import com.aurora.store.data.model.StorageRequirement
import com.aurora.store.data.providers.PermissionProvider.Companion.isGranted
import com.aurora.store.data.providers.PermissionProvider.Companion.isPermittedToInstall
import com.aurora.store.data.room.account.Account
import com.aurora.store.data.room.update.Update
import com.aurora.store.util.FlavouredUtil
import com.aurora.store.util.PackageUtil
import com.aurora.store.util.Preferences
import com.aurora.store.util.Preferences.PREFERENCE_UPDATES_WARN_PERMISSIONS
import com.aurora.store.util.Preferences.PREFERENCE_UPDATES_WARN_TRACKERS
import com.aurora.store.util.ShortcutManagerUtil
import com.aurora.store.util.StorageUtil
import com.aurora.store.viewmodel.details.AppDetailsViewModel
import com.jakewharton.processphoenix.ProcessPhoenix
import kotlinx.coroutines.launch

/** Labels and actions of the button row for one state of the app */
private class ActionsState(
    val primary: String,
    val secondary: String,
    val isPrimaryEnabled: Boolean = true,
    val isSecondaryEnabled: Boolean = true,
    val onPrimary: () -> Unit = {},
    val onSecondary: () -> Unit = {}
)

/**
 * The label of the primary action while the app is on its way in: the step it is at, as the
 * update list shows it, since there is nothing to open yet. `null` while nothing is under way.
 * [isChecking] covers the checks between pressing "Update" and the download being queued.
 */
@StringRes
internal fun busyLabel(state: AppState, isChecking: Boolean): Int? = when (state) {
    is AppState.Queued -> R.string.status_queued
    is AppState.Downloading -> R.string.status_downloading
    is AppState.Verifying -> R.string.status_verifying
    is AppState.Installing -> R.string.action_installing
    is AppState.Purchasing -> R.string.action_preparing
    else -> if (isChecking) R.string.action_preparing else null
}

@Composable
fun AppDetailsScreen(
    packageName: String,
    onNavigateTo: (Destination) -> Unit,
    viewModel: AppDetailsViewModel = hiltViewModel(key = packageName),
    forceSinglePane: Boolean = false,
    listFocusRequester: FocusRequester? = null
) {
    val context = LocalContext.current

    val app by viewModel.app.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val featuredReviews by viewModel.featuredReviews.collectAsStateWithLifecycle()
    val userReview by viewModel.userReview.collectAsStateWithLifecycle()
    val favorite by viewModel.favourite.collectAsStateWithLifecycle()
    val exodusReport by viewModel.exodusReport.collectAsStateWithLifecycle()
    val dataSafetyReport by viewModel.dataSafetyReport.collectAsStateWithLifecycle()
    val categoryIconUrl by viewModel.categoryIconUrl.collectAsStateWithLifecycle()
    val plexusScores by viewModel.plexusScores.collectAsStateWithLifecycle()
    val installError by viewModel.installError.collectAsStateWithLifecycle()
    val suggestionsBundle by viewModel.suggestionsBundle.collectAsStateWithLifecycle()
    val canDownload by viewModel.canDownload.collectAsStateWithLifecycle()
    val testingProgramUpdating by viewModel.testingProgramUpdating.collectAsStateWithLifecycle()
    val testingProgramSubscribed by
        viewModel.testingProgramSubscribed.collectAsStateWithLifecycle()
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    var storageWarning by remember { mutableStateOf<StorageRequirement?>(null) }
    val updateCheck = remember(packageName) { viewModel.updateChecks.forApp(packageName) }
    val checkingUpdates by viewModel.updateChecks.checking.collectAsStateWithLifecycle()
    val heldUpdates by viewModel.updateChecks.held.collectAsStateWithLifecycle()

    LaunchedEffect(key1 = packageName) { viewModel.fetchAppDetails(packageName) }

    LaunchedEffect(Unit) {
        viewModel.storageWarning.collect { storageWarning = it }
    }

    LaunchedEffect(Unit) {
        viewModel.reviewPosted.collect { success ->
            context.toast(
                if (success) R.string.toast_rated_success else R.string.toast_rated_failed
            )
        }
    }

    app?.let { loadedApp ->
        installError?.let { err ->
            InstallErrorSheet(
                app = loadedApp,
                error = err.error,
                extra = err.extra,
                isAnonymous = viewModel.authProvider.isAnonymous,
                onBuy = { context.openPlayStore(loadedApp.packageName) },
                onDismiss = viewModel::dismissInstallError
            )
        }
    }

    // With a D-pad, the details open on their main action, the way app stores on TVs do, also
    // next to a list and while they still load (see FocusArea)
    FocusArea(key = packageName) {
        FocusStartsOnPrimary()
        AnimatedContent(
            targetState = state,
            contentKey = { stateKey(it, app) },
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "AppDetailsState"
        ) { currentState ->
            when {
                currentState is AppState.Error ->
                    ScreenContentError(
                        message = currentState.message,
                        onRetry = { viewModel.fetchAppDetails(packageName) }
                    )

                currentState is AppState.Loading || app == null ->
                    ScreenContentLoading()

                else -> {
                    val loadedApp = app!!
                    ScreenContentApp(
                        app = loadedApp,
                        featuredReviews = featuredReviews,
                        userReview = userReview,
                        suggestionsBundle = suggestionsBundle,
                        isFavorite = favorite,
                        isAnonymous = viewModel.authProvider.isAnonymous,
                        canDownload = canDownload,
                        testingProgramUpdating = testingProgramUpdating,
                        testingProgramSubscribed = testingProgramSubscribed,
                        state = currentState,
                        plexusScores = plexusScores,
                        dataSafetyReport = dataSafetyReport,
                        categoryIconUrl = categoryIconUrl,
                        exodusReport = exodusReport,
                        onNavigateTo = onNavigateTo,
                        onLoadMoreCluster = { cluster -> viewModel.loadMoreCluster(cluster) },
                        accounts = accounts,
                        storageWarning = storageWarning,
                        onDismissStorageWarning = { storageWarning = null },
                        onDownload = { requestedApp -> viewModel.enqueueDownload(requestedApp) },
                        onDownloadWith = { requestedApp, accountId ->
                            viewModel.enqueueDownloadWith(requestedApp, accountId)
                        },
                        onFavorite = { viewModel.toggleFavourite(loadedApp) },
                        onCancelDownload = { viewModel.cancelDownload(loadedApp) },
                        onUninstall = { AppInstaller.uninstall(context, packageName) },
                        onOpen = {
                            try {
                                context.startActivity(
                                    PackageUtil.getLaunchIntent(context, packageName)
                                )
                            } catch (_: ActivityNotFoundException) {
                                context.toast(R.string.unable_to_open)
                            }
                        },
                        onTestingSubscriptionChange = { subscribe ->
                            viewModel.updateTestingProgramStatus(packageName, subscribe)
                        },
                        onSubmitReview = { rating, title, comment ->
                            viewModel.postAppReview(
                                loadedApp.packageName,
                                Review(title = title, comment = comment, rating = rating),
                                testingProgramSubscribed
                                    ?: loadedApp.testingProgram?.isSubscribed
                                    ?: false
                            )
                        },
                        onDeleteReview = { viewModel.deleteAppReview(loadedApp) },
                        forceSinglePane = forceSinglePane,
                        listFocusRequester = listFocusRequester,
                        isCheckingUpdate = updateCheck.isChecking(checkingUpdates),
                        updateQuestion = updateCheck.question(heldUpdates),
                        onUpdate = viewModel::update,
                        onCheckThenUpdate = updateCheck::start,
                        onCancelCheck = updateCheck::cancel,
                        onConfirmUpdate = updateCheck::confirmed,
                        onDeclineUpdate = updateCheck::declined,
                        onFetchTopChart = viewModel::topChartCluster,
                        onForceRestart = {
                            val intent = Intent(context, ComposeActivity::class.java)
                                .putExtra("packageName", packageName)
                            ProcessPhoenix.triggerRebirth(context, intent)
                        }
                    )
                }
            }
        }
    }
}

private fun stateKey(state: AppState, app: App?): String = when {
    state is AppState.Error -> "error"
    state is AppState.Loading || app == null -> "loading"
    else -> "content"
}

/**
 * Composable to show progress while fetching app details
 */
@Composable
private fun ScreenContentLoading() {
    Scaffold(
        topBar = { TopAppBar() }
    ) { paddingValues ->
        ContainedLoadingIndicator(modifier = Modifier.padding(paddingValues))
    }
}

/**
 * Composable to display errors related to fetching app details
 */
@Composable
private fun ScreenContentError(message: String? = null, onRetry: (() -> Unit)? = null) {
    Scaffold(
        topBar = { TopAppBar() }
    ) { paddingValues ->
        Placeholder(
            modifier = Modifier.padding(paddingValues),
            painter = painterResource(R.drawable.ic_refresh),
            message = message ?: stringResource(R.string.toast_app_unavailable),
            actionLabel = onRetry?.let { stringResource(R.string.action_retry) },
            onAction = onRetry
        )
    }
}

/**
 * Composable to display app details and suggestions
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScreenContentApp(
    app: App,
    featuredReviews: List<Review> = emptyList(),
    userReview: Review? = null,
    suggestionsBundle: StreamBundle? = StreamBundle.EMPTY,
    isFavorite: Boolean = false,
    isAnonymous: Boolean = true,
    canDownload: Boolean = false,
    testingProgramUpdating: Boolean = false,
    testingProgramSubscribed: Boolean? = null,
    state: AppState = AppState.Unavailable,
    plexusScores: Scores? = null,
    dataSafetyReport: DataSafetyReport? = null,
    categoryIconUrl: String? = null,
    exodusReport: Report? = null,
    onNavigateTo: (Destination) -> Unit = {},
    onLoadMoreCluster: (cluster: StreamCluster) -> Unit = {},
    accounts: List<Account> = emptyList(),
    storageWarning: StorageRequirement? = null,
    onDismissStorageWarning: () -> Unit = {},
    onDownload: (requestedApp: App) -> Unit = {},
    onDownloadWith: (requestedApp: App, accountId: String) -> Unit = { _, _ -> },
    onFavorite: () -> Unit = {},
    onCancelDownload: () -> Unit = {},
    onUninstall: () -> Unit = {},
    onOpen: () -> Unit = {},
    onTestingSubscriptionChange: (subscribe: Boolean) -> Unit = {},
    onSubmitReview: (rating: Int, title: String, comment: String) -> Unit = { _, _, _ -> },
    onDeleteReview: () -> Unit = {},
    windowAdaptiveInfo: WindowAdaptiveInfo = currentWindowAdaptiveInfoV2(),
    forceSinglePane: Boolean = false,
    listFocusRequester: FocusRequester? = null,
    onFetchTopChart: suspend (chart: TopChart, title: String) -> StreamCluster? = { _, _ -> null },
    isCheckingUpdate: Boolean = false,
    updateQuestion: Pair<Update, List<ExodusTracker>>? = null,
    onUpdate: (update: Update) -> Unit = {},
    onCheckThenUpdate: (update: Update) -> Unit = {},
    onCancelCheck: () -> Unit = {},
    onConfirmUpdate: (update: Update) -> Unit = {},
    onDeclineUpdate: (update: Update) -> Unit = {},
    onForceRestart: () -> Unit = {}
) {
    val context = LocalContext.current

    // Gated decision 1 (phase-6 migration plan): gate on the session's DOWNLOAD capability
    // rather than on account presence. Aurora's isAnonymous ("dispensed Play account") is a
    // different concept from a gplayapi-v4 anonymous session, and every anonymously-fetched
    // app's isFree is false (the V2 proto's Price is always empty), so gating on !isAnonymous
    // the way v3 did would make Install vanish catalogue-wide for anonymous sessions. Free
    // apps are always acquirable regardless.
    val canAcquire = app.isFree || canDownload

    var scaffoldDirective = calculatePaneScaffoldDirective(windowAdaptiveInfo)
    var isScreenshotOpen by remember { mutableStateOf(false) }
    val suggestionRowFocus = rememberRowFocusAnchor()

    val towardsList = when (LocalLayoutDirection.current) {
        LayoutDirection.Ltr -> FocusDirection.Left
        LayoutDirection.Rtl -> FocusDirection.Right
    }

    if (forceSinglePane || isScreenshotOpen) {
        scaffoldDirective = scaffoldDirective.copy(maxHorizontalPartitions = 1)
    }

    val scaffoldNavigator = rememberSupportingPaneScaffoldNavigator<NavKey>(
        scaffoldDirective = scaffoldDirective,
        adaptStrategies = SupportingPaneScaffoldDefaults.adaptStrategies(
            supportingPaneAdaptStrategy = AdaptStrategy.Hide
        )
    )
    val showsScreenshot =
        scaffoldNavigator.currentDestination?.contentKey is ExtraScreen.Screenshot
    LaunchedEffect(showsScreenshot) { if (!showsScreenshot) isScreenshotOpen = false }
    val coroutineScope = rememberCoroutineScope()

    var isTopChartLoading by remember { mutableStateOf(false) }

    fun onTopChartClick(chart: TopChart, title: String) {
        if (isTopChartLoading) return
        isTopChartLoading = true
        coroutineScope.launch {
            val cluster = try {
                onFetchTopChart(chart, title)
            } finally {
                isTopChartLoading = false
            }
            if (cluster != null) {
                onNavigateTo(Destination.StreamBrowse(cluster))
            } else {
                context.toast(R.string.no_apps_available)
            }
        }
    }
    val shouldShowMenuOnMainPane = scaffoldNavigator
        .scaffoldValue[SupportingPaneScaffoldRole.Supporting] == PaneAdaptedValue.Hidden
    var showRestartDialog by remember { mutableStateOf(false) }
    var showAccountPicker by remember { mutableStateOf(false) }
    val warnTrackers = remember {
        Preferences.getBoolean(context, PREFERENCE_UPDATES_WARN_TRACKERS, false)
    }
    val warnPermissions = remember {
        Preferences.getBoolean(context, PREFERENCE_UPDATES_WARN_PERMISSIONS, false)
    }
    var permissionWarning by remember { mutableStateOf<List<String>?>(null) }

    if (showRestartDialog) {
        ForceRestartDialog(onConfirm = onForceRestart)
    }

    fun onNavigateBack() {
        coroutineScope.launch {
            scaffoldNavigator.navigateBack()
        }
    }

    fun showExtraPane(screen: NavKey) {
        coroutineScope.launch {
            if (screen is ExtraScreen.Screenshot) {
                isScreenshotOpen = true
                // The scaffold only re-lays out on navigation; let the directive land first
                withFrameNanos { }
                withFrameNanos { }
            }
            scaffoldNavigator.navigateTo(SupportingPaneScaffoldRole.Extra, screen)
        }
    }

    /**
     * Installs [requestedApp], by default this page's app at its version, once the steps that
     * need this page are done: the permission to install and the hint on microG.
     */
    fun onInstall(
        requestedApp: App? = null,
        ignoreMicroG: Boolean = false,
        accountId: String? = null
    ) {
        if (isPermittedToInstall(context, app)) {
            val shouldPromptMicroGInstall = app.requiresGMS() &&
                FlavouredUtil.promptMicroGInstall(context)

            if (shouldPromptMicroGInstall && !ignoreMicroG) {
                showExtraPane(ExtraScreen.MicroG)
            } else {
                when {
                    accountId != null -> onDownloadWith(requestedApp ?: app, accountId)

                    requestedApp != null -> onDownload(requestedApp)

                    // An update goes the way of the Updates list's, through the checks both
                    // share, which go on once this page is closed. That is why the steps above
                    // come before the check rather than after it.
                    state is AppState.Updatable -> {
                        val update = Update.fromApp(context, app)
                        if (warnTrackers) onCheckThenUpdate(update) else onUpdate(update)
                    }

                    else -> onDownload(app)
                }
                onNavigateBack()
            }
        } else {
            val requiredPermissions = setOfNotNull(
                PermissionType.INSTALL_UNKNOWN_APPS,
                if (app.fileList.requiresObbDir()) PermissionType.STORAGE_MANAGER else null,
                if (app.fileList.requiresObbDir()) PermissionType.EXTERNAL_STORAGE else null
            )
            showExtraPane(Screen.PermissionRationale(requiredPermissions = requiredPermissions))
        }
    }

    fun onUpdateClicked() {
        val newPermissions = if (warnPermissions) {
            PackageUtil.getNewPermissions(context, app.packageName, app.permissions)
        } else {
            emptyList()
        }
        if (newPermissions.isEmpty()) {
            onInstall()
        } else {
            permissionWarning = newPermissions
        }
    }

    permissionWarning?.let { permissions ->
        PermissionUpdateWarningDialog(
            permissions = permissions,
            onConfirm = {
                permissionWarning = null
                onInstall()
            },
            onDismiss = { permissionWarning = null }
        )
    }

    // The question of this page's app only; the Updates list asks all of them, also this one
    // once this page is closed
    updateQuestion?.let { (update, trackers) ->
        TrackerUpdateWarningDialog(
            trackers = trackers,
            onConfirm = { onConfirmUpdate(update) },
            onDismiss = { onDeclineUpdate(update) }
        )
    }

    storageWarning?.let { requirement ->
        InsufficientStorageDialog(
            requirement = requirement,
            onFreeUpSpace = {
                onDismissStorageWarning()
                StorageUtil.openFreeUpSpace(context)
            },
            onDismiss = onDismissStorageWarning
        )
    }

    if (showAccountPicker) {
        AccountPickerSheet(
            accounts = accounts,
            onSelect = { account ->
                showAccountPicker = false
                onInstall(accountId = account.id)
            },
            onDismiss = { showAccountPicker = false }
        )
    }

    @Composable
    fun SetupMenu() {
        AppDetailsMenu(
            isFavorite = isFavorite,
            state = state,
            canManualDownload = canAcquire,
            canUseOtherAccount = accounts.size > 1
        ) { menuItem ->
            when (menuItem) {
                MenuItem.FAVORITE -> onFavorite()

                MenuItem.MANUAL_DOWNLOAD -> {
                    showExtraPane(ExtraScreen.ManualDownload)
                }

                MenuItem.INSTALL_OTHER_ACCOUNT -> {
                    showAccountPicker = true
                }

                MenuItem.SHARE -> context.share(app.displayName, app.packageName)

                MenuItem.APP_INFO -> context.appInfo(app.packageName)

                MenuItem.ADD_TO_HOME -> {
                    ShortcutManagerUtil.requestPinShortcut(context, app.packageName)
                }

                MenuItem.PLAY_STORE -> context.openPlayStore(app.packageName)
            }
        }
    }

    @Composable
    fun SetupActions() {
        // One row of buttons for every state, only its labels and actions change. Replacing the
        // row, e.g. once an install got queued and again once it downloads, took D-pad focus off
        // the button that was just pressed, mostly to the top of the screen.
        val busy = busyLabel(state, isCheckingUpdate)
        val actions = when {
            busy != null -> ActionsState(
                primary = stringResource(busy),
                secondary = stringResource(R.string.action_cancel),
                isPrimaryEnabled = false,
                // A download that shows is what Cancel ends, as on the list's rows. Its check is
                // dropped too: one that still shows would wait for a download that never comes.
                onSecondary = if (busyLabel(state, isChecking = false) != null) {
                    {
                        onCancelCheck()
                        onCancelDownload()
                    }
                } else {
                    onCancelCheck
                }
            )

            state is AppState.Updatable -> ActionsState(
                primary = stringResource(R.string.action_update),
                secondary = stringResource(R.string.action_uninstall),
                onPrimary = ::onUpdateClicked,
                onSecondary = onUninstall
            )

            state is AppState.Installed -> {
                val canOpen = remember(app.packageName) {
                    PackageUtil.getLaunchIntent(context, app.packageName) != null
                }
                ActionsState(
                    primary = stringResource(R.string.action_open),
                    secondary = stringResource(R.string.action_uninstall),
                    onPrimary = onOpen,
                    onSecondary = onUninstall,
                    isPrimaryEnabled = canOpen
                )
            }

            else -> ActionsState(
                primary = when {
                    state is AppState.Archived -> stringResource(R.string.action_unarchive)
                    app.isFree -> stringResource(R.string.action_install)
                    else -> app.price
                },
                secondary = stringResource(R.string.title_manual_download),
                isPrimaryEnabled = canAcquire,
                isSecondaryEnabled = canAcquire,
                onPrimary = ::onInstall,
                onSecondary = { showExtraPane(ExtraScreen.ManualDownload) }
            )
        }
        Actions(
            primaryActionModifier = Modifier.focusReturnTarget(role = FocusRole.Primary),
            primaryActionDisplayName = actions.primary,
            secondaryActionDisplayName = actions.secondary,
            isPrimaryActionEnabled = actions.isPrimaryEnabled,
            isSecondaryActionEnabled = actions.isSecondaryEnabled,
            onPrimaryAction = actions.onPrimary,
            onSecondaryAction = actions.onSecondary
        )
    }

    @Composable
    fun MainPane() {
        Scaffold(
            topBar = {
                TopAppBar(
                    actions = { if (shouldShowMenuOnMainPane) SetupMenu() }
                )
            }
        ) { paddingValues ->
            val listState = rememberLazyListState()
            Box(
                // Towards the list they were opened from, the content leads back to that list.
                // Focus search would otherwise stop at the nearer back button above it.
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .focusProperties {
                        onExit = {
                            if (requestedFocusDirection == towardsList) {
                                listFocusRequester?.requestFocus()
                            }
                        }
                    }
                    .focusGroup()
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(
                        dimensionResource(R.dimen.spacing_medium)
                    ),
                    state = listState
                ) {
                    item {
                        Details(
                            app = app,
                            state = state,
                            onNavigateToDetailsDevProfile = { showExtraPane(Screen.DevProfile(it)) }
                        )
                    }

                    item {
                        SetupActions()
                    }

                    item {
                        Tags(app = app)
                    }

                    item {
                        PlayListing(
                            app = app,
                            categoryIconUrl = categoryIconUrl,
                            isTopChartLoading = isTopChartLoading,
                            onCategoryClick = { onNavigateTo(Destination.CategoryBrowse(it)) },
                            onTopChartClick = ::onTopChartClick,
                            onBrowse = { title, browseUrl ->
                                onNavigateTo(Destination.ExpandedStreamBrowse(title, browseUrl))
                            }
                        )
                    }

                    item {
                        Changelog(changelog = app.changes)
                    }

                    item {
                        SectionHeader(
                            title = stringResource(R.string.details_more_about_app),
                            subtitle = app.shortDescription,
                            onClick = { showExtraPane(ExtraScreen.More) }
                        )
                    }

                    item {
                        Screenshots(
                            screenshots = app.screenshots,
                            onNavigateToScreenshot = { showExtraPane(ExtraScreen.Screenshot(it)) }
                        )
                    }

                    item {
                        RatingAndReviews(
                            rating = app.rating,
                            featuredReviews = featuredReviews,
                            onNavigateToDetailsReview = { showExtraPane(ExtraScreen.Review) }
                        )
                    }

                    item {
                        // Reviews can only be submitted by personal accounts for installed apps.
                        if (!isAnonymous && app.isInstalled) {
                            UserReview(
                                review = userReview,
                                onSubmit = onSubmitReview,
                                onDelete = onDeleteReview
                            )
                        }
                    }

                    item {
                        if (!isAnonymous && app.testingProgram?.isAvailable == true) {
                            Testing(
                                isSubscribed = testingProgramSubscribed
                                    ?: app.testingProgram!!.isSubscribed,
                                isUpdating = testingProgramUpdating,
                                onTestingSubscriptionChange = onTestingSubscriptionChange
                            )
                        }
                    }

                    item {
                        Compatibility(needsGms = app.requiresGMS(), plexusScores = plexusScores)
                    }

                    item {
                        SectionHeader(
                            title = stringResource(R.string.details_permission),
                            subtitle = if (app.permissions.isNotEmpty()) {
                                stringResource(R.string.permissions_requested, app.permissions.size)
                            } else {
                                stringResource(R.string.details_no_permission)
                            },
                            onClick = if (app.permissions.isNotEmpty()) {
                                { showExtraPane(ExtraScreen.Permission) }
                            } else {
                                null
                            }
                        )
                    }

                    item {
                        if (dataSafetyReport != null) {
                            DataSafety(
                                report = dataSafetyReport,
                                privacyPolicyUrl = app.privacyPolicyUrl
                            )
                        }
                    }

                    item {
                        Privacy(
                            report = exodusReport,
                            onNavigateToDetailsExodus = if (exodusReport != null &&
                                exodusReport.id != -1
                            ) {
                                { showExtraPane(ExtraScreen.Exodus) }
                            } else {
                                null
                            }
                        )
                    }

                    item {
                        DeveloperDetails(
                            address = app.developerAddress,
                            website = app.developerWebsite,
                            email = app.developerEmail
                        )
                    }

                    if (shouldShowMenuOnMainPane) {
                        suggestionClusterItems(
                            suggestionsBundle = suggestionsBundle,
                            rowFocus = suggestionRowFocus,
                            onAppClick = { onNavigateTo(Destination.AppDetails(it.packageName)) },
                            onClusterScrolled = onLoadMoreCluster
                        )
                    }
                }
                ScrollHint(
                    listState = listState,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }
    }

    @Composable
    fun SupportingPane() {
        Scaffold(
            topBar = {
                TopAppBar(
                    showNavigationIcon = false,
                    actions = { if (!shouldShowMenuOnMainPane) SetupMenu() }
                )
            }
        ) { paddingValues ->
            val hasContent = suggestionsBundle == null || suggestionsBundle.hasClusters()
            if (hasContent) {
                StreamCarousel(
                    modifier = Modifier.padding(paddingValues),
                    streamBundle = suggestionsBundle,
                    filterSingleAppClusters = false,
                    onAppClick = { onNavigateTo(Destination.AppDetails(it.packageName)) },
                    onClusterScrolled = onLoadMoreCluster
                )
            }
        }
    }

    @Composable
    fun ExtraPane(screen: NavKey) = when (screen) {
        is ExtraScreen.Review -> ReviewScreen(
            packageName = app.packageName
        )

        is ExtraScreen.Exodus -> ExodusScreen(
            packageName = app.packageName
        )

        is ExtraScreen.More -> MoreScreen(
            packageName = app.packageName,
            onNavigateTo = onNavigateTo
        )

        is ExtraScreen.Permission -> PermissionScreen(
            packageName = app.packageName
        )

        is ExtraScreen.Screenshot -> ScreenshotScreen(
            packageName = app.packageName,
            index = screen.index
        )

        is ExtraScreen.ManualDownload -> ManualDownloadScreen(
            packageName = app.packageName,
            onRequestInstall = { requestedApp -> onInstall(requestedApp) }
        )

        is ExtraScreen.MicroG -> MicroGScreen(
            packageName = app.packageName,
            onProceed = { onInstall(ignoreMicroG = true) }
        )

        // Play gives a developer id only to developers with a developer page; the rest are
        // reached through a pub: search on their name
        is Screen.DevProfile -> if (app.developerId.isNotBlank()) {
            DevProfileScreen(
                developerId = app.developerId,
                onNavigateTo = onNavigateTo,
                fallbackTitle = app.developerName
            )
        } else {
            DevProfileScreen(
                publisherId = app.developerName,
                onNavigateTo = onNavigateTo
            )
        }

        is Screen.PermissionRationale -> PermissionRationaleScreen(
            requiredPermissions = screen.requiredPermissions,
            onPermissionCallback = { type ->
                val isStoragePermission = type == PermissionType.EXTERNAL_STORAGE ||
                    type == PermissionType.STORAGE_MANAGER
                if (isStoragePermission && isGranted(context, type)) {
                    showRestartDialog = true
                } else {
                    onInstall()
                }
            }
        )

        else -> {}
    }

    // A pane opened from the details, e.g. manual download, is an area of its own: once it
    // closes with focus in it, focus returns to where it came from into the pane, e.g. the menu
    // button (see FocusReturn)
    val focusReturn = LocalFocusReturn.current
    val focusArea = LocalFocusArea.current

    NavigableSupportingPaneScaffold(
        navigator = scaffoldNavigator,
        // The scaffold moves focus into the pane it navigates to, by default onto the pane's
        // first element, the back button: when the details show and when a pane beside them
        // closes. Take it where focus enters the details instead (see FocusArea).
        mainPane = {
            AnimatedPane(
                modifier = Modifier.focusProperties {
                    onEnter = {
                        if (requestedFocusDirection == FocusDirection.Enter) {
                            focusReturn?.enter(this, focusArea)
                        }
                    }
                }
            ) { MainPane() }
        },
        supportingPane = { AnimatedPane { SupportingPane() } },
        extraPane = {
            scaffoldNavigator.currentDestination?.contentKey?.let { screen ->
                AnimatedPane { FocusArea(key = screen) { ExtraPane(screen) } }
            }
        }
    )
}

/**
 * Renders the suggestion stream as cluster rows inside the parent [LazyColumn].
 * Shows a shimmer placeholder while the bundle is still loading (`null`).
 */
private fun LazyListScope.suggestionClusterItems(
    suggestionsBundle: StreamBundle?,
    rowFocus: RowFocusAnchor,
    onAppClick: (App) -> Unit,
    onClusterScrolled: (StreamCluster) -> Unit
) {
    if (suggestionsBundle == null) {
        item(key = "suggestions-shimmer") { ShimmerCarouselSection() }
        return
    }

    val clusters = suggestionsBundle.clusters.distinctBy { it.id }.filter {
        it.title.isNotBlank() && it.apps.isNotEmpty()
    }

    clusters.forEach { cluster ->
        item(key = "cluster-header-${cluster.id}") {
            SectionHeader(title = cluster.title)
        }
        item(key = "cluster-row-${cluster.id}") {
            ClusterRow(
                cluster = cluster,
                rowFocus = rowFocus,
                onAppClick = onAppClick,
                onClusterScrolled = onClusterScrolled
            )
        }
    }
}

@PreviewWrapper(ThemePreviewProvider::class)
@PreviewScreenSizes
@Composable
private fun AppDetailsScreenPreview(@PreviewParameter(AppPreviewProvider::class) app: App) {
    ScreenContentApp(
        app = app,
        isAnonymous = false,
        canDownload = true,
        suggestionsBundle = StreamBundle(
            id = "suggestions",
            clusters = listOf(
                StreamCluster(
                    id = "1",
                    title = "Similar apps",
                    apps = List(8) { app.copy(id = it) }
                ),
                StreamCluster(
                    id = "2",
                    title = "More by ${app.developerName}",
                    apps = List(5) { app.copy(id = 100 + it) }
                )
            )
        )
    )
}

@PreviewWrapper(ThemePreviewProvider::class)
@Preview
@Composable
private fun AppDetailsScreenPreviewLoading() {
    ScreenContentLoading()
}

@PreviewWrapper(ThemePreviewProvider::class)
@Preview
@Composable
private fun AppDetailsScreenPreviewError() {
    ScreenContentError()
}
