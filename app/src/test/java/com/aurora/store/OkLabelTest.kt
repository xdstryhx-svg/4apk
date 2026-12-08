/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store

import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.Test

class OkLabelTest {

    @Test
    fun theEnglishOkButtonSaysOkLikeAndroidsOwn() {
        // Gradle runs unit tests in the module's directory
        val strings = File("src/main/res/values/strings.xml").readText()
        val label = Regex("""<string name="action_ok">"?([^"<]*)"?</string>""")
            .find(strings)
            ?.groupValues
            ?.get(1)

        // android.R.string.ok reads "OK" too
        assertThat(label).isEqualTo("OK")
    }
}
