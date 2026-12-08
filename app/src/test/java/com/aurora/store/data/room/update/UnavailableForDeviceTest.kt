/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.room.update

import com.aurora.gplayapi.model.Restriction
import com.aurora.store.R
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class UnavailableForDeviceTest {

    private fun update(restriction: Restriction) = Update(
        packageName = "org.mozilla.firefox",
        versionCode = 2016199487,
        versionName = "146.0",
        displayName = "Firefox",
        iconURL = "",
        changelog = "",
        id = 0,
        developerName = "",
        size = 1,
        updatedOn = "",
        hasValidCert = true,
        offerType = 1,
        fileList = emptyList(),
        sharedLibs = emptyList(),
        restriction = restriction.value
    )

    @Test
    fun aPhoneAppOnATvIsNotAvailableForTheDevice() {
        // Measured: Firefox asked without an account by a TV profile (bravia_vu2), whose
        // delivery then fails with AppNotSupported
        val firefox = update(Restriction.UNAVAILABLE_DEVICE_HARDWARE)

        assertThat(firefox.isUnavailableForDevice).isTrue()
        assertThat(firefox.unavailableReason).isEqualTo(R.string.update_unavailable_hardware)
    }

    @Test
    fun theOtherRestrictionsOfTheDeviceMakeAnUpdateUnavailableToo() {
        assertThat(update(Restriction.UNAVAILABLE_DEVICE_SDK_LEVEL).unavailableReason)
            .isEqualTo(R.string.update_unavailable_sdk)
        assertThat(update(Restriction.UNAVAILABLE_INSUFFICIENT_RAM).unavailableReason)
            .isEqualTo(R.string.update_unavailable_ram)
        assertThat(update(Restriction.UNAVAILABLE_DEVICE_CARRIER).unavailableReason)
            .isEqualTo(R.string.update_unavailable_carrier)
    }

    @Test
    fun anAvailableUpdateOrOneRestrictedToACountryStaysAnUpdate() {
        // Delivery without an account still worked for these, measured on 02.12.
        listOf(
            Restriction.AVAILABLE,
            Restriction.UNAVAILABLE_COUNTRY,
            Restriction.UNAVAILABLE_COUNTRY_OR_CARRIER
        ).forEach {
            assertThat(update(it).isUnavailableForDevice).isFalse()
            assertThat(update(it).unavailableReason).isNull()
        }
    }
}
