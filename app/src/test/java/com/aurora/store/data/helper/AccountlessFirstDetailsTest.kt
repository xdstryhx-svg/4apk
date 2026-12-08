/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.data.helper

import com.aurora.gplayapi.PlayException
import com.aurora.gplayapi.model.App
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test

class AccountlessFirstDetailsTest {

    private fun app(packageName: String, versionCode: Long) = App(
        packageName = packageName,
        displayName = packageName,
        versionCode = versionCode
    )

    private val asked = mutableListOf<List<String>>()

    private fun details(
        accountless: suspend (List<String>) -> List<App>,
        withAccount: suspend (List<String>) -> List<App>
    ) = runBlocking {
        detailsAccountlessFirst(
            packageNames = listOf(MAPS, TELEBOY),
            accountless = accountless,
            withAccount = {
                asked += it
                withAccount(it)
            },
            warn = { _, _ -> }
        ).associate { it.packageName to it.versionCode }
    }

    @Test
    fun appTheAccountsCountryLacksKeepsItsVersion() {
        // As measured: the dispensed account answers for a country without the app, with no
        // version, while Play answers with one without an account
        val result = details(
            accountless = { listOf(app(MAPS, 10), app(TELEBOY, 20)) },
            withAccount = { listOf(app(MAPS, 10), app(TELEBOY, 0)) }
        )

        assertThat(result).containsExactly(MAPS, 10L, TELEBOY, 20L)
        assertThat(asked).isEmpty()
    }

    @Test
    fun onlyWhatComesWithoutVersionIsAskedWithTheAccount() {
        val result = details(
            accountless = { listOf(app(MAPS, 10), app(TELEBOY, 0)) },
            withAccount = { listOf(app(TELEBOY, 20)) }
        )

        assertThat(result).containsExactly(MAPS, 10L, TELEBOY, 20L)
        assertThat(asked).containsExactly(listOf(TELEBOY))
    }

    @Test
    fun appUnknownToBothStaysWithoutVersion() {
        val result = details(
            accountless = { listOf(app(MAPS, 10), app(TELEBOY, 0)) },
            withAccount = { listOf(app(TELEBOY, 0)) }
        )

        assertThat(result).containsExactly(MAPS, 10L, TELEBOY, 0L)
    }

    @Test
    fun failureWithoutAccountFallsBackToTheAccount() {
        val result = details(
            accountless = { throw PlayException.RateLimited() },
            withAccount = { listOf(app(MAPS, 10), app(TELEBOY, 20)) }
        )

        assertThat(result).containsExactly(MAPS, 10L, TELEBOY, 20L)
        assertThat(asked).containsExactly(listOf(MAPS, TELEBOY))
    }

    @Test
    fun failureWithTheAccountKeepsWhatCameWithout() {
        val result = details(
            accountless = { listOf(app(MAPS, 10)) },
            withAccount = { throw PlayException.Unauthorized(401) }
        )

        assertThat(result).containsExactly(MAPS, 10L)
    }

    private companion object {
        const val MAPS = "com.google.android.apps.maps"
        const val TELEBOY = "ch.teleboy"
    }
}
