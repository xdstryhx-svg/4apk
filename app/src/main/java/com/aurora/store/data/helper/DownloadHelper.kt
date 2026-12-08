/*
 * SPDX-FileCopyrightText: 2026 Aurora OSS
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.helper

import android.content.Context
import android.util.Log
import androidx.paging.PagingSource
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkRequest
import com.aurora.extensions.TAG
import com.aurora.gplayapi.model.App
import com.aurora.store.AuroraApp
import com.aurora.store.R
import com.aurora.store.data.AccountRepository
import com.aurora.store.data.event.InstallerEvent
import com.aurora.store.data.installer.AppInstaller
import com.aurora.store.data.model.DownloadSortBy
import com.aurora.store.data.model.DownloadStatus
import com.aurora.store.data.room.download.Download
import com.aurora.store.data.room.download.DownloadDao
import com.aurora.store.data.room.suite.ExternalApk
import com.aurora.store.data.room.update.Update
import com.aurora.store.data.work.DownloadWorker
import com.aurora.store.data.work.ExportWorker
import com.aurora.store.util.NotificationUtil
import com.aurora.store.util.PackageUtil
import com.aurora.store.util.PathUtil
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Helper class to work with the [DownloadWorker].
 *
 * A singleton: it keeps state that all its users share, like the reasons of failed downloads.
 */
