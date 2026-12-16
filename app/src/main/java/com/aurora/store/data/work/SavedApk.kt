/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.work

import com.aurora.gplayapi.model.AppFile
import com.aurora.store.data.room.download.Download
import java.io.File
import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** How "Save APK" stores a download in the Download folder */
internal enum class SaveFormat(val extension: String, val mimeType: String) {
    /** The app's only APK, as it is: every installer and file manager opens it */
    APK("apk", "application/vnd.android.package-archive"),

    /** Base and split APKs and expansion files of one app, see [xapkManifest] */
    XAPK("xapk", "application/xapk-package-archive"),

    /**
     * Everything, shared libraries included, as the export of the downloads list bundles it. A
     * library is an app of its own, and XAPK readers take every APK of an XAPK for one app: SAI
     * stops at a second package name, App Manager at a second base APK.
     */
    ZIP("zip", "application/zip")
}

internal fun saveFormatOf(download: Download): SaveFormat = when {
    download.sharedLibs.isNotEmpty() -> SaveFormat.ZIP
    download.fileList.singleOrNull()?.type == AppFile.Type.BASE -> SaveFormat.APK
    else -> SaveFormat.XAPK
}

/** `<packageName>-<versionCode>` with the extension of [saveFormatOf] */
internal fun savedFileName(download: Download): String =
    "${download.packageName}-${download.versionCode}.${saveFormatOf(download).extension}"

/** What the `manifest.json` of an XAPK says about its app, see [xapkManifest] */
internal data class XapkInfo(
    val packageName: String,
    val name: String,
    val versionCode: Long,
    val versionName: String?,
    val minSdk: Int?,
    val targetSdk: Int?
)

private const val XAPK_MANIFEST = "manifest.json"
private const val XAPK_BASE_ID = "base"
private const val APK_EXTENSION = ".apk"

/**
 * The entries of an XAPK by name, for the app's own [files] and where they lie on disk: the base
 * APK as `<packageName>.apk`, each split under its name, e.g. `config.arm64_v8a.apk`, and the
 * expansion files under `Android/obb/<packageName>/`, where Android expects them.
 */
internal fun xapkEntries(packageName: String, files: List<Pair<AppFile, File>>): Map<String, File> {
    val (expansions, apks) = files.partition { (playFile, _) ->
        playFile.type == AppFile.Type.OBB || playFile.type == AppFile.Type.PATCH
    }
    val (bases, splits) = apks.partition { (playFile, _) -> playFile.type == AppFile.Type.BASE }
    return buildMap {
        bases.forEach { (_, file) -> put("$packageName$APK_EXTENSION", file) }
        splits.forEach { (playFile, file) -> put(playFile.name, file) }
        expansions.forEach { (playFile, file) -> put(obbPath(packageName, playFile.name), file) }
    }
}

private fun obbPath(packageName: String, name: String) = "Android/obb/$packageName/$name"

/**
 * The `manifest.json` of an XAPK with [entries] from [xapkEntries], as the installers that open
 * XAPKs read it: SAI and InstallerX take name and version from it, InstallerX finds the APKs and
 * the base (`"id": "base"`) through `split_apks`, and the expansion files are listed with where
 * they go. Numbers other than `xapk_version` are written as strings: InstallerX reads the SDK
 * versions as strings without lenient parsing, and the readers take the version code either way.
 * What is not known is left out, as these readers take it as optional.
 */
internal fun xapkManifest(info: XapkInfo, entries: Map<String, File>): String? {
    val baseName = "${info.packageName}$APK_EXTENSION"
    val apks = entries.keys.filter { !it.contains('/') && it.endsWith(APK_EXTENSION) }
    if (baseName !in apks) return null
    val expansions = entries.keys.filter { it.startsWith(obbPath(info.packageName, "")) }
    return buildJsonObject {
        put("xapk_version", 2)
        put("package_name", info.packageName)
        put("name", info.name)
        put("version_code", info.versionCode.toString())
        info.versionName?.let { put("version_name", it) }
        info.minSdk?.let { put("min_sdk_version", it.toString()) }
        info.targetSdk?.let { put("target_sdk_version", it.toString()) }
        putJsonArray("split_apks") {
            (listOf(baseName) + (apks - baseName)).forEach { name ->
                addJsonObject {
                    put("file", name)
                    put("id", if (name == baseName) XAPK_BASE_ID else name.removeSuffix(".apk"))
                }
            }
        }
        if (expansions.isNotEmpty()) {
            putJsonArray("expansions") {
                expansions.forEach { path ->
                    addJsonObject {
                        put("file", path)
                        put("install_location", "EXTERNAL_STORAGE")
                        put("install_path", path)
                    }
                }
            }
        }
    }.toString()
}

private const val BUFFER_SIZE = 1024 * 1024

/**
 * Writes [entries] (entry name to file) as a zip to [output], after [manifest] as
 * `manifest.json` when given, and reports the share of bytes written to [onProgress] in whole
 * percent. Entries are not compressed: APKs and OBBs are compressed already, so deflating them
 * costs time for no gain.
 */
internal suspend fun writeBundle(
    output: OutputStream,
    entries: Map<String, File>,
    manifest: String? = null,
    onProgress: suspend (Int) -> Unit = {}
) {
    val totalBytes = entries.values.sumOf { it.length() }.coerceAtLeast(1)
    var writtenBytes = 0L
    var lastProgress = -1
    ZipOutputStream(output.buffered(BUFFER_SIZE)).use { zipOutput ->
        zipOutput.setLevel(Deflater.NO_COMPRESSION)
        manifest?.let {
            zipOutput.putNextEntry(ZipEntry(XAPK_MANIFEST))
            zipOutput.write(it.encodeToByteArray())
            zipOutput.closeEntry()
        }
        val buffer = ByteArray(BUFFER_SIZE)
        entries.forEach { (entryName, file) ->
            file.inputStream().buffered(BUFFER_SIZE).use { input ->
                zipOutput.putNextEntry(ZipEntry(entryName))
                var read = input.read(buffer)
                while (read >= 0) {
                    zipOutput.write(buffer, 0, read)
                    writtenBytes += read
                    val progress = ((writtenBytes * 100) / totalBytes).toInt()
                    if (progress > lastProgress) {
                        lastProgress = progress
                        onProgress(progress)
                    }
                    read = input.read(buffer)
                }
                zipOutput.closeEntry()
            }
        }
    }
}
