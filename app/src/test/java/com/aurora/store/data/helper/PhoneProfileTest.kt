/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.helper

import com.aurora.gplayapi.device.DeviceProfile
import com.aurora.gplayapi.device.DeviceRegistry
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PhoneProfileTest {

    /** A bundled profile with some properties replaced, as for a device Aurora reads itself */
    private fun device(
        vararg changes: Pair<String, String>,
        from: String = "bravia_vu2"
    ): DeviceProfile {
        val properties = DeviceRegistry.byId(from)!!.toProperties()
        changes.forEach { (key, value) -> properties.setProperty(key, value) }
        return DeviceRegistry.parse("$from-read", properties)
    }

    private fun profiles(vararg ids: String) = ids.map { DeviceRegistry.byId(it)!! }

    // Every phone, TV, tablet and PC with a 32-bit or 64-bit ARM processor that is bundled
    private val bundled = DeviceRegistry.available()

    @Test
    fun theTvGetsThePhoneWithItsProcessorTypeAndNoNewerAndroid() {
        // The user's TV, read from the Play Store's own requests on it (03.12.): Android 12
        // (SDK 31), armeabi-v7a and armeabi only, 320 dpi
        val tv = device("Build.VERSION.SDK_INT" to "31", "Screen.Density" to "320")

        assertThat(phoneProfileFor(tv, bundled)?.id).isEqualTo("sm_j5_prime")
    }

    @Test
    fun aPhoneWithANewerAndroidThanTheDeviceIsNotAsked() {
        // sm_a13_5g has the TV's processor type, but Android 13: Play could send it a version
        // the TV cannot install
        val phones = profiles("sm_a13_5g", "sm_j5_prime")

        val tv = device("Build.VERSION.SDK_INT" to "31")
        assertThat(phoneProfileFor(tv, phones)?.id).isEqualTo("sm_j5_prime")

        val newerTv = device("Build.VERSION.SDK_INT" to "33")
        assertThat(phoneProfileFor(newerTv, phones)?.id).isEqualTo("sm_a13_5g")
    }

    @Test
    fun aPhoneWithAnotherProcessorTypeIsNotAsked() {
        // poco_f1 also runs 32-bit code, but Play sends it 64-bit native code
        val phones = profiles("poco_f1", "sm_j5_prime")

        val tv = device("Build.VERSION.SDK_INT" to "31")
        assertThat(phoneProfileFor(tv, phones)?.id).isEqualTo("sm_j5_prime")

        val tv64 = device(
            "Build.VERSION.SDK_INT" to "31",
            "Platforms" to "arm64-v8a,armeabi-v7a,armeabi"
        )
        assertThat(phoneProfileFor(tv64, phones)?.id).isEqualTo("poco_f1")
    }

    @Test
    fun aDeviceWithA64BitProcessorIsNotAskedAsA32BitPhone() {
        // sm_a13_5g has the newer Android, but Play would send it the 32-bit code
        val tv64 = device(
            "Build.VERSION.SDK_INT" to "33",
            "Platforms" to "arm64-v8a,armeabi-v7a,armeabi"
        )

        assertThat(phoneProfileFor(tv64, profiles("poco_f1", "sm_a13_5g"))?.id)
            .isEqualTo("poco_f1")
    }

    @Test
    fun aPhoneAlsoRunningWhatTheDeviceCannotIsNotAsked() {
        // A device with a 64-bit processor only does not run the 32-bit code Play may send to
        // nothing_p1, which also has 32-bit types; px_9a has a newer Android
        val device = device("Build.VERSION.SDK_INT" to "34", from = "px_9a")

        assertThat(phoneProfileFor(device, profiles("nothing_p1", "px_9a"))).isNull()
    }

    @Test
    fun aDeviceWithoutAFittingPhoneGetsNone() {
        // Pins that no phone is asked rather than one that does not fit
        assertThat(phoneProfileFor(device("Build.VERSION.SDK_INT" to "28"), bundled)).isNull()
        assertThat(phoneProfileFor(device("Platforms" to "x86,armeabi-v7a"), bundled)).isNull()
    }

    @Test
    fun onlyAPhoneIsAsked() {
        // The TV profile itself, the Pixel Tablet and Play Games on PC fit by processor type
        // and Android version, and none of them is a phone
        val tablet = device("Build.VERSION.SDK_INT" to "35", from = "px_tablet")
        assertThat(phoneProfileFor(tablet, profiles("px_tablet", "google_kiwi_x86_64"))).isNull()

        val tv = device("Build.VERSION.SDK_INT" to "31")
        assertThat(phoneProfileFor(tv, profiles("bravia_vu2"))).isNull()
    }

    @Test
    fun theClosestScreenDensityDecidesBetweenPhonesOfTheSameAndroid() {
        // Both Android 10: rm_5_pro at 420 dpi, sm_j5_prime at 280 dpi
        val phones = profiles("rm_5_pro", "sm_j5_prime")

        val sharpTv = device("Build.VERSION.SDK_INT" to "31", "Screen.Density" to "440")
        assertThat(phoneProfileFor(sharpTv, phones)?.id).isEqualTo("rm_5_pro")

        val tv = device("Build.VERSION.SDK_INT" to "31", "Screen.Density" to "320")
        assertThat(phoneProfileFor(tv, phones)?.id).isEqualTo("sm_j5_prime")
    }
}
