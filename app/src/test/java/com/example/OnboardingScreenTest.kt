package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.ui.screens.onboarding.WelcomeScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.ThemeState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class OnboardingScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var prevReduceAnimations = false

    @Before
    fun setUp() {
        prevReduceAnimations = ThemeState.reduceAnimations
        ThemeState.reduceAnimations = true
    }

    @After
    fun tearDown() {
        ThemeState.reduceAnimations = prevReduceAnimations
    }

    @Test
    fun onboardingFlow_navigatesAcrossAllFourScreensAndRedirectsToSignUp() {
        var navigatedToAuth = false
        var signUpFlag = false

        composeRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                WelcomeScreen(
                    onNavigateToAuth = { isSignUp ->
                        navigatedToAuth = true
                        signUpFlag = isSignUp
                    }
                )
            }
        }

        // Écran 1 : Bienvenue, pas de bouton Retour, 4 catégories, Continuer
        composeRule.onNodeWithTag("onboarding_container").assertIsDisplayed()
        composeRule.onNodeWithText("+1 000 000 de cours et sujets, toujours avec vous").assertIsDisplayed()
        composeRule.onNodeWithText("Cours").assertIsDisplayed()
        composeRule.onNodeWithText("Sujets").assertIsDisplayed()
        composeRule.onNodeWithText("Examens & Corrigés").assertIsDisplayed()
        composeRule.onNodeWithText("Romans").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_back_button").assertDoesNotExist()

        // Écran 2 : Assistant pédagogique + Retour visible
        composeRule.onNodeWithTag("onboarding_next_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Votre assistant pédagogique intelligent").assertIsDisplayed()
        composeRule.onNodeWithText("Explications des cours").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_back_button").assertIsDisplayed()

        // Écran 3 : Apprendre autrement + 4 fonctionnalités
        composeRule.onNodeWithTag("onboarding_next_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Apprendre autrement").assertIsDisplayed()
        composeRule.onNodeWithText("Astuces intelligentes").assertIsDisplayed()
        composeRule.onNodeWithText("Quiz interactifs").assertIsDisplayed()
        composeRule.onNodeWithText("Flashcards").assertIsDisplayed()
        composeRule.onNodeWithText("Méthodes de travail").assertIsDisplayed()

        // Écran 4 : Communauté + Commencer
        composeRule.onNodeWithTag("onboarding_next_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Rejoignez la communauté BiblioBF").assertIsDisplayed()
        composeRule.onNodeWithText("Commencer").assertIsDisplayed()

        // Retour vers l'écran 3 fonctionne
        composeRule.onNodeWithTag("onboarding_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Apprendre autrement").assertIsDisplayed()

        // Retour sur l'écran 4 puis clic sur Commencer -> inscription
        composeRule.onNodeWithTag("onboarding_next_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("onboarding_next_button").performClick()
        composeRule.waitForIdle()

        assertTrue(navigatedToAuth)
        assertEquals(true, signUpFlag)
    }

    @Test
    @Config(qualifiers = "w320dp-h533dp")
    fun onboardingCompactPhone_rendersAllCategoriesAndBottomButtonsCleanly() {
        composeRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                WelcomeScreen(onNavigateToAuth = {})
            }
        }

        composeRule.onNodeWithTag("onboarding_next_button").assertIsDisplayed()
        composeRule.onNodeWithText("Examens & Corrigés").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Romans").performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w840dp-h420dp")
    fun onboardingWideShortLandscape_adaptsSlidesAndKeepsControlsVisible() {
        composeRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                WelcomeScreen(onNavigateToAuth = {})
            }
        }

        composeRule.onNodeWithTag("onboarding_skip_button").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_next_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Votre assistant pédagogique intelligent").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_back_button").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_next_button").assertIsDisplayed()
    }

    @Test
    fun onboardingSkipButton_redirectsDirectlyToSignUp() {
        var navigatedToAuth = false
        var signUpFlag = false

        composeRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                WelcomeScreen(
                    onNavigateToAuth = { isSignUp ->
                        navigatedToAuth = true
                        signUpFlag = isSignUp
                    }
                )
            }
        }

        composeRule.onNodeWithTag("onboarding_skip_button").performClick()
        composeRule.waitForIdle()

        assertTrue(navigatedToAuth)
        assertEquals(true, signUpFlag)
    }
}
