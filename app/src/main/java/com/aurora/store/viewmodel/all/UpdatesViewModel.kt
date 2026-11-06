/*
 * SPDX-FileCopyrightText: 2021 Aurora OSS
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.viewmodel.all

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aurora.extensions.observeAsStateFlow
import com.aurora.store.AuroraApp
import com.aurora.store.data.event.InstallerEvent
import com.aurora.store.data.helper.DownloadHelper
import com.aurora.store.data.helper.UpdateHelper
import com.aurora.store.data.room.update.Update
import com.aurora.store.util.ManifestUtil
import com.aurora.store.util.PackageUtil
import com.aurora.store.util.Preferences
import com.aurora.store.util.Preferences.PREFERENCE_UPDATES_LAST_CHECKED
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@HiltViewModel
class UpdatesViewModel @Inject constructor(
    val updateHelper: UpdateHelper,
    private val downloadHelper: DownloadHelper,
    private val updateStarter: UpdateStarter,
    @ApplicationContext private val context: Context
) : ViewModel() {

    var updateAllEnqueued: Boolean = false

    val storageWarning get() = updateStarter.storageWarning

    val downloadsList get() = downloadHelper.downloadsList
    val failures get() = downloadHelper.failures
    val updates get() = updateHelper.updates

    /**
     * Updates Android asks about every time although Aurora installed the app, see
     * [ManifestUtil.alwaysPrompted]. The first read of a manifest takes a few milliseconds, so
     * this runs off the main thread.
     */
    val alwaysPrompted = updateHelper.updates
        .map { list -> ManifestUtil.alwaysPrompted(context, list.orEmpty().map { it.packageName }) }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())
    val ignoredUpdates get() = updateHelper.ignoredUpdates

    val fetchingUpdates = updateHelper.isCheckingUpdates

    // When the last check for updates finished, 0 before the first one
    val lastChecked = Preferences.getPrefs(context).observeAsStateFlow(
        key = PREFERENCE_UPDATES_LAST_CHECKED,
        scope = viewModelScope,
        initial = Preferences.getLong(context, PREFERENCE_UPDATES_LAST_CHECKED),
        valueProvider = { Preferences.getLong(context, PREFERENCE_UPDATES_LAST_CHECKED) }
    )

    val installing = installingPackages(
        events = AuroraApp.events.installerEvent,
        updates = updateHelper.updates,
        scope = viewModelScope,
        installedVersionCode = { PackageUtil.getInstalledVersionCode(context, it) }
    )

    /** The tracker checks before updates are downloaded, shared with app details */
    val checks get() = updateStarter.checks

    init {
        // An empty list only means "no updates" once a check has actually run
        if (Preferences.getLong(context, PREFERENCE_UPDATES_LAST_CHECKED) == 0L) fetchUpdates()
    }

    /** Checks for updates, unless a check is running already */
    fun fetchUpdates() {
        viewModelScope.launch { updateHelper.checkUpdatesUnlessRunning() }
    }

    fun unignore(packageName: String) {
        viewModelScope.launch { updateHelper.unignore(packageName) }
    }

    fun download(update: Update) = updateStarter.download(update)

    fun downloadAll(updates: List<Update>) = updateStarter.downloadAll(updates)

    fun cancelDownload(packageName: String) {
        viewModelScope.launch { downloadHelper.cancelDownload(packageName) }
    }

    fun cancelAll() {
        viewModelScope.launch { downloadHelper.cancelAll(true) }
    }

    fun installPending(packageName: String) {
        viewModelScope.launch { downloadHelper.installPending(packageName) }
    }

    fun installAllPending(packageNames: List<String>) {
        downloadHelper.installAllPending(packageNames)
    }
}

/**
 * The packages whose update is being installed, after the installer's [events]. An installed
 * update leaves the [updates] list a moment later, once it is gone from the database. Until then
 * it keeps showing as installing, at most for [leavesListTimeoutMillis]; before, its stored
 * status showed for that moment: "Waiting for confirmation" with an "Install" button. An installed
 * version older than the listed one, see [installedVersionCode], keeps the row and ends at once.
 */
internal fun installingPackages(
    events: Flow<InstallerEvent>,
    updates: Flow<List<Update>?>,
    scope: CoroutineScope,
    leavesListTimeoutMillis: Long = LEAVES_LIST_TIMEOUT_MILLIS,
    installedVersionCode: (String) -> Long
): StateFlow<Set<String>> {
    val installing = MutableStateFlow<Set<String>>(emptySet())
    events.onEach { event ->
        when (event) {
            is InstallerEvent.Installing -> installing.update { it + event.packageName }

            is InstallerEvent.PendingUserAction,
            is InstallerEvent.Failed -> installing.update { it - event.packageName }

            is InstallerEvent.Installed -> scope.launch {
                withTimeoutOrNull(leavesListTimeoutMillis) {
                    updates.first { list ->
                        val listed = list.orEmpty().find { it.packageName == event.packageName }
                        // A version older than the listed update keeps the row, as an update
                        listed == null ||
                            listed.versionCode > installedVersionCode(event.packageName)
                    }
                }
                installing.update { it - event.packageName }
            }

            else -> {}
        }
    }.launchIn(scope)
    return installing.asStateFlow()
}

private const val LEAVES_LIST_TIMEOUT_MILLIS = 5_000L
