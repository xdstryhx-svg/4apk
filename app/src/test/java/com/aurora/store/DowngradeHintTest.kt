/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store

import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.Test

class DowngradeHintTest {

    private fun englishText(name: String): String? {
        // Gradle runs unit tests in the module's directory
        val strings = File("src/main/res/values/strings.xml").readText()
        return Regex("""<string name="$name">"?([^"<]*)"?</string>""")
            .find(strings)
            ?.groupValues
            ?.get(1)
    }

    @Test
    fun theHintOnOlderVersionsSaysWhatItTakesInPlainWords() {
        // Shown below each older version in the version picker and on the manual download screen
        assertThat(englishText("manual_download_older_version")).isEqualTo(
            "Older than the installed version. Only possible after uninstalling, which loses " +
                "its data, or on a rooted device."
        )
    }
}
