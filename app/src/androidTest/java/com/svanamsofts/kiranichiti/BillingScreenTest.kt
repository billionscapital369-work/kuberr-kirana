package com.svanamsofts.kiranichiti

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import org.junit.Rule
import org.junit.Before
import org.junit.Test

class BillingScreenTest {
    @get:Rule val composeRule = createAndroidComposeRule<MainActivity>()

    @Before fun selectEnglishForStableUiAssertions() {
        composeRule.onNodeWithText("English").performClick()
    }

    private fun openNewBill() {
        composeRule.onNodeWithText("New bill").performScrollTo().performClick()
    }

    @Test fun permanentDeveloperFooterAndFourApplicationPagesAreVisible() {
        composeRule.onNodeWithText("Developer: www.svanamsofts.com | Vijayapur | 6360953674").assertIsDisplayed()
        listOf("Sell", "Print", "Bills", "Settings").forEach { composeRule.onNodeWithText(it).assertIsDisplayed() }
    }

    @Test fun sellingScreenShowsLanguageTabsHorizontalTableAndPrimaryActions() {
        composeRule.onNodeWithText("ಕನ್ನಡ").assertIsDisplayed()
        composeRule.onNodeWithText("हिन्दी").assertIsDisplayed()
        composeRule.onNodeWithText("English").assertIsDisplayed()
        listOf("Item", "Qty", "Rate", "Total").forEach { composeRule.onNodeWithText(it).assertIsDisplayed() }
        composeRule.onNodeWithText("ಕನ್ನಡ").performClick()
        listOf("ವಸ್ತು", "ಪ್ರಮಾಣ", "ದರ", "ಒಟ್ಟು").forEach { composeRule.onNodeWithText(it).assertIsDisplayed() }
        composeRule.onNodeWithText("Item 1").assertExists()
        composeRule.onNodeWithText("SAVE BILL").assertIsDisplayed()
        composeRule.onNodeWithText("WHATSAPP SHARE").assertIsDisplayed()
        composeRule.onNodeWithText("Checkout").assertIsDisplayed()
    }

    @Test fun kannadaIsInitialVoiceChoiceAndEnglishVoiceExplainsItsUnavailableModel() {
        openNewBill()
        composeRule.onNodeWithText("✓ ಕನ್ನಡ").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("English voice").performScrollTo().performClick()
        composeRule.onNodeWithText("English offline voice model is not installed. Kannada and Hindi remain available.").assertIsDisplayed()
        composeRule.onAllNodesWithText("Voice entry is not available yet in the app.").assertCountEquals(0)
    }

    @Test fun reviewedVoiceTextAppearsInlineAndAddsAnUnpricedRowOnlyAfterAccept() {
        openNewBill()
        composeRule.onNodeWithText("Latest transcript (editable)").performScrollTo().performTextInput("add three kg Sugar")
        composeRule.onNodeWithText("Use transcript").performScrollTo().performClick()
        composeRule.onNodeWithText("Recognized Sugar").assertIsDisplayed()
        composeRule.onNodeWithText("✓ Accept").performClick()
        composeRule.onNodeWithText("Add item").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Item added. Seller-confirmed rate is required before checkout.").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Sugar").assertIsDisplayed()
        composeRule.onNodeWithText("3 kg").assertIsDisplayed()
        composeRule.onAllNodesWithText("PRICE REQUIRED").assertExists()
    }

    @Test fun productOnlyVoiceTextCanBeConfirmedBeforeQuantityEntry() {
        openNewBill()
        composeRule.onNodeWithText("Latest transcript (editable)").performScrollTo().performTextInput("Sugar")
        composeRule.onNodeWithText("Use transcript").performScrollTo().performClick()
        composeRule.onNodeWithText("Recognized Sugar").assertIsDisplayed()
        composeRule.onNodeWithText("✓ Accept").performClick()
        composeRule.onNodeWithText("Qty").assertIsDisplayed()
        composeRule.onAllNodesWithText("Add item").assertExists()
    }

    @Test fun ambiguousPreviousItemTextRequestsClarificationWithoutChangingBill() {
        openNewBill()
        composeRule.onNodeWithText("Latest transcript (editable)").performScrollTo().performTextInput("previous item")
        composeRule.onNodeWithText("Use transcript").performScrollTo().performClick()
        composeRule.onNodeWithText("Clarification needed").assertIsDisplayed()
        composeRule.onNodeWithText("Please say whether to change, remove, or restore the previous item.").assertIsDisplayed()
        composeRule.onNodeWithText("Got it").performClick()
        composeRule.onAllNodesWithText("Sugar").assertCountEquals(0)
    }

    @Test fun unpricedRowsCannotBeSharedAsReceipts() {
        val itemName = "Unpriced rice phase 1c"
        val priceNotice = "Confirm a seller price for $itemName before sharing the receipt."

        openNewBill()
        composeRule.onNodeWithText("Item 1").performScrollTo().performTextInput(itemName)
        composeRule.onNodeWithText("Qty").performScrollTo().performTextInput("1")
        composeRule.onNodeWithText("Unit").performClick()
        composeRule.onNodeWithText("pc").performClick()
        composeRule.onNodeWithText("Add item").performClick()
        composeRule.onNodeWithText("WHATSAPP SHARE").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText(priceNotice).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(priceNotice).assertIsDisplayed()
    }

    @Test fun printPageContainsReceiptAndPrinterWorkflow() {
        composeRule.onNodeWithText("Print").performClick()
        composeRule.onNodeWithText("PDF receipts and Bluetooth printing").assertIsDisplayed()
    }

    @Test fun sellerCanSaveAndReuseAnExplicitCatalogueProduct() {
        composeRule.onNodeWithText("Settings").performClick()
        composeRule.onNodeWithText("Product name").performTextInput("CI Test Rice")
        composeRule.onNodeWithText("Unit: pc").performClick()
        composeRule.onNodeWithText("kg").performClick()
        composeRule.onNodeWithText("Default rate ₹").performTextInput("12.50")
        composeRule.onNodeWithText("Save").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Product saved in the catalogue.").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithText("Sell").performClick()
        composeRule.onNodeWithText("Item 1").performTextInput("CI Test Rice")
        composeRule.onNodeWithText("CI Test Rice · kg · ₹12.50").performClick()
        composeRule.onNodeWithText("Qty").assertIsDisplayed()
    }
}