@Singleton
class DownloadHelper @Inject constructor(
    @ApplicationContext private val context: Context,
    private val downloadDao: DownloadDao,
    private val appInstaller: AppInstaller,
    private val accountRepository: AccountRepository
) {

    companion object {
        const val DOWNLOAD_WORKER = "DOWNLOAD_WORKER"
        const val PACKAGE_NAME = "PACKAGE_NAME"

        private const val DOWNLOAD_APP = "DOWNLOAD_APP"
        private const val DOWNLOAD_UPDATE = "DOWNLOAD_UPDATE"
        private const val VERSION_CODE = "VERSION_CODE"
    }

    // Single stable StateFlow shared across consumers. Previously a `get()` accessor that
    // returned a new StateFlow on every read, which made `collectAsStateWithLifecycle` re-
    // collect on every recomposition and briefly replay the `emptyList()` initial value —
    // causing the Updates screen's per-item button to flicker between "Update" and "Cancel"
    // on every download tick.
    val downloadsList = downloadDao.downloads()
        .stateIn(AuroraApp.scope, SharingStarted.WhileSubscribed(), emptyList())

    fun pagedDownloads(sortBy: DownloadSortBy, ascending: Boolean): PagingSource<Int, Download> {
        val column = when (sortBy) {
            DownloadSortBy.DATE_DOWNLOADED -> "downloadedAt"
            DownloadSortBy.NAME -> "displayName COLLATE NOCASE"
            DownloadSortBy.SIZE -> "size"
        }
        val direction = if (ascending) "ASC" else "DESC"
        return downloadDao.pagedDownloads(
            SimpleSQLiteQuery("SELECT * FROM download ORDER BY $column $direction, packageName")
        )
    }

    val pendingInstalls = downloadDao.pendingInstalls()
        .stateIn(AuroraApp.scope, SharingStarted.WhileSubscribed(), emptyList())

    /**
     * Reason of the last failure per package. Screens that were not showing the app when it
     * failed (e.g. the Updates list while "Update all" walks through the queue) use it to explain
     * a failed row instead of silently offering the action again. Cleared once the package is
     * queued again or installed.
     */
    private val queue = DownloadQueue()
    private val queuePositions = QueuePositions()

    /**
     * Reserves [count] consecutive places at the end of the download queue, for a list whose
     * downloads must run in its order however late each one is enqueued, see [enqueueUpdate].
     * @return the first place
     */
    fun reserveQueuePositions(count: Int): Long = queuePositions.reserve(count)

    private val _failures = MutableStateFlow<Map<String, String>>(emptyMap())
    val failures = _failures.asStateFlow()

    private fun recordFailure(packageName: String, error: String?) {
        val reason = error?.takeIf { it.isNotBlank() }
            ?: context.getString(R.string.download_failed)
        _failures.update { it + (packageName to reason) }
    }

    private fun clearFailure(packageName: String) {
        if (packageName in _failures.value) _failures.update { it - packageName }
    }

    /**
     * One-shot read of the current download record for [packageName], if any.
     */
    suspend fun getDownload(packageName: String): Download? =
        runCatching { downloadDao.getDownload(packageName) }.getOrNull()

    /**
     * Whether [enqueue] would actually fetch files for [packageName] at [versionCode], rather
     * than install what an earlier download already left on disk.
     */
    suspend fun needsDownload(packageName: String, versionCode: Long): Boolean {
        val existing = getDownload(packageName)
        return existing == null ||
            existing.versionCode != versionCode ||
            !existing.canInstall(context)
    }

    /**
     * Removes failed download from the queue and starts observing for newly enqueued apps.
     */
    fun init() {
        // Listen before anything else: an install that finished while Aurora was not running
        // starts the app for its result, and the event bus keeps no history for late listeners
        observeInstalls()
        AuroraApp.scope.launch {
            val downloads = downloadDao.downloads().firstOrNull() ?: emptyList()
            cancelFailedDownloads(downloads)
            finalizeStaleSelfUpdate(downloads)
            settleFinishedInstalls(downloads)
            recoverStalledInstalls(downloads)
        }.invokeOnCompletion {
            observeDownloads()
        }
    }

    /**
     * Marks downloads as installed whose exact version is installed already. Their installer
     * result never reached a running Aurora, so they would otherwise keep waiting for a
     * confirmation nobody needs to give, and installing them again would download the app
     * anew once their files are gone.
     */
    private suspend fun settleFinishedInstalls(downloads: List<Download>) {
        downloads.filter {
            it.packageName != context.packageName &&
                it.status in setOf(
                    DownloadStatus.COMPLETED,
                    DownloadStatus.AWAITING_INSTALL,
                    DownloadStatus.INSTALLING
                ) &&
                PackageUtil.getInstalledVersionCode(context, it.packageName) == it.versionCode
        }.forEach {
            Log.i(TAG, "${it.packageName} was installed while Aurora was away")
            downloadDao.updateStatus(it.packageName, DownloadStatus.INSTALLED)
            WorkManager.getInstance(context)
                .cancelAllWorkByTag("$PACKAGE_NAME:${it.packageName}")
        }
    }

    private suspend fun recoverStalledInstalls(downloads: List<Download>) {
        downloads.filter {
            it.packageName != context.packageName &&
                it.isStalledInstall(
                    hasFiles = it.hasDownloadedFiles(context),
                    isInstalledAtVersion = PackageUtil.isInstalled(
                        context,
                        it.packageName,
                        it.versionCode
                    )
                )
        }.forEach {
            Log.i(TAG, "Recovering stalled install for ${it.packageName}")
            downloadDao.updateStatus(it.packageName, DownloadStatus.AWAITING_INSTALL)
            WorkManager.getInstance(context)
                .cancelAllWorkByTag("$PACKAGE_NAME:${it.packageName}")
        }
    }

    /**
     * Finalizes a self-update download left dangling in [DownloadStatus.INSTALLING]. Replacing
     * the app's own APK kills the process before the installer's "installed" event can advance
     * the row, so on the next launch it would otherwise show as installing forever. Reaching
     * INSTALLING means the install was already committed, so mark it installed; if it actually
     * failed, the periodic update check re-offers and re-enqueues it.
     *
     * The worker is cancelled too: it never got to return a result either, so WorkManager would
     * keep re-running it on every launch, re-installing the app over itself each time.
     */
    private suspend fun finalizeStaleSelfUpdate(downloads: List<Download>) {
        downloads.firstOrNull {
            it.packageName == context.packageName && it.status == DownloadStatus.INSTALLING
        }?.let {
            Log.i(TAG, "Finalizing stale self-update install for ${it.packageName}")
            downloadDao.updateStatus(it.packageName, DownloadStatus.INSTALLED)
            WorkManager.getInstance(context)
                .cancelAllWorkByTag("$PACKAGE_NAME:${it.packageName}")
        }
    }

    /**
     * Advances a download row through the installer phase so its history reflects whether the
     * app actually installed, not just that the bytes finished downloading:
     * - [InstallerEvent.Installing] moves a [DownloadStatus.COMPLETED] row to
     *   [DownloadStatus.INSTALLING];
     * - [InstallerEvent.Installed] marks it [DownloadStatus.INSTALLED] (kept so the user can
     *   still export the APK);
     * - [InstallerEvent.Failed] reverts an in-progress install to
     *   [DownloadStatus.AWAITING_INSTALL] so the downloaded files can be re-installed without
     *   re-downloading.
     */
    private fun observeInstalls() = AuroraApp.scope.launch(start = CoroutineStart.UNDISPATCHED) {
        AuroraApp.events.installerEvent.collect { event ->
            when (event) {
                // A declined install prompt is the user's choice, not a failure to explain
                is InstallerEvent.Failed -> if (!event.cancelled) {
                    recordFailure(event.packageName, event.error)
                }

                is InstallerEvent.Installed -> clearFailure(event.packageName)

                else -> {}
            }

            val existing = getDownload(event.packageName) ?: return@collect
            when (event) {
                is InstallerEvent.Installing -> if (existing.status == DownloadStatus.COMPLETED) {
                    downloadDao.updateStatus(event.packageName, DownloadStatus.INSTALLING)
                }

                is InstallerEvent.Installed -> if (existing.status != DownloadStatus.INSTALLED) {
                    downloadDao.updateStatus(event.packageName, DownloadStatus.INSTALLED)
                }

                is InstallerEvent.Failed -> if (
                    existing.status in setOf(
                        DownloadStatus.INSTALLING,
                        DownloadStatus.AWAITING_INSTALL
                    )
                ) {
                    downloadDao.updateStatus(
                        event.packageName,
                        if (existing.hasDownloadedFiles(context)) {
                            DownloadStatus.AWAITING_INSTALL
                        } else {
                            DownloadStatus.COMPLETED
                        }
                    )
                }

                else -> {}
            }
        }
    }

    private fun observeDownloads() {
        downloadDao.downloads().onEach { list ->
            try {
                // Serialize downloads: only start the next queued item once nothing else is
                // actively purchasing/downloading/verifying, in the order they were enqueued
                queue.next(list)?.let { queuedDownload ->
                    Log.i(TAG, "Enqueued download worker for ${queuedDownload.packageName}")
                    trigger(queuedDownload)
                }
            } catch (exception: Exception) {
                Log.e(TAG, "Failed to enqueue download worker", exception)
            }
        }.launchIn(AuroraApp.scope)
    }

    /**
     * Enqueues an app for download & install
     * @param app [App] to download
     */
    suspend fun enqueueApp(app: App) {
        enqueue(Download.fromApp(app))
    }

    /**
     * Enqueues an app for download only: its files are stored in the Download folder, as an
     * export does, and nothing is installed.
     * @param app [App] to download, at the version to save
     */
    suspend fun enqueueSaveApk(app: App) {
        enqueue(Download.fromApp(app, saveOnly = true))
    }

    /**
     * Enqueues an app for download using a chosen account. Binding to the default clears any
     * existing binding; a non-default account is persisted so future updates use it.
     */
    suspend fun enqueueApp(app: App, accountId: String) {
        accountRepository.bindApp(app.packageName, accountId)
        enqueueApp(app)
    }

    /**
     * Enqueues an update for download & install
     * @param update [Update] to download
     * @param queuePosition Its place in the queue, reserved with [reserveQueuePositions], or
     *   null for the end of the queue
     */
    suspend fun enqueueUpdate(update: Update, queuePosition: Long? = null) {
        enqueue(Download.fromUpdate(update), queuePosition)
    }

    /**
     * Enqueues an update using a chosen account. Binding to the default clears any existing
     * binding; a non-default account is persisted so this and future updates use it.
     */
    suspend fun enqueueUpdate(update: Update, accountId: String) {
        accountRepository.bindApp(update.packageName, accountId)
        enqueueUpdate(update)
    }

    /**
     * Enqueues ExternalApk for download & install
     * @param externalApk [ExternalApk] to download
     */
    suspend fun enqueueStandalone(externalApk: ExternalApk) {
        enqueue(Download.fromExternalApk(externalApk))
    }

    /**
     * Inserts a new download row, but only when a (re)download is actually needed. For an
     * existing record of the same version this:
     * - **installs without re-downloading** if the files are already downloaded & verified
     *   (e.g. the user missed the system install prompt, or the periodic update check runs
     *   again before a pending install completed); or
     * - **skips** entirely if the download is still active (queued/purchasing/downloading/
     *   verifying), so the periodic [UpdateWorker] and repeated user taps can't reset it back
     *   to [DownloadStatus.QUEUED] and re-download it.
     *
     * A genuinely newer version, or a previously failed/cancelled download whose files are
     * gone, falls through and is (re)enqueued. A download only to be saved stores the files
     * already downloaded instead of installing them, see [enqueueActionFor].
     */
    private suspend fun enqueue(download: Download, queuePosition: Long? = null) {
        clearFailure(download.packageName)
        val existing = getDownload(download.packageName)
        val canInstallExisting = existing?.canInstall(context) == true
        when (enqueueActionFor(existing, download, canInstallExisting)) {
            EnqueueAction.INSTALL_EXISTING -> {
                Log.i(TAG, "${download.packageName} already downloaded, installing directly")
                runCatching {
                    appInstaller.getPreferredInstaller(notifyOnFallback = true).install(existing!!)
                }.onFailure { Log.e(TAG, "Failed to install ${download.packageName}", it) }
            }

            EnqueueAction.SAVE_EXISTING -> {
                Log.i(TAG, "${download.packageName} already downloaded, saving its files")
                if (!ExportWorker.saveToDownloads(context, existing!!)) {
                    recordFailure(
                        download.packageName,
                        context.getString(R.string.download_save_failed)
                    )
                }
            }

            EnqueueAction.SKIP -> Log.i(
                TAG,
                "Skipping enqueue for ${download.packageName}; already ${existing?.status}"
            )

            EnqueueAction.INSERT -> downloadDao.insert(
                download.copy(queuePosition = queuePosition ?: queuePositions.reserve(1))
            )
        }
    }

    suspend fun installPending(packageName: String): Boolean {
        val existing = getDownload(packageName) ?: return false
        if (!existing.canInstall(context)) {
            // Auto-delete may have removed the APKs after an earlier install attempt. Nothing
            // is installable, so re-download rather than leaving the action doing nothing.
            Log.i(TAG, "Files for $packageName are gone, re-queueing download")
            retryDownload(packageName)
            return false
        }
        Log.i(TAG, "Re-triggering install for $packageName")
        clearFailure(packageName)
        NotificationUtil.clearAppNotification(context, packageName)
        return runCatching {
            appInstaller.getPreferredInstaller(notifyOnFallback = true).install(existing)
            true
        }.getOrElse {
            Log.e(TAG, "Failed to install $packageName", it)
            false
        }
    }

    private var installAllJob: Job? = null

    /**
     * Installs downloads awaiting the user's confirmation one after another: the next install is
     * only started once the previous one reported back, so the system shows a single
     * confirmation at a time. Stops at the first failure, which includes the user declining.
     */
    fun installAllPending(packageNames: List<String>) {
        installAllJob?.cancel()
        installAllJob = AuroraApp.scope.launch {
            for (packageName in packageNames) {
                val outcome = async(start = CoroutineStart.UNDISPATCHED) {
                    AuroraApp.events.installerEvent.first {
                        it.packageName == packageName &&
                            (it is InstallerEvent.Installed || it is InstallerEvent.Failed)
                    }
                }
                if (!installPending(packageName)) {
                    outcome.cancel()
                    continue
                }
                if (outcome.await() is InstallerEvent.Failed) break
            }
        }
    }

    suspend fun dismissPendingInstall(packageName: String, versionCode: Long) {
        Log.i(TAG, "Dismissing pending install for $packageName")
        runCatching { appInstaller.getPreferredInstaller().cancelInstall(packageName) }
        NotificationUtil.clearAppNotification(context, packageName)
        clearDownload(packageName, versionCode)
    }

    /**
     * Re-queues a previously failed (or otherwise inactive) download so it runs again. The
     * worker resumes from any verified files on disk, so a retry after an install failure
     * re-installs without re-downloading. No-op if the download is already active.
     * @param packageName Name of the package to retry
     */
    suspend fun retryDownload(packageName: String) {
        val existing = getDownload(packageName) ?: return
        if (existing.isActive) {
            Log.i(TAG, "Skipping retry for $packageName; already ${existing.status}")
            return
        }
        Log.i(TAG, "Retrying download for $packageName")
        clearFailure(packageName)
        // Enqueued again, so it queues up behind the downloads enqueued meanwhile
        downloadDao.requeue(packageName, queuePositions.reserve(1))
    }

    /**
     * Cancels the download for the given package
     * @param packageName Name of the package to cancel download
     */
    suspend fun cancelDownload(packageName: String) {
        Log.i(TAG, "Cancelling download for $packageName")
        WorkManager.getInstance(context).cancelAllWorkByTag("$PACKAGE_NAME:$packageName")
        // Abandon any session already staged for install so we don't leak it.
        runCatching { appInstaller.getPreferredInstaller().cancelInstall(packageName) }
        downloadDao.updateStatus(packageName, DownloadStatus.CANCELLED)
    }

    /**
     * Removes the download record from the database without deleting downloaded files.
     * @param packageName Name of the package
     */
    suspend fun removeDownload(packageName: String) {
        downloadDao.delete(packageName)
    }

    /**
     * Clears the entry & downloaded files for the given package
     * @param packageName Name of the package of the app
     * @param versionCode Version of the package
     */
    suspend fun clearDownload(packageName: String, versionCode: Long) {
        Log.i(TAG, "Clearing downloads for $packageName ($versionCode)")
        downloadDao.delete(packageName)
        PathUtil.getAppDownloadDir(context, packageName, versionCode)
            .deleteRecursively()
    }

    /**
     * Clears all the downloads and their downloaded files
     */
    suspend fun clearAllDownloads() {
        Log.i(TAG, "Clearing all downloads!")
        downloadDao.deleteAll()
        PathUtil.getDownloadDirectory(context).deleteRecursively()
        PathUtil.getOldDownloadDirectories(context).forEach { it.deleteRecursively() }
    }

    /**
     * Clears finished downloads and their downloaded files
     */
    suspend fun clearFinishedDownloads() {
        downloadDao.downloads().firstOrNull()?.filter { it.isFinished }?.forEach {
            clearDownload(it.packageName, it.versionCode)
        }
    }

    /**
     * Cancels all the ongoing and queued downloads
     * @param updatesOnly Whether to cancel only updates, defaults to false
     */
    suspend fun cancelAll(updatesOnly: Boolean = false) {
        // Cancel queued/completed downloads first to avoid triggering re-download and to give
        // the user immediate feedback for items that already finished downloading.
        //
        // INSTALLING rows are cancelled as well: the worker has long finished with them, so
        // cancelling its work does nothing, and a session whose result never arrives (e.g. a
        // confirmation prompt that could not be shown) would otherwise keep the row - and the
        // "Cancel all" action - stuck forever. Abandoning the session ends a pending
        // confirmation; an install the system is already finishing still reports back through
        // InstallerEvent.Installed. The downloaded files are kept, so updating again only
        // re-verifies them instead of downloading everything again.
        val cancellableStatuses = setOf(
            DownloadStatus.QUEUED,
            DownloadStatus.COMPLETED,
            DownloadStatus.INSTALLING
        )
        downloadDao.downloads().firstOrNull()
            ?.filter { it.status in cancellableStatuses }
            // A download only saved is done once COMPLETED, nothing left to cancel
            ?.filterNot { it.status == DownloadStatus.COMPLETED && !it.installsWhenDownloaded }
            ?.filter { if (updatesOnly) it.isInstalled else true }
            ?.forEach {
                if (it.status == DownloadStatus.INSTALLING) {
                    runCatching {
                        appInstaller.getPreferredInstaller().cancelInstall(it.packageName)
                    }
                }
                downloadDao.updateStatus(it.packageName, DownloadStatus.CANCELLED)
            }

        WorkManager.getInstance(context)
            .cancelAllWorkByTag(if (updatesOnly) DOWNLOAD_UPDATE else DOWNLOAD_APP)
    }

    private suspend fun cancelFailedDownloads(downloadList: List<Download>) {
        val workManager = WorkManager.getInstance(context)

        downloadList.filter { it.isRunning }.forEach {
            workManager.getWorkInfosByTagFlow("$PACKAGE_NAME:${it.packageName}").firstOrNull()
                ?.all { workInfo -> workInfo.state.isFinished }
                ?.run { downloadDao.updateStatus(it.packageName, DownloadStatus.FAILED) }
        }
    }

    private fun trigger(download: Download) {
        val inputData = Data.Builder()
            .putString(PACKAGE_NAME, download.packageName)
            .build()

        // Require connectivity so the worker doesn't spin up (or keep running) without a
        // network, and back off exponentially so transient failures resume cleanly once the
        // connection returns instead of hammering the server.
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val work = OneTimeWorkRequestBuilder<DownloadWorker>()
            .addTag(DOWNLOAD_WORKER)
            .addTag("$PACKAGE_NAME:${download.packageName}")
            .addTag("$VERSION_CODE:${download.versionCode}")
            .addTag(if (download.isInstalled) DOWNLOAD_UPDATE else DOWNLOAD_APP)
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                WorkRequest.MIN_BACKOFF_MILLIS,
                TimeUnit.MILLISECONDS
            )
            .setExpedited(OutOfQuotaPolicy.DROP_WORK_REQUEST)
            .setInputData(inputData)
            .build()

        // Ensure all app downloads are unique to preserve individual records
        WorkManager.getInstance(context)
            .enqueueUniqueWork(
                "$DOWNLOAD_WORKER/${download.packageName}/${download.versionCode}",
                ExistingWorkPolicy.KEEP,
                work
            )
    }
}

