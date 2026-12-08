/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.helper

import com.aurora.gplayapi.device.DeviceProfile
import kotlin.math.abs

/**
 * The phone Aurora asks Play as for an app Play does not deliver to [device], picked from
 * [candidates], or null when none fits.
 *
 * Play recognises a TV by more than the features it sends: the TV's own properties without its TV
 * features and with a touchscreen were refused the same way, so one of the bundled phones stands
 * in. Whatever Play sends that phone has to install and run here:
 * - its processor types are among the device's and its first is the device's, so the native code
 *   Play picks for it runs here, and is the 64-bit code where the device has a 64-bit processor;
 * - its Android version is not newer than the device's, so Play does not pick a version that
 *   needs a newer one.
 * Of these, the newest Android version gets the newest version Play has for such a phone; the
 * closest screen density then gets the closest-fitting images.
 */
internal fun phoneProfileFor(
    device: DeviceProfile,
    candidates: List<DeviceProfile>
): DeviceProfile? {
    val abis = device.values("Platforms")
    val sdk = device.number("Build.VERSION.SDK_INT")
    val density = device.number("Screen.Density")
    return candidates
        .filter { TELEPHONY in it.values("Features") }
        .filter {
            val phoneAbis = it.values("Platforms")
            phoneAbis.firstOrNull() == abis.firstOrNull() && abis.containsAll(phoneAbis)
        }
        .filter { it.number("Build.VERSION.SDK_INT") <= sdk }
        .sortedWith(
            compareByDescending<DeviceProfile> { it.number("Build.VERSION.SDK_INT") }
                .thenBy { abs(it.number("Screen.Density") - density) }
                .thenBy { it.id }
        )
        .firstOrNull()
}

// What every phone has and no TV, tablet or PC among the bundled profiles
private const val TELEPHONY = "android.hardware.telephony"

private fun DeviceProfile.values(key: String): List<String> =
    property(key).orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() }

private fun DeviceProfile.number(key: String): Int = property(key)?.toIntOrNull() ?: 0
