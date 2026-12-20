package com.ni6hant.camera_to_pdf.ui.home

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ni6hant.camera_to_pdf.ui.theme.CameraToPdfTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun showsPrimaryActionsAndTriggersNavigation() {
        var newScanClicked = false
        var libraryClicked = false
        composeRule.setContent {
            CameraToPdfTheme {
                HomeScreen(
                    onNewScan = { newScanClicked = true },
                    onOpenLibrary = { libraryClicked = true }
                )
            }
        }
        composeRule.onNodeWithText("New scan").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Documents").assertIsDisplayed().performClick()
        assertTrue(newScanClicked)
        assertTrue(libraryClicked)
    }
}