/** What [DownloadHelper] does with a download the user asked for */
internal enum class EnqueueAction { INSERT, INSTALL_EXISTING, SAVE_EXISTING, SKIP }

/**
 * What to do with the [request] for a download, given the [existing] record of its package. The
 * same version, already downloaded ([canInstallExisting]), is installed or saved from its files;
 * still being downloaded, it is left alone. Anything else is downloaded.
 */
internal fun enqueueActionFor(
    existing: Download?,
    request: Download,
    canInstallExisting: Boolean
): EnqueueAction {
    if (existing != null && existing.versionCode == request.versionCode) {
        if (canInstallExisting) {
            return if (request.installsWhenDownloaded) {
                EnqueueAction.INSTALL_EXISTING
            } else {
                EnqueueAction.SAVE_EXISTING
            }
        }
        if (existing.isActive) return EnqueueAction.SKIP
    }
    return EnqueueAction.INSERT
}

/**
 * Whether this download was to be installed and its install never finished, so it waits for the
 * user's confirmation again. A download that was only saved is no install.
 */
internal fun Download.isStalledInstall(hasFiles: Boolean, isInstalledAtVersion: Boolean): Boolean =
    installsWhenDownloaded &&
        status in setOf(DownloadStatus.COMPLETED, DownloadStatus.INSTALLING) &&
        hasFiles &&
        !isInstalledAtVersion
