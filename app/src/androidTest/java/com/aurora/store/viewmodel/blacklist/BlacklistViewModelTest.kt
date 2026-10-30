/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.viewmodel.blacklist

import android.content.Context
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.Configuration
import androidx.work.WorkManager
import com.aurora.store.data.helper.UpdateHelper
import com.aurora.store.data.providers.BlacklistProvider
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class BlacklistViewModelTest {

    @get:Rule
    var hiltAndroidRule = HiltAndroidRule(this)

    @Inject
    lateinit var json: Json

    @Inject
    lateinit var updateHelper: UpdateHelper

    @Inject
    lateinit var blacklistProvider: BlacklistProvider

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private lateinit var savedBlacklist: MutableSet<String>
    private lateinit var importFile: File

    @Before
    fun setup() {
        // UpdateHelper needs WorkManager, which the Hilt test application doesn't initialize.
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
        hiltAndroidRule.inject()
        savedBlacklist = blacklistProvider.blacklist
        blacklistProvider.blacklist = mutableSetOf()
        importFile = File(context.cacheDir, "blacklist-import-test.json")
    }

    @After
    fun tearDown() {
        blacklistProvider.blacklist = savedBlacklist
        importFile.delete()
    }

    @Test
    fun importIsConfirmedOnceItIsStored() {
        importFile.writeText(json.encodeToString(setOf(PACKAGE_A, PACKAGE_B)))

        val (imported, stored) = runImport { blacklistProvider.blacklist }

        assertThat(imported).isTrue()
        assertThat(stored).containsExactly(PACKAGE_A, PACKAGE_B)
    }

    @Test
    fun brokenImportIsReportedAsFailed() {
        importFile.writeText("not a blacklist")

        val (imported, stored) = runImport { blacklistProvider.blacklist }

        assertThat(imported).isFalse()
        assertThat(stored).isEmpty()
    }

    /**
     * Imports [importFile] and returns the reported result together with what [read] returns
     * as soon as that result arrives.
     */
    private fun <T> runImport(read: () -> T): Pair<Boolean, T> = runBlocking {
        val viewModel = BlacklistViewModel(json, updateHelper, blacklistProvider, context)
        val result = async(start = CoroutineStart.UNDISPATCHED) {
            viewModel.importResult.first() to read()
        }
        viewModel.importBlacklist(Uri.fromFile(importFile))
        withTimeout(TIMEOUT_MS) { result.await() }
    }

    private companion object {
        const val PACKAGE_A = "com.example.blacklist.a"
        const val PACKAGE_B = "com.example.blacklist.b"
        const val TIMEOUT_MS = 10_000L
    }
}
