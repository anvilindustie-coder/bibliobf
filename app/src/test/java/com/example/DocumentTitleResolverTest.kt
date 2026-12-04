package com.example

import com.example.data.model.DocumentEntity
import com.example.util.DocumentTitleResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DocumentTitleResolverTest {

    @Test
    fun detectsGenericAndTruncatedTitles() {
        assertTrue(DocumentTitleResolver.isGenericTitle("Fiche d'exercices"))
        assertTrue(DocumentTitleResolver.isGenericTitle("FICHE D'EXERCICES (3e)"))
        assertTrue(DocumentTitleResolver.isGenericTitle("Fiche d'exer..."))
        assertTrue(DocumentTitleResolver.isGenericTitle("Cours"))
        assertTrue(DocumentTitleResolver.isGenericTitle("Document"))
        assertTrue(DocumentTitleResolver.isGenericTitle("doc_173920144"))
        assertTrue(DocumentTitleResolver.isGenericTitle("TP"))

        assertFalse(DocumentTitleResolver.isGenericTitle("Cours complet sur les fonctions dérivées"))
        assertFalse(DocumentTitleResolver.isGenericTitle("Sujet de Mathématiques BEPC 2024.pdf"))
        assertFalse(DocumentTitleResolver.isGenericTitle("Théorème de Thalès et applications"))
    }

    @Test
    fun resolvesGenericExerciseTitleUsingTopicSubjectAndGrade() {
        val doc = DocumentEntity(
            id = "doc_1",
            title = "Fiche d'exercices",
            description = "Série d'applications sur le théorème de Thalès et les triangles semblables.",
            subject = "Mathématiques (MTHS)",
            gradeLevel = "3e",
            docType = "Exercices",
            contentKeywords = "thales geometrie"
        )

        val resolved = DocumentTitleResolver.resolveDisplayTitle(doc)
        assertFalse(DocumentTitleResolver.isGenericTitle(resolved))
        assertTrue(resolved.contains("Exercices"))
        assertTrue(resolved.contains("Mathématiques"))
        assertTrue(resolved.contains("Thalès"))
        assertTrue(resolved.contains("3e"))
    }

    @Test
    fun prefersAuthenticInternalSampleHeadingOverGenericTitle() {
        val doc = DocumentEntity(
            id = "doc_2",
            title = "Cours",
            description = "Support de révision",
            subject = "SVT",
            gradeLevel = "Terminale",
            docType = "Cours",
            pdfSamplePagesJson = """
                [{"pageNumber":1,"title":"La division cellulaire : Mitose et Méiose","textBody":"Déroulement détaillé des phases..."}]
            """.trimIndent()
        )

        val resolved = DocumentTitleResolver.resolveDisplayTitle(doc)
        assertTrue(resolved.contains("Mitose et Méiose"))
        assertTrue(resolved.contains("SVT"))
    }

    @Test
    fun recoversTitleFromCleanPdfUrlWhenMetadataMinimal() {
        val doc = DocumentEntity(
            id = "doc_3",
            title = "Document.pdf",
            description = "",
            subject = "Physique-Chimie",
            gradeLevel = "3e",
            docType = "Cours",
            pdfUrl = "https://cdn.example.org/files/lois_electricite_ohm.pdf"
        )

        val resolved = DocumentTitleResolver.resolveDisplayTitle(doc)
        assertFalse(DocumentTitleResolver.isGenericTitle(resolved))
        assertTrue(resolved.contains("Lois Electricite Ohm", ignoreCase = true))
        assertTrue(resolved.contains("3e"))
    }

    @Test
    fun preservesAlreadyInformativeTitleAndStripsExtension() {
        val resolved = DocumentTitleResolver.resolveDisplayTitle(
            rawTitle = "Sujet de Mathématiques BEPC 2024.pdf",
            subject = "Mathématiques",
            gradeLevel = "3e",
            docType = "Sujet",
            year = 2024
        )
        assertEquals("Sujet de Mathématiques BEPC 2024", resolved)
    }
}
