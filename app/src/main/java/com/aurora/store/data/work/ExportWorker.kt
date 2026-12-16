/*
 * SPDX-FileCopyrightText: 2026 Aurora OSS
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.work

import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.aurora.extensions.isNAndAbove
import com.aurora.extensions.isQAndAbove
import com.aurora.store.data.room.download.Download
import com.aurora.store.data.room.download.DownloadDao
import com.aurora.store.util.NotificationUtil
import com.aurora.store.util.PathUtil
import com.aurora.store.util.createInDownloads
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.io.File

/**
 * An expedited worker to export downloaded apps to a user-chosen URI as a zip bundle, or to the
 * Download folder in the form [saveFormatOf] picks.
 */
@HiltWorker
class ExportWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted workerParams: WorkerParameters,
    private val downloadDao: DownloadDao
) : CoroutineWorker(context, workerParams) {

    companion object {
        private const val TAG = "ExportWorker"

        private const val URI = "URI"
        private const val PACKAGE_NAME = "PACKAGE_NAME"
        private const val VERSION_CODE = "VERSION_CODE"
        private const val DISPLAY_NAME = "DISPLAY_NAME"
        private const val FORMAT = "FORMAT"

        private const val NOTIFICATION_ID = 500
        private const val NOTIFICATION_ID_FGS = 501

        /**
         * Stores the files of [download] in the public Download folder as
         * `<packageName>-<versionCode>`: a single APK as it is, split APKs and expansion files
         * as an XAPK, and an app with shared libraries as a zip of everything, see [SaveFormat].
         * @return false when no file could be created there, e.g. before Android 10 without the
         *   storage permission
         */
        fun saveToDownloads(context: Context, download: Download): Boolean {
            val format = saveFormatOf(download)
            val uri = context.createInDownloads(savedFileName(download), format.mimeType)
                ?: return false
            exportDownloadedApp(context, download, uri, format)
            return true
        }

        /**
         * Exports the given download to the URI
         * @param download Download to export
         * @param format How to write it: a zip of all its files, unless saved by [saveToDownloads]
         * @see [ExportWorker]
         */
        internal fun exportDownloadedApp(
            context: Context,
            download: Download,
            uri: Uri,
            format: SaveFormat = SaveFormat.ZIP
        ) {
            val inputData = Data.Builder()
                .putString(URI, uri.toString())
                .putString(DISPLAY_NAME, download.displayName)
                .putString(PACKAGE_NAME, download.packageName)
                .putLong(VERSION_CODE, download.versionCode)
                .putString(FORMAT, format.name)
                .build()

            val oneTimeWorkRequest = OneTimeWorkRequestBuilder<ExportWorker>()
                .setInputData(inputData)
                .setExpedited(OutOfQuotaPolicy.DROP_WORK_REQUEST)
                .build()

            Log.i(TAG, "Exporting download for ${download.packageName}/${download.versionCode}")
            // Keep any in-progress export for the same app so re-tapping does not queue duplicates
            WorkManager.getInstance(context).enqueueUniqueWork(
                "$TAG/${download.packageName}",
                ExistingWorkPolicy.KEEP,
                oneTimeWorkRequest
            )
        }
    }

    private lateinit var notificationManager: NotificationManager

    override suspend fun doWork(): Result {
        val uri = inputData.getString(URI)!!.toUri()
        val packageName = inputData.getString(PACKAGE_NAME)
        val displayName = inputData.getString(DISPLAY_NAME)
        val versionCode = inputData.getLong(VERSION_CODE, -1)
        val format = SaveFormat.entries.find { it.name == inputData.getString(FORMAT) }
            ?: SaveFormat.ZIP

        notificationManager = context.getSystemService<NotificationManager>()!!

        if (packageName.isNullOrEmpty() || versionCode == -1L) {
            Log.e(TAG, "Input data is corrupt, bailing out!")
            return fail(displayName ?: String(), uri, format)
        }

        try {
            val download = downloadDao.getDownload(packageName)

            // The download row is keyed by package name only, so guard against it having
            // been replaced by a manual download of a different version between enqueue and
            // execution; the old version's file list is no longer available to export.
            if (download.versionCode != versionCode) {
                Log.e(TAG, "Download for $packageName is no longer version $versionCode, bailing!")
                return fail(displayName ?: packageName, uri, format)
            }

            val name = displayName ?: packageName
            val isWritten = when (format) {
                SaveFormat.ZIP -> writeZip(name, download, uri)
                SaveFormat.APK -> writeApk(download, uri)
                SaveFormat.XAPK -> writeXapk(name, download, uri)
            }
            if (!isWritten) return fail(name, uri, format)
            notifyStatus(name, uri, format)
        } catch (exception: Exception) {
            Log.e(TAG, "Failed to export $packageName", exception)
            return fail(displayName ?: packageName, uri, format)
        }

        return Result.success()
    }

    override suspend fun getForegroundInfo(): ForegroundInfo =
        exportForegroundInfo(inputData.getString(DISPLAY_NAME))

    private fun exportForegroundInfo(displayName: String?, progress: Int = -1): ForegroundInfo {
        val notification = NotificationUtil.getExportNotification(context, displayName, progress)
        return if (isQAndAbove) {
            ForegroundInfo(NOTIFICATION_ID_FGS, notification, FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID_FGS, notification)
        }
    }

    /**
     * Deletes the partially written (or empty) export document and notifies failure, so a
     * failed export does not leave a corrupt file behind at the user-chosen location.
     */
    private fun fail(packageName: String, uri: Uri, format: SaveFormat): Result {
        runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
            .onFailure { Log.w(TAG, "Failed to delete incomplete export at $uri", it) }
        notifyStatus(packageName, uri, format, false)
        return Result.failure()
    }

    private fun notifyStatus(
        packageName: String,
        uri: Uri,
        format: SaveFormat,
        success: Boolean = true
    ) {
        notificationManager.notify(
            NOTIFICATION_ID,
            NotificationUtil.getExportStatusNotification(
                context,
                packageName,
                uri,
                success,
                format.mimeType
            )
        )
    }

    /**
     * Updates the ongoing foreground notification to reflect export [progress] (0-100).
     */
    private suspend fun notifyProgress(displayName: String, progress: Int) {
        setForeground(exportForegroundInfo(displayName, progress))
    }

    private fun openOutput(uri: Uri) = context.contentResolver.openOutputStream(uri)!!

    /**
     * All files of [download], shared libraries and OBB/patch files included, in a zip that
     * keeps each file's layout, see [PathUtil.getExportableFiles]
     */
    private suspend fun writeZip(displayName: String, download: Download, uri: Uri): Boolean {
        val entries = PathUtil.getExportableFiles(context, download)
        if (entries.isEmpty()) {
            // Nothing on disk to bundle, e.g. files were auto-deleted after install
            Log.e(TAG, "No files to export for ${download.packageName}, was it auto-deleted?")
            return false
        }
        openOutput(uri).use { output ->
            writeBundle(output, entries) { notifyProgress(displayName, it) }
        }
        return true
    }

    /** The app's own files on disk, each with the file of Play's list it is */
    private fun downloadedFiles(download: Download) = download.fileList
        .map { it to PathUtil.getLocalFile(context, it, download) }
        .filter { (_, file) -> file.exists() }

    /** The only APK of [download], copied as it is */
    private fun writeApk(download: Download, uri: Uri): Boolean {
        val apk = downloadedFiles(download).singleOrNull()?.second ?: return false
        openOutput(uri).use { output -> apk.inputStream().use { it.copyTo(output) } }
        return true
    }

    /** Base and split APKs and expansion files of [download] as an XAPK, see [xapkManifest] */
    private suspend fun writeXapk(displayName: String, download: Download, uri: Uri): Boolean {
        val entries = xapkEntries(download.packageName, downloadedFiles(download))
        val base = entries["${download.packageName}.apk"] ?: return false
        val manifest = xapkManifest(xapkInfo(download, base), entries) ?: return false
        openOutput(uri).use { output ->
            writeBundle(output, entries, manifest) { notifyProgress(displayName, it) }
        }
        return true
    }

    /** Name and version code from [download], the rest from its [base] APK where it can be read */
    private fun xapkInfo(download: Download, base: File): XapkInfo {
        @Suppress("DEPRECATION")
        val archive = runCatching {
            context.packageManager.getPackageArchiveInfo(base.absolutePath, 0)
        }.getOrNull()
        val appInfo = archive?.applicationInfo
        return XapkInfo(
            packageName = download.packageName,
            name = download.displayName,
            versionCode = download.versionCode,
            versionName = archive?.versionName,
            // ApplicationInfo has it from Android 7 on
            minSdk = appInfo?.takeIf { isNAndAbove }?.minSdkVersion,
            targetSdk = appInfo?.targetSdkVersion ?: download.targetSdk.takeIf { it > 1 }
        )
    }
}
