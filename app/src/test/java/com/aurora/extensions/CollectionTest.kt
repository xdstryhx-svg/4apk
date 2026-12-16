/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.extensions

import com.google.common.truth.Truth.assertThat
import java.util.Locale
import org.junit.Test

class CollectionTest {

    @Test
    fun namesStartingWithALowercaseLetterSortAmongTheOthers() {
        val names = listOf("Zoom", "eBay", "Amazon", "komoot", "Netflix")

        assertThat(names.sortedByLabel(Locale.ENGLISH) { it })
            .containsExactly("Amazon", "eBay", "komoot", "Netflix", "Zoom")
            .inOrder()
    }

    @Test
    fun namesStartingWithAnUmlautSortNextToTheirBaseLetter() {
        val names = listOf("Zoom", "Öffi", "PayPal", "Netflix", "Uber", "Übersetzer")

        assertThat(names.sortedByLabel(Locale.GERMAN) { it })
            .containsExactly("Netflix", "Öffi", "PayPal", "Uber", "Übersetzer", "Zoom")
            .inOrder()
    }
}
