package com.svanamsofts.kiranichiti

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test

class BillingScreenTest {
    @get:Rule val composeRule = createAndroidComposeRule<MainActivity>()

    @Test fun permanentDeveloperFooterIsVisibleOnBillingScreen() {
        composeRule.onNodeWithText("Developer: www.svanamsofts.com").assertIsDisplayed()
        composeRule.onNodeWithText("Vijayapur").assertIsDisplayed()
        composeRule.onNodeWithText("6360953674").assertIsDisplayed()
    }
}
