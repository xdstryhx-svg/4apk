/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.work

import com.aurora.gplayapi.model.AppFile
import com.aurora.store.data.model.DownloadStatus
import com.aurora.store.data.room.download.Download
import com.aurora.store.data.room.download.SharedLib
import com.google.common.truth.Truth.assertThat
import java.io.File
import java.util.zip.ZipFile
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SavedApkTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val base = AppFile(name = "base.apk", type = AppFile.Type.BASE)
    private val abiSplit = AppFile(name = "config.arm64_v8a.apk", type = AppFile.Type.SPLIT)
    private val obb = AppFile(name = "main.5014.$PACKAGE.obb", type = AppFile.Type.OBB)
    private val library = SharedLib(
        packageName = "com.google.android.trichromelibrary_5014",
        versionCode = 5014,
        fileList = listOf(AppFile(name = "base.apk", type = AppFile.Type.BASE))
    )

    private fun download(files: List<AppFile>, sharedLibs: List<SharedLib> = emptyList()) =
        Download(
            packageName = PACKAGE,
            versionCode = 5014,
            offerType = 1,
            isInstalled = true,
            displayName = "Example",
            iconURL = "",
            size = 1,
            id = 0,
            status = DownloadStatus.COMPLETED,
            progress = 100,
            speed = 0,
            timeRemaining = 0,
            totalFiles = files.size,
            downloadedFiles = files.size,
            fileList = files,
            sharedLibs = sharedLibs,
            saveOnly = true
        )

    @Test
    fun aSingleApkIsSavedAsItIs() {
        val download = download(listOf(base))

        assertThat(saveFormatOf(download)).isEqualTo(SaveFormat.APK)
        assertThat(savedFileName(download)).isEqualTo("$PACKAGE-5014.apk")
    }

    @Test
    fun splitApksAreSavedAsXapk() {
        val download = download(listOf(base, abiSplit))

        assertThat(saveFormatOf(download)).isEqualTo(SaveFormat.XAPK)
        assertThat(savedFileName(download)).isEqualTo("$PACKAGE-5014.xapk")
    }

    @Test
    fun anApkWithAnExpansionFileIsSavedAsXapk() {
        val download = download(listOf(base, obb))

        assertThat(saveFormatOf(download)).isEqualTo(SaveFormat.XAPK)
        assertThat(savedFileName(download)).isEqualTo("$PACKAGE-5014.xapk")
    }

    @Test
    fun anAppWithSharedLibrariesStaysAZip() {
        // A library is an app of its own; XAPK readers take every APK inside for one app
        val download = download(listOf(base), sharedLibs = listOf(library))

        assertThat(saveFormatOf(download)).isEqualTo(SaveFormat.ZIP)
        assertThat(savedFileName(download)).isEqualTo("$PACKAGE-5014.zip")
    }

    private fun file(name: String, content: String) =
        File(folder.root, name).apply { writeText(content) }

    /** Writes an XAPK of base, ABI split and OBB and returns its entries by name */
    private fun writeXapk(): Pair<File, Map<String, String>> {
        val files = listOf(
            base to file("base.apk", "base"),
            abiSplit to file("config.arm64_v8a.apk", "abi"),
            obb to file("main.5014.$PACKAGE.obb", "obb")
        )
        val entries = xapkEntries(PACKAGE, files)
        val info = XapkInfo(
            packageName = PACKAGE,
            name = "Example",
            versionCode = 5014,
            versionName = "5.0.14",
            minSdk = 24,
            targetSdk = 35
        )
        val xapk = File(folder.root, "$PACKAGE-5014.xapk")
        runBlocking {
            xapk.outputStream().use { writeBundle(it, entries, xapkManifest(info, entries)) }
        }
        val content = ZipFile(xapk).use { zip ->
            zip.entries().toList().associate { entry ->
                entry.name to zip.getInputStream(entry).use { it.readBytes().decodeToString() }
            }
        }
        return xapk to content
    }

    @Test
    fun theXapkHoldsItsManifestTheBaseNamedAfterThePackageTheSplitsAndTheExpansions() {
        val (_, content) = writeXapk()

        assertThat(content.keys).containsExactly(
            "manifest.json",
            "$PACKAGE.apk",
            "config.arm64_v8a.apk",
            "Android/obb/$PACKAGE/main.5014.$PACKAGE.obb"
        ).inOrder()
        assertThat(content["$PACKAGE.apk"]).isEqualTo("base")
        assertThat(content["config.arm64_v8a.apk"]).isEqualTo("abi")
        assertThat(content["Android/obb/$PACKAGE/main.5014.$PACKAGE.obb"]).isEqualTo("obb")
    }

    @Test
    fun theManifestDescribesTheAppItsApksAndItsExpansions() {
        val manifest = Json.parseToJsonElement(manifestOf(writeXapk().second)).jsonObject

        assertThat(manifest.getValue("xapk_version").jsonPrimitive.int).isEqualTo(2)
        assertThat(manifest.string("package_name")).isEqualTo(PACKAGE)
        assertThat(manifest.string("name")).isEqualTo("Example")
        assertThat(manifest.string("version_code")).isEqualTo("5014")
        assertThat(manifest.string("version_name")).isEqualTo("5.0.14")
        assertThat(manifest.string("min_sdk_version")).isEqualTo("24")
        assertThat(manifest.string("target_sdk_version")).isEqualTo("35")
        assertThat(manifest.getValue("split_apks").jsonArray.map { it.jsonObject.strings() })
            .containsExactly(
                mapOf("file" to "$PACKAGE.apk", "id" to "base"),
                mapOf("file" to "config.arm64_v8a.apk", "id" to "config.arm64_v8a")
            ).inOrder()
        val obbPath = "Android/obb/$PACKAGE/main.5014.$PACKAGE.obb"
        assertThat(manifest.getValue("expansions").jsonArray.map { it.jsonObject.strings() })
            .containsExactly(
                mapOf(
                    "file" to obbPath,
                    "install_location" to "EXTERNAL_STORAGE",
                    "install_path" to obbPath
                )
            )
    }

    @Test
    fun theManifestReadsWithTheStrictParserOfInstallerX() {
        // InstallerX Revived decodes manifest.json without lenient parsing into this shape
        val json = Json { ignoreUnknownKeys = true }
        val manifest = json.decodeFromString<InstallerXManifest>(manifestOf(writeXapk().second))

        assertThat(manifest.packageName).isEqualTo(PACKAGE)
        assertThat(manifest.splits.map { it.name to it.splitName })
            .containsExactly("$PACKAGE.apk" to "base", "config.arm64_v8a.apk" to "config.arm64_v8a")
    }

    @Test
    fun aManifestOfAnAppWithoutExpansionsDeclaresNone() {
        val entries = xapkEntries(
            PACKAGE,
            listOf(base to file("base.apk", "base"), abiSplit to file("abi.apk", "abi"))
        )
        val info = XapkInfo(
            packageName = PACKAGE,
            name = "Example",
            versionCode = 5014,
            versionName = null,
            minSdk = null,
            targetSdk = null
        )

        val text = xapkManifest(info, entries)
        assertThat(text).isNotNull()
        val manifest = Json.parseToJsonElement(text!!).jsonObject

        // Left out rather than guessed; the readers take them as optional
        assertThat(manifest.keys).containsNoneOf(
            "expansions",
            "version_name",
            "min_sdk_version",
            "target_sdk_version"
        )
    }

    private fun manifestOf(content: Map<String, String>): String {
        assertThat(content).containsKey("manifest.json")
        return content.getValue("manifest.json")
    }

    private fun JsonObject.string(key: String) = getValue(key).jsonPrimitive.let {
        check(it.isString) { "$key is no string" }
        it.content
    }

    private fun JsonObject.strings() = keys.associateWith { string(it) }

    @Serializable
    private data class InstallerXManifest(
        @SerialName("package_name") val packageName: String,
        @SerialName("version_name") val versionName: String? = null,
        @SerialName("name") val label: String? = null,
        @SerialName("split_apks") val splits: List<Split>,
        @SerialName("min_sdk_version") val minSdk: String? = null,
        @SerialName("target_sdk_version") val targetSdk: String? = null
    ) {
        @Serializable
        data class Split(
            @SerialName("file") val name: String,
            @SerialName("id") val splitName: String
        )
    }

    private companion object {
        const val PACKAGE = "com.example.app"
    }
}
