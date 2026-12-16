/*
 * SPDX-FileCopyrightText: 2021 Aurora OSS
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.extensions

import com.aurora.gplayapi.model.AppFile
import java.text.Collator
import java.util.Locale

fun List<AppFile>.requiresObbDir(): Boolean = this.any { it.type == AppFile.Type.OBB }

/**
 * Sorts by [label] the way people read a list of names: case does not matter, and a letter with
 * an accent or umlaut sorts next to its base letter in [locale]'s alphabet. A plain sort compares
 * character codes, which puts every lowercase or accented first letter after "Z".
 */
fun <T> Iterable<T>.sortedByLabel(
    locale: Locale = Locale.getDefault(),
    label: (T) -> String
): List<T> {
    val collator = Collator.getInstance(locale).apply { strength = Collator.SECONDARY }
    return sortedWith(compareBy(collator, label))
}
