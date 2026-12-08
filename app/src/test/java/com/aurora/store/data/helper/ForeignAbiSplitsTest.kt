/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.helper

import com.aurora.gplayapi.model.AppFile
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ForeignAbiSplitsTest {

    private fun files(vararg names: String) = names.map {
        AppFile(name = it, type = if (it == "base.apk") AppFile.Type.BASE else AppFile.Type.SPLIT)
    }

    // The user's TV
    private val tv = listOf("armeabi-v7a", "armeabi")

    @Test
    fun nativeCodeForAnotherProcessorIsFound() {
        // Measured on 04.12.: rm_5_pro declares armeabi-v7a and armeabi only, and Play once sent
        // it Firefox's 64-bit code, which the TV cannot run
        val firefox = files("base.apk", "config.arm64_v8a.apk", "config.xxxhdpi.apk")

        assertThat(foreignAbiSplits(firefox, tv)).containsExactly("config.arm64_v8a.apk")
    }

    @Test
    fun x86CodeDoesNotRunOnAnArmDevice() {
        val files = files("base.apk", "config.x86_64.apk")

        assertThat(foreignAbiSplits(files, tv)).containsExactly("config.x86_64.apk")
        // Pins: Android names it x86_64 as the split does, armeabi-v7a with '-' where it has '_'
        assertThat(foreignAbiSplits(files, listOf("x86_64", "x86"))).isEmpty()
    }

    @Test
    fun whatSmJ5PrimeGetsRunsOnTheTv() {
        // Pins, as measured on 04.12.: Firefox and WhatsApp for sm_j5_prime
        val firefox = files("base.apk", "config.armeabi_v7a.apk", "config.xhdpi.apk")
        val whatsApp =
            files("base.apk", "config.armeabi_v7a.apk", "config.xhdpi.apk", "i18n_de.apk")

        assertThat(foreignAbiSplits(firefox, tv)).isEmpty()
        assertThat(foreignAbiSplits(whatsApp, tv)).isEmpty()
    }

    @Test
    fun aDeviceWithA64BitProcessorRunsThe32BitCodeToo() {
        // Pins: config.de is a language, config.xhdpi a density, neither a processor type
        val files = files("base.apk", "config.armeabi_v7a.apk", "config.de.apk", "config.xhdpi.apk")

        assertThat(foreignAbiSplits(files, listOf("arm64-v8a", "armeabi-v7a", "armeabi"))).isEmpty()
    }
}
