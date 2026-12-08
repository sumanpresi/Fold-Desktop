package com.folddesk.os

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

class DesktopWorkspaceUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun desktopShellStartsOpensStartMenuAndWindowOverview() {
        composeRule.onNodeWithContentDescription("Start Menu").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Start Menu").performClick()
        composeRule.onNodeWithText("File Explorer").assertIsDisplayed()
        composeRule.onNodeWithText("File Explorer").performClick()
        composeRule.onNodeWithContentDescription("Adaptive grid layout").performClick()
        composeRule.onNodeWithContentDescription("Window overview").performClick()
        composeRule.onNodeWithText("Done").performClick()
    }
}
