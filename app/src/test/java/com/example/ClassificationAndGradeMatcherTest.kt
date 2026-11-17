package com.example

import com.example.data.ai.AiDocClassifier
import com.example.data.model.DocumentEntity
import com.example.util.GradeMatcher
import com.example.util.OcrScannerHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ClassificationAndGradeMatcherTest {

    @Test
    fun `3e French exam wording does not falsely trigger Terminale 1ere CAP or Mane`() {
        val sampleText = """
            LYCÉE MUNICIPAL BAMBATA
            Devoir surveillé du 1er trimestre
            Classe de 3e
            Exercice 1 : Quel est le rôle de la semaine culturelle ?
            Soit le triangle ABC tel que l'élève soit capable de démontrer tout le théorème.
        """.trimIndent()

        val grades = OcrScannerHelper.extractGradesFromText(sampleText)
        assertEquals(listOf("3e"), grades)

        val school = OcrScannerHelper.extractSchoolFromText(sampleText)
        assertTrue("Expected school to mention Bambata, got: $school", school.contains("Bambata", ignoreCase = true))

        val analysis = AiDocClassifier().analyzeDocument(
            fileName = "Devoir_1er_trimestre.pdf",
            contentSample = sampleText
        )
        assertEquals("3e", analysis.gradeLevel)
        assertFalse(analysis.gradeLevel.contains("Terminale", ignoreCase = true))
        assertFalse(analysis.gradeLevel.contains("1ère", ignoreCase = true))
        assertFalse(analysis.gradeLevel.contains("CAP", ignoreCase = true))
    }

    @Test
    fun `extractGradesFromText and title detect C et D as two Terminale series`() {
        val gradesFromTitle = OcrScannerHelper.extractGradesFromTitle("Devoir de Maths C et D")
        assertEquals(listOf("Terminale C", "Terminale D"), gradesFromTitle)

        val grades1ere = OcrScannerHelper.extractGradesFromTitle("Composition Physique-Chimie 1ère C & D")
        assertEquals(listOf("1ère C", "1ère D"), grades1ere)

        val gradesCollege = OcrScannerHelper.extractGradesFromTitle("Devoir Français 3e et 4e")
        assertEquals(listOf("3e", "4e"), gradesCollege)

        val analysis = AiDocClassifier().analyzeDocument(
            fileName = "Devoir_Maths_C_et_D_2025.pdf",
            contentSample = "Épreuve de Mathématiques Séries C et D\nExercice 1 : Nombres complexes et intégrales."
        )
        assertEquals(listOf("Terminale C", "Terminale D"), analysis.gradeLevels)
        assertEquals("Terminale C • Terminale D", analysis.gradeLevel)
        assertEquals("Mathématiques (MTHS)", analysis.subject)
    }

    @Test
    fun `extractSchoolFromText detects standard Burkinabe school headers`() {
        val cegHeader = """
            Établissement : C.E.G. de Tanghin
            Classe : 4e
            Composition de SVT
        """.trimIndent()
        val collegeHeader = """
            Collège Moderne de Bobo-Dioulasso
            Année scolaire 2025-2026
            Épreuve de Français 3e
        """.trimIndent()

        assertTrue(OcrScannerHelper.extractSchoolFromText(cegHeader).contains("Tanghin", ignoreCase = true))
        assertTrue(OcrScannerHelper.extractSchoolFromText(collegeHeader).contains("Bobo", ignoreCase = true))
    }

    @Test
    fun `GradeMatcher matches multi-series documents for both Terminale C and D only`() {
        val multiSeriesDoc = DocumentEntity(
            id = "doc_cd_1",
            title = "Sujet de Mathématiques Terminale C et D",
            description = "Épreuve commune des séries C et D",
            subject = "Mathématiques",
            gradeLevel = "Terminale C • Terminale D",
            docType = "Sujet",
            category = "BAC Général",
            year = 2025,
            fileSizeFormatted = "1.2 Mo",
            pageCount = 4
        )

        assertTrue(GradeMatcher.isGradeStrictlyMatching(multiSeriesDoc, "Terminale C"))
        assertTrue(GradeMatcher.isGradeStrictlyMatching(multiSeriesDoc, "Terminale D"))
        assertTrue(GradeMatcher.matchesGrade(multiSeriesDoc, "Terminale C"))
        assertTrue(GradeMatcher.matchesGrade(multiSeriesDoc, "Terminale D"))

        assertFalse(GradeMatcher.isGradeStrictlyMatching(multiSeriesDoc, "Terminale A"))
        assertFalse(GradeMatcher.isGradeStrictlyMatching(multiSeriesDoc, "3e"))

        val collegeDoc = multiSeriesDoc.copy(
            id = "doc_3e_4e",
            title = "Devoir Français 3e et 4e",
            category = "BEPC",
            gradeLevel = "3e • 4e",
            subject = "Français"
        )
        assertTrue(GradeMatcher.isGradeStrictlyMatching(collegeDoc, "3e"))
        assertTrue(GradeMatcher.isGradeStrictlyMatching(collegeDoc, "4e"))
        assertFalse(GradeMatcher.isGradeStrictlyMatching(collegeDoc, "6e"))
    }

    @Test
    fun `GradeMatcher batch scoring 400 documents runs fast with precompiled regexes`() {
        val sampleDocs = (1..400).map { idx ->
            DocumentEntity(
                id = "perf_doc_$idx",
                title = when (idx % 4) {
                    0 -> "Devoir Maths Terminale C et D #$idx"
                    1 -> "Composition SVT 3e #$idx"
                    2 -> "Cours Électrotechnique BEP 1 #$idx"
                    else -> "Annales Physique 1ère D #$idx"
                },
                description = "Document scolaire #$idx",
                subject = "Mathématiques",
                gradeLevel = when (idx % 4) {
                    0 -> "Terminale C • Terminale D"
                    1 -> "3e"
                    2 -> "BEP 1"
                    else -> "1ère D"
                },
                docType = "Sujet",
                category = when (idx % 4) {
                    0 -> "BAC Général"
                    1 -> "BEPC"
                    2 -> "BEP"
                    else -> "BAC Général"
                },
                year = 2025,
                fileSizeFormatted = "1.0 Mo",
                pageCount = 4
            )
        }

        val startNs = System.nanoTime()
        val matched = sampleDocs.filter { GradeMatcher.isSameCycleOrGrade(it, "Terminale D", "D") }
        val scored = sampleDocs.map { it to GradeMatcher.calculateRelevanceScore(it, "Terminale D", "D", listOf("mathématiques")) }
            .sortedByDescending { it.second }
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

        assertEquals(200, matched.size)
        assertEquals(400, scored.size)
        assertTrue("Expected bulk matching+scoring <= 1500ms, took ${elapsedMs}ms", elapsedMs <= 1500L)
    }
}
