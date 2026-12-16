/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.util

import android.Manifest
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.aurora.extensions.toast
import com.aurora.store.R
import java.io.File

/**
 * Android TV has no system file picker. In its place, `TvFrameworkPackageStubs` answers
 * [Intent.ACTION_OPEN_DOCUMENT], [Intent.ACTION_CREATE_DOCUMENT] and [Intent.ACTION_GET_CONTENT]
 * with a message that no app can do this. An installed file manager is at best offered next to
 * that placeholder, and never for [Intent.ACTION_OPEN_DOCUMENT], which only the system picker
 * handles.
 *
 * These contracts aim a request past the placeholder at the installed file managers and, if
 * none of them opens documents, ask them for [Intent.ACTION_GET_CONTENT] instead. Where the
 * system picker exists, they change nothing.
 */
class OpenDocumentContract : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: Context, input: Array<String>): Intent {
        val intent = super.createIntent(context, input)
        // A single type keeps out pickers for other content, such as the photo picker,
        // which "*/*" would match
        val getContent = Intent(Intent.ACTION_GET_CONTENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(input.singleOrNull() ?: "*/*")
            .putExtra(Intent.EXTRA_MIME_TYPES, input)
        return intent.pastPickerStub(context.handlersOf(intent))
            ?: getContent.pastPickerStub(context.handlersOf(getContent))
            ?: intent
    }
}

/**
 * [ActivityResultContracts.CreateDocument] that reaches an installed file manager on Android TV,
 * see [OpenDocumentContract]. If no app can save a document there, it creates the document in
 * the Download folder instead and says so, rather than failing.
 */
class CreateDocumentContract(
    private val mimeType: String
) : ActivityResultContract<String, Uri?>() {

    private val createDocument = ActivityResultContracts.CreateDocument(mimeType)

    override fun createIntent(context: Context, input: String): Intent {
        val intent = createDocument.createIntent(context, input)
        return intent.pastPickerStub(context.handlersOf(intent)) ?: intent
    }

    override fun getSynchronousResult(context: Context, input: String): SynchronousResult<Uri?>? {
        val intent = createDocument.createIntent(context, input)
        if (intent.pastPickerStub(context.handlersOf(intent)) != null) return null

        val uri = context.createInDownloads(input, mimeType) ?: return null
        context.toast(R.string.toast_saving_to_downloads)
        return SynchronousResult(uri)
    }

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        createDocument.parseResult(resultCode, intent)
}

private const val PICKER_STUB_PACKAGE = "com.android.tv.frameworkpackagestubs"

private fun Context.handlersOf(intent: Intent): List<ResolveInfo> =
    packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)

/**
 * Returns this intent unchanged if no placeholder is among its [handlers], aimed at the only
 * other handler, or as a chooser that leaves out the placeholder if there are several. Returns
 * null if nothing but the placeholder handles it, or nothing at all.
 */
internal fun Intent.pastPickerStub(handlers: List<ResolveInfo>): Intent? {
    if (handlers.isEmpty()) return null

    val (stubs, apps) = handlers.partition {
        it.activityInfo.packageName == PICKER_STUB_PACKAGE
    }
    val stubComponents = stubs.map {
        ComponentName(it.activityInfo.packageName, it.activityInfo.name)
    }

    return when {
        stubs.isEmpty() -> this
        apps.isEmpty() -> null
        apps.size == 1 -> apps.single().activityInfo.let { setClassName(it.packageName, it.name) }
        else -> Intent.createChooser(this, null)
            .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, stubComponents.toTypedArray())
    }
}

/**
 * Creates an empty file named [name] in the public Download folder and returns its URI, or null
 * if that isn't possible. Before Android 10 this needs the storage permission.
 */
internal fun Context.createInDownloads(name: String, mimeType: String): Uri? = runCatching {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
        }
        contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
    } else if (
        ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
        PackageManager.PERMISSION_GRANTED
    ) {
        @Suppress("DEPRECATION")
        val folder = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        folder.mkdirs()
        File(folder, name).takeIf { it.createNewFile() }?.let { Uri.fromFile(it) }
    } else {
        null
    }
}.getOrNull()
