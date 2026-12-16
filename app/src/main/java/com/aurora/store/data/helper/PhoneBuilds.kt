/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.helper

import android.util.Log
import com.aurora.gplayapi.PlayClient
import com.aurora.gplayapi.android.AndroidLogger
import com.aurora.gplayapi.device.DeviceProfile
import com.aurora.gplayapi.device.DeviceRegistry
import com.aurora.gplayapi.model.App
import com.aurora.gplayapi.model.AppFile
import com.aurora.gplayapi.model.Restriction
import com.aurora.gplayapi.net.HttpEngine
import com.aurora.gplayapi.session.DefaultPlaySessions
import com.aurora.store.data.providers.AuthProvider
import com.aurora.store.data.providers.SpoofProvider
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException

private const val TAG = "PhoneBuilds"

/**
 * Where Aurora asks Play as a phone, for the check for updates and for the download alike: an
 * installed app Play does not deliver to this device (a phone app sideloaded on a TV) is updated
 * with the version Play delivers to a phone of the same processor type, see [phoneProfileFor].
 *
 * Only ever without an account. Asked with an account, Play would add the phone to that
 * account's devices; with the user's own Google account such an app is not offered at all
 * ([isAllowed]), and with a dispensed one the phone is asked without it, as downloads are anyway.
 */
@Singleton
class PhoneBuilds @Inject constructor(
    engine: HttpEngine,
    private val spoofProvider: SpoofProvider,
    private val authProvider: AuthProvider
) {

    /** The phone Play is asked as for this device, or null when none fits */
    val profile: DeviceProfile?
        get() = phoneProfileFor(spoofProvider.deviceProfile(), DeviceRegistry.available())

    /** Whether Play may be asked as a phone: not with the user's own Google account */
    val isAllowed: Boolean
        get() = authProvider.isAnonymous && profile != null

    /** Asks Play as [profile], without an account; ask only while [isAllowed] */
    val client: PlayClient = PlayClient(
        engine,
        DefaultPlaySessions(
            engine = engine,
            device = { checkNotNull(profile) { "No phone fits this device" } },
            locale = { spoofProvider.locale },
            additionalLocales = { spoofProvider.additionalLocales },
            authenticated = null,
            logger = AndroidLogger
        ),
        AndroidLogger
    )
}

/** What Play offers for an app, and whether that is the phone build, see [PhoneBuilds] */
data class Offer(val app: App, val asPhone: Boolean = false)

/**
 * [apps] as Play answered them for this device, each one Play does not deliver to its hardware
 * replaced by what [asPhone] gets for it, or left out.
 *
 * Left out rather than listed without a button: with no phone build to offer, there is nothing
 * the user can do about such an update. That is the case with the user's own Google account
 * ([asPhone] null), when Play does not offer the app to the phone either, or when asking failed.
 * Other restrictions of the device (Android version, memory, carrier) stay as Play sent them,
 * as a phone like this device would get the same answer. Apps in [keep] stay as they are: the OS
 * blocks their update whichever version Play has.
 *
 * @param warn Reports that asking as a phone failed.
 */
internal suspend fun withPhoneBuilds(
    apps: List<App>,
    asPhone: (suspend (List<String>) -> List<App>)?,
    keep: Set<String> = emptySet(),
    warn: (String, Exception) -> Unit = { message, exception -> Log.w(TAG, message, exception) }
): List<Offer> {
    val notDelivered = apps
        .filter { it.restriction == Restriction.UNAVAILABLE_DEVICE_HARDWARE }
        .map { it.packageName }
        .filterNot { it in keep }
        .toSet()
    if (notDelivered.isEmpty()) return apps.map { Offer(it) }

    val phoneBuilds = if (asPhone == null) {
        emptyMap()
    } else {
        try {
            asPhone(notDelivered.toList())
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            warn("Failed to ask for ${notDelivered.size} apps as a phone", exception)
            emptyList()
        }.filter {
            it.packageName in notDelivered && it.restriction == Restriction.AVAILABLE
        }.associateBy { it.packageName }
    }
    return apps.mapNotNull { app ->
        if (app.packageName in notDelivered) {
            phoneBuilds[app.packageName]?.let { Offer(it, asPhone = true) }
        } else {
            Offer(app)
        }
    }
}

/**
 * The names of the native code splits among [files] for a processor type that is not among
 * [deviceAbis], such as config.arm64_v8a.apk for a device with a 32-bit processor.
 *
 * Play does not always pick a phone build's native code by the processor types the phone's
 * profile names: it has sent rm_5_pro, named with 32-bit types only, the 64-bit code. The
 * installer refuses a split the device cannot run, but only after the whole download.
 */
internal fun foreignAbiSplits(files: List<AppFile>, deviceAbis: List<String>): List<String> {
    val runs = deviceAbis.map { it.replace('-', '_') }
    return files.map { it.name }.filter { name ->
        val abi = name.removePrefix("config.").removeSuffix(".apk")
        name.startsWith("config.") && abi in SPLIT_ABIS && abi !in runs
    }
}

// Every processor type Android has had, spelt as split names spell it
private val SPLIT_ABIS = setOf(
    "armeabi",
    "armeabi_v7a",
    "arm64_v8a",
    "x86",
    "x86_64",
    "mips",
    "mips64",
    "riscv64"
)
