/*
 * SPDX-FileCopyrightText: 2026 Aurora OSS
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.providers

import android.content.Context
import androidx.core.content.edit
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aurora.store.util.Preferences
import com.aurora.store.util.Preferences.PREFERENCE_LANGUAGES
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import java.util.Locale
import java.util.Properties
import javax.inject.Inject
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class SpoofProviderTest {

    @get:Rule
    var hiltAndroidRule = HiltAndroidRule(this)

    @Inject
    lateinit var spoofProvider: SpoofProvider

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    // The user's language list, put back after each test
    private lateinit var storedLanguages: String

    @Before
    fun setup() {
        hiltAndroidRule.inject()
        storedLanguages = Preferences.getString(context, PREFERENCE_LANGUAGES)
    }

    @After
    fun tearDown() {
        // Written at once: the test process is killed as soon as the run ends
        Preferences.getPrefs(context).edit(commit = true) {
            if (storedLanguages.isBlank()) {
                remove(PREFERENCE_LANGUAGES)
            } else {
                putString(PREFERENCE_LANGUAGES, storedLanguages)
            }
        }
        spoofProvider.removeSpoofDeviceProperties()
    }

    @Test
    fun testSpoofingDeviceLocale() {
        spoofProvider.setLanguages(listOf(Locale.JAPAN))
        assertThat(spoofProvider.locale).isEqualTo(Locale.JAPAN)
    }

    @Test
    fun testSpoofingDeviceLocaleDropsRegionUnknownToPlay() {
        spoofProvider.setLanguages(listOf(Locale.forLanguageTag("es-419")))
        assertThat(spoofProvider.locale).isEqualTo(Locale.forLanguageTag("es"))
    }

    @Test
    fun testSpoofingDeviceProperties() {
        assertThat(spoofProvider.isDeviceSpoofEnabled).isFalse()

        val properties = Properties().apply {
            setProperty("UserReadableName", "Test")
        }
        spoofProvider.setSpoofDeviceProperties(properties)
        assertThat(spoofProvider.isDeviceSpoofEnabled).isTrue()
        assertThat(spoofProvider.deviceProperties == properties).isTrue()
    }
}
