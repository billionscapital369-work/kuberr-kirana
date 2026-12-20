package com.svanamsofts.kiranichiti

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import org.junit.Rule
import org.junit.Test

class BillingScreenTest {
    @get:Rule val composeRule = createAndroidComposeRule<MainActivity>()

    @Test fun permanentDeveloperFooterIsVisibleOnBillingScreen() {
        composeRule.onNodeWithText("Developer: www.svanamsofts.com | Vijayapur | 6360953674").assertIsDisplayed()
    }

    @Test fun billingScreenShowsPrimaryActionsAndManualItemEntry() {
        composeRule.onNodeWithText("ADD AN ITEM").assertIsDisplayed()
        composeRule.onNodeWithText("Item name · free text").assertIsDisplayed()
        composeRule.onNodeWithText("SAVE BILL").assertIsDisplayed()
        composeRule.onNodeWithText("WHATSAPP SHARE").assertIsDisplayed()
    }

    @Test fun unpricedDraftCanBeSavedButCannotBeSharedAsAReceipt() {
        val itemName = "Unpriced rice phase 1c"
        val savedNotice = "Bill saved on this device."
        val priceNotice = "Confirm a seller price for $itemName before sharing the receipt."

        composeRule.onNodeWithText("New bill").performClick()
        composeRule.onNodeWithText("Item name · free text").performTextInput(itemName)
        composeRule.onNodeWithText("Add item").performClick()
        composeRule.onNodeWithText("SAVE BILL").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText(savedNotice).fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithText("WHATSAPP SHARE").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText(priceNotice).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(priceNotice).assertIsDisplayed()
    }
}
