/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.helper

import com.aurora.gplayapi.PlayException
import com.aurora.gplayapi.model.App
import com.aurora.gplayapi.model.Restriction
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test

class PhoneBuildsTest {

    private fun app(
        packageName: String,
        versionCode: Long,
        restriction: Restriction = Restriction.AVAILABLE
    ) = App(
        packageName = packageName,
        displayName = if (versionCode > 0) packageName else "",
        versionCode = versionCode,
        restriction = restriction
    )

    // As measured on 04.12. without an account: the TV profile bravia_vu2 gets Firefox with a
    // version and WhatsApp without one, both not for its hardware; the phone sm_j5_prime gets both
    private val tv = listOf(
        app(FIREFOX, 2016199487, Restriction.UNAVAILABLE_DEVICE_HARDWARE),
        app(WHATSAPP, 0, Restriction.UNAVAILABLE_DEVICE_HARDWARE),
        app(MAPS, 10)
    )
    private val phone = listOf(app(FIREFOX, 2016199487), app(WHATSAPP, 264708200))

    private val asked = mutableListOf<List<String>>()
    private val warnings = mutableListOf<String>()

    private fun offers(
        apps: List<App> = tv,
        asPhone: (suspend (List<String>) -> List<App>)? = { phone },
        keep: Set<String> = emptySet()
    ): Map<String, Pair<Long, Boolean>> = runBlocking {
        withPhoneBuilds(
            apps = apps,
            asPhone = asPhone?.let { ask ->
                { names: List<String> ->
                    asked += names
                    ask(names)
                }
            },
            keep = keep,
            warn = { message, _ -> warnings += message }
        ).associate { it.app.packageName to (it.app.versionCode to it.asPhone) }
    }

    @Test
    fun anAppPlayDoesNotDeliverHereComesAsThePhoneBuild() {
        assertThat(offers()).containsExactly(
            FIREFOX,
            2016199487L to true,
            WHATSAPP,
            264708200L to true,
            MAPS,
            10L to false
        )
        assertThat(asked).containsExactly(listOf(FIREFOX, WHATSAPP))
    }

    @Test
    fun withoutAskingAsAPhoneItIsLeftOut() {
        // With the user's own Google account, or no phone that fits this device
        assertThat(offers(asPhone = null)).containsExactly(MAPS, 10L to false)
    }

    @Test
    fun anAppThePhoneDoesNotGetEitherIsLeftOut() {
        // As the TV got them: Firefox with a version, WhatsApp without one
        val result = offers(
            asPhone = {
                listOf(
                    app(FIREFOX, 2016199487, Restriction.UNAVAILABLE_DEVICE_HARDWARE),
                    app(WHATSAPP, 0, Restriction.UNAVAILABLE_DEVICE_HARDWARE)
                )
            }
        )

        assertThat(result).containsExactly(MAPS, 10L to false)
    }

    @Test
    fun otherRestrictionsAreNotAskedAsAPhone() {
        // Pins: an update needing a newer Android, and one restricted to a country, stay
        // as Play sent them, the first for the section of incompatible updates
        val apps = listOf(
            app(FIREFOX, 2016199487, Restriction.UNAVAILABLE_DEVICE_HARDWARE),
            app(WHATSAPP, 264708200, Restriction.UNAVAILABLE_DEVICE_SDK_LEVEL),
            app(MAPS, 10, Restriction.UNAVAILABLE_COUNTRY)
        )

        assertThat(offers(apps)).containsExactly(
            FIREFOX,
            2016199487L to true,
            WHATSAPP,
            264708200L to false,
            MAPS,
            10L to false
        )
        assertThat(asked).containsExactly(listOf(FIREFOX))
    }

    @Test
    fun anAppTheSystemBlocksStaysAsItIs() {
        // Pins: an update the OS does not let Aurora install keeps its row as before
        val result = offers(keep = setOf(FIREFOX))

        assertThat(result).containsEntry(FIREFOX, 2016199487L to false)
        assertThat(asked).containsExactly(listOf(WHATSAPP))
    }

    @Test
    fun appsAreLeftOutWhenAskingAsAPhoneFails() {
        val result = offers(asPhone = { throw PlayException.RateLimited() })

        assertThat(result).containsExactly(MAPS, 10L to false)
        assertThat(warnings).hasSize(1)
    }

    @Test
    fun nothingIsAskedAsAPhoneWhenPlayDeliversEverything() {
        // Pins: no request, and so no new device at Play, without a reason
        assertThat(offers(apps = listOf(app(MAPS, 10)))).containsExactly(MAPS, 10L to false)
        assertThat(asked).isEmpty()
    }

    private companion object {
        const val FIREFOX = "org.mozilla.firefox"
        const val WHATSAPP = "com.whatsapp"
        const val MAPS = "com.google.android.apps.maps"
    }
}
