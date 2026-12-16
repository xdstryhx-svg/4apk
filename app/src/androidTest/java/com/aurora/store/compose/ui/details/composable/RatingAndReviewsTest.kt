/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.compose.ui.details.composable

import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.aurora.gplayapi.model.Rating
import com.aurora.store.IsolatedTest
import com.aurora.store.R
import org.junit.Assert.assertTrue
import org.junit.Test

class RatingAndReviewsTest : IsolatedTest() {

    private val rating = Rating(
        fiveStar = 5,
        fourStar = 4,
        threeStar = 3,
        twoStar = 2,
        oneStar = 1,
        average = 3.7F,
        abbreviatedLabel = "15"
    )

    @Test
    fun opensAllReviewsFromTheHeader() {
        var opened = false
        setContent {
            RatingAndReviews(rating = rating, onNavigateToDetailsReview = { opened = true })
        }

        composeTestRule.onNode(hasText(title) and hasClickAction()).performClick()

        assertTrue(opened)
    }

    @Test
    fun offersNoReviewsTheSessionCannotRead() {
        setContent {
            RatingAndReviews(rating = rating, onNavigateToDetailsReview = null)
        }

        composeTestRule.onNodeWithText(title).assertHasNoClickAction()
        composeTestRule.onNodeWithText("3.7", substring = true).assertExists()
    }

    private val title = InstrumentationRegistry.getInstrumentation().targetContext
        .getString(R.string.details_ratings)
}
