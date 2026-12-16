/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.util

import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DocumentContractsTest {

    private val placeholder = handler(
        "com.android.tv.frameworkpackagestubs",
        "com.android.tv.frameworkpackagestubs.Stubs\$DocumentsStub"
    )
    private val fileManager = handler("com.example.files", "com.example.files.PickActivity")
    private val otherFileManager = handler("com.example.other", "com.example.other.MainActivity")

    @Test
    fun leavesTheSystemPickerAlone() {
        val intent = request()
        val systemPicker = handler(
            "com.android.documentsui",
            "com.android.documentsui.picker.PickActivity"
        )

        val result = intent.pastPickerStub(listOf(systemPicker, fileManager))

        assertThat(result).isSameInstanceAs(intent)
        assertThat(result?.component).isNull()
    }

    @Test
    fun givesNothingWhenOnlyThePlaceholderOrNoAppHandlesIt() {
        assertThat(request().pastPickerStub(listOf(placeholder))).isNull()
        assertThat(request().pastPickerStub(emptyList())).isNull()
    }

    @Test
    fun aimsAtTheOnlyFileManagerPastThePlaceholder() {
        val result = request().pastPickerStub(listOf(placeholder, fileManager))

        assertThat(result?.action).isEqualTo(Intent.ACTION_CREATE_DOCUMENT)
        assertThat(result?.component).isEqualTo(fileManager.component())
    }

    @Test
    @Suppress("DEPRECATION")
    fun offersSeveralFileManagersWithoutThePlaceholder() {
        val result = request().pastPickerStub(listOf(placeholder, fileManager, otherFileManager))

        assertThat(result?.action).isEqualTo(Intent.ACTION_CHOOSER)
        assertThat(result?.getParcelableArrayExtra(Intent.EXTRA_EXCLUDE_COMPONENTS)?.toList())
            .containsExactly(placeholder.component())
        val target = result?.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        assertThat(target?.action).isEqualTo(Intent.ACTION_CREATE_DOCUMENT)
        assertThat(target?.component).isNull()
    }

    @Test
    fun createsAFileInTheDownloadFolder() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        val name = "aurora-test-${System.nanoTime()}.json"

        val uri = context.createInDownloads(name, "application/json")

        assertThat(uri).isNotNull()
        try {
            resolver.openOutputStream(uri!!)!!.use { it.write("[]".toByteArray()) }
            assertThat(resolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() })
                .isEqualTo("[]")
            val columns = arrayOf(
                MediaStore.Downloads.DISPLAY_NAME,
                MediaStore.Downloads.RELATIVE_PATH
            )
            resolver.query(uri, columns, null, null, null)!!.use {
                assertThat(it.moveToFirst()).isTrue()
                assertThat(it.getString(0)).isEqualTo(name)
                assertThat(it.getString(1)).isEqualTo("${Environment.DIRECTORY_DOWNLOADS}/")
            }
        } finally {
            uri?.let { resolver.delete(it, null, null) }
        }
    }

    @Test
    fun savesToTheDownloadFolderOnlyIfNoAppCanSave() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        val canSave = context.packageManager
            .queryIntentActivities(request(), PackageManager.MATCH_DEFAULT_ONLY)
            .any { it.activityInfo.packageName != placeholder.activityInfo.packageName }

        val uri = CreateDocumentContract("application/json")
            .getSynchronousResult(context, "aurora-test-${System.nanoTime()}.json")
            ?.value

        try {
            if (canSave) {
                assertThat(uri).isNull()
            } else {
                assertThat(uri?.authority).isEqualTo(MediaStore.AUTHORITY)
            }
        } finally {
            uri?.let { resolver.delete(it, null, null) }
        }
    }

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val resolver get() = context.contentResolver

    private fun request() = Intent(Intent.ACTION_CREATE_DOCUMENT)
        .addCategory(Intent.CATEGORY_OPENABLE)
        .setType("application/json")

    private fun handler(packageName: String, name: String) = ResolveInfo().apply {
        activityInfo = ActivityInfo().also {
            it.packageName = packageName
            it.name = name
        }
    }

    private fun ResolveInfo.component() = ComponentName(activityInfo.packageName, activityInfo.name)
}
