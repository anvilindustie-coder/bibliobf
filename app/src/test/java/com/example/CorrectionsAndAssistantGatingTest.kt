package com.example

import com.example.data.ai.AiEducationalTutor
import com.example.data.model.CorrectionJsonHelper
import com.example.data.model.DocumentCorrectionItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CorrectionsAndAssistantGatingTest {

    @Test
    fun `explicit image gating stays silent for regular educational questions`() {
        assertFalse(AiEducationalTutor.isExplicitImageRequest("Calculer P = U × I et rendement électrique"))
        assertFalse(AiEducationalTutor.isExplicitImageRequest("Explique-moi le théorème de Pythagore"))
        assertFalse(AiEducationalTutor.isExplicitImageRequest("Analyse cette photo et résous l'exercice"))
        assertFalse(AiEducationalTutor.isExplicitImageRequest("Donne-moi des astuces pour bien réviser"))
    }

    @Test
    fun `explicit image gating enables Google Images only when user asks for an image`() {
        assertTrue(AiEducationalTutor.isExplicitImageRequest("Montre-moi une image du Burkina Faso"))
        assertTrue(AiEducationalTutor.isExplicitImageRequest("mon5re mo8 limage du president du Burkina"))
        assertTrue(AiEducationalTutor.isExplicitImageRequest("photo d'Alassane Ouattara"))
        assertTrue(AiEducationalTutor.isExplicitImageRequest("Affiche le schéma du cœur humain"))
    }

    @Test
    fun `multi-corrections JSON and cloud keywords marker roundtrip cleanly`() {
        val original = listOf(
            DocumentCorrectionItem(
                id = "corr_pdf_1",
                title = "Corrigé officiel PDF",
                type = "PDF",
                pdfUrl = "https://example.org/corr1.pdf",
                localPdfId = "doc_1_corr_1",
                pageCount = 4
            ),
            DocumentCorrectionItem(
                id = "corr_img_2",
                title = "Corrigé manuscrit",
                type = "IMAGES",
                imagePaths = listOf("/data/local/p1.jpg", "/data/local/p2.jpg"),
                pageCount = 2
            )
        )

        val serialized = CorrectionJsonHelper.serializeCorrections(original)
        assertNotNull(serialized)

        val encodedKeywords = CorrectionJsonHelper.encodeIntoKeywords("Physique BEP1 rendement", serialized)
        assertTrue(encodedKeywords.contains("Physique BEP1 rendement"))

        val (cleanKeywords, extractedJson) = CorrectionJsonHelper.extractFromKeywords(encodedKeywords)
        assertEquals("Physique BEP1 rendement", cleanKeywords)
        assertEquals(serialized, extractedJson)

        val parsed = CorrectionJsonHelper.parseCorrections(extractedJson)
        assertEquals(2, parsed.size)
        assertTrue(parsed[0].isPdf)
        assertEquals("Corrigé officiel PDF", parsed[0].title)
        assertEquals("doc_1_corr_1", parsed[0].localPdfId)
        assertFalse(parsed[1].isPdf)
        assertEquals(2, parsed[1].imagePaths.size)
    }
}
