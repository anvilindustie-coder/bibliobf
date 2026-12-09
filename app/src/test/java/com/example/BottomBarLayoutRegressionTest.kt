package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.example.ui.components.BibliobfBottomBar
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class BottomBarLayoutRegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun bottomBar_staysCompactAtBottomOfScaffoldAndDoesNotCoverContent() {
        composeRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    bottomBar = {
                        BibliobfBottomBar(
                            currentRoute = "home",
                            onNavigate = {}
                        )
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .testTag("main_content_box"),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Text(
                            text = "BiblioBF Accueil",
                            modifier = Modifier.testTag("home_header_marker")
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("home_header_marker").assertIsDisplayed()
        composeRule.onNodeWithTag("bibliobf_bottom_bar").assertIsDisplayed()

        val barBounds = composeRule.onNodeWithTag("bibliobf_bottom_bar").getUnclippedBoundsInRoot()
        val barHeight = barBounds.bottom - barBounds.top

        // Must stay compact around 64dp..110dp, never stretching across the entire 891dp viewport
        assertTrue(
            "BibliobfBottomBar stretched abnormally: height=$barHeight",
            barHeight >= 60.dp && barHeight <= 110.dp
        )
        // Must sit at the bottom of the 891dp screen, not floating in the middle (~400dp)
        assertTrue(
            "BibliobfBottomBar is not anchored near bottom: top=${barBounds.top}, bottom=${barBounds.bottom}",
            barBounds.top > 750.dp
        )

        val contentBounds = composeRule.onNodeWithTag("main_content_box").getUnclippedBoundsInRoot()
        assertTrue(
            "Main content height collapsed: height=${contentBounds.bottom - contentBounds.top}",
            (contentBounds.bottom - contentBounds.top) > 700.dp
        )
    }
}
