package com.svanamsofts.kiranichiti

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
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

    @Test fun HindiVoiceActionIsAvailableAndOldPlaceholderIsAbsent() {
        composeRule.onNodeWithText("New bill").performClick()
        composeRule.onNodeWithText("Record Hindi").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText("Voice entry is not available yet in the app.").assertCountEquals(0)
    }

    @Test fun editedVoiceTranscriptNeedsExplicitConfirmationAndAddsUnpricedFreeText() {
        composeRule.onNodeWithText("New bill").performClick()
        composeRule.onNodeWithText("Editable Hindi transcript").performScrollTo().performTextInput("add two kg Sugar")
        composeRule.onNodeWithText("Editable Hindi transcript").performTextReplacement("add three kg Sugar")
        composeRule.onNodeWithText("Review command").performScrollTo().performClick()
        composeRule.onNodeWithText("Confirm voice command").assertIsDisplayed()
        composeRule.onNodeWithText("Add 3 kg Sugar. Seller price will remain required.").assertIsDisplayed()
        composeRule.onNodeWithText("Confirm").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Voice item added. Seller-confirmed price is required before checkout.").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Sugar").assertIsDisplayed()
        composeRule.onNodeWithText("Quantity  3 kg").assertIsDisplayed()
        composeRule.onAllNodesWithText("PRICE REQUIRED").assertExists()
    }

    @Test fun ambiguousPreviousItemIsShownForClarificationAndDoesNotChangeBill() {
        composeRule.onNodeWithText("New bill").performClick()
        composeRule.onNodeWithText("Editable Hindi transcript").performScrollTo().performTextInput("previous item")
        composeRule.onNodeWithText("Review command").performScrollTo().performClick()
        composeRule.onNodeWithText("Clarification needed").assertIsDisplayed()
        composeRule.onNodeWithText("Please say whether to change, remove, or restore the previous item.").assertIsDisplayed()
        composeRule.onNodeWithText("Got it").performClick()
        composeRule.onAllNodesWithText("Sugar").assertCountEquals(0)
    }

    @Test fun unpricedDraftCanBeSavedButCannotBeSharedAsAReceipt() {
        val itemName = "Unpriced rice phase 1c"
        val savedNotice = "Bill saved on this device."
        val priceNotice = "Confirm a seller price for $itemName before sharing the receipt."

        composeRule.onNodeWithText("New bill").performClick()
        composeRule.onNodeWithText("Item name · free text").performScrollTo().performTextInput(itemName)
        composeRule.onNodeWithText("Add item").performScrollTo().performClick()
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
