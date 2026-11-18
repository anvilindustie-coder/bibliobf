package com.example

import com.example.util.QuizEligibilityHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QuizEligibilityHelperTest {

    @Test
    fun excludesExamPapersHomeworkAndNovels() {
        assertFalse(QuizEligibilityHelper.isEligibleMetadata("Sujet", "Sujet de Mathématiques BAC D 2024"))
        assertFalse(QuizEligibilityHelper.isEligibleMetadata("Devoir", "Devoir surveillé n°2 Physique-Chimie"))
        assertFalse(QuizEligibilityHelper.isEligibleMetadata("Examen Blanc", "BEPC Blanc SVT 2025"))
        assertFalse(QuizEligibilityHelper.isEligibleMetadata("Corrigé", "Corrigé type Français 3e"))
        assertFalse(QuizEligibilityHelper.isEligibleMetadata("Exercices", "Série d'exercices sur les équations"))
        assertFalse(QuizEligibilityHelper.isEligibleMetadata("Roman", "L'Enfant Noir de Camara Laye"))
        assertFalse(QuizEligibilityHelper.isEligibleMetadata("Cours", "Sujet d'entraînement type BAC"))
        assertFalse(QuizEligibilityHelper.isEligibleMetadata("Fiche", "Fiche d'exercices de géométrie"))
    }

    @Test
    fun allowsLessonCourseAndRevisionContent() {
        assertTrue(QuizEligibilityHelper.isEligibleMetadata("Cours", "Cours complet sur les fonctions dérivées"))
        assertTrue(QuizEligibilityHelper.isEligibleMetadata("Fiche", "Fiche de révision sur la génétique"))
        assertTrue(QuizEligibilityHelper.isEligibleMetadata("Livre", "Manuel de Sciences de la Vie et de la Terre 3e"))
        assertTrue(QuizEligibilityHelper.isEligibleMetadata("Résumé", "Synthèse d'Histoire du Burkina Faso"))
    }

    @Test
    fun extractCleanSampleBodyTextIgnoresMetadataFallback() {
        val desc = "Cours sur la photosynthèse et la respiration cellulaire en Terminale D."
        val fallbackJson = """
            [{"pageNumber":1,"sectionHeader":"SVT • Terminale D","title":"La photosynthèse","textBody":"$desc","notesFooter":"Document partagé par Prof sur BiblioBF"}]
        """.trimIndent()
        assertEquals("", QuizEligibilityHelper.extractCleanSampleBodyText(fallbackJson, desc))

        val richLessonJson = """
            [{"pageNumber":2,"textBody":"La photosynthèse se déroule dans les chloroplastes des cellules végétales en deux phases complémentaires : la phase photochimique dépendante de la lumière et le cycle de Calvin qui fixe le dioxyde de carbone."}]
        """.trimIndent()
        val extracted = QuizEligibilityHelper.extractCleanSampleBodyText(richLessonJson, desc)
        assertTrue(extracted.contains("chloroplastes"))
        assertTrue(extracted.contains("cycle de Calvin"))
    }
}
