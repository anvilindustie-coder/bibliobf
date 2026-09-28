package com.example.util

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.Log
import com.example.data.model.DocumentEntity
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

object PdfGeneratorHelper {
    private const val TAG = "PdfGeneratorHelper"
    private const val PAGE_WIDTH = 595 // Standard A4 width in points (72 dpi)
    private const val PAGE_HEIGHT = 842 // Standard A4 height in points (72 dpi)

    /**
     * Generates a high-quality pedagogical PDF document conforming to Burkina Faso MENAPLN format.
     */
    fun generateDocumentPdf(context: Context, doc: DocumentEntity, targetFile: File): Boolean {
        var pdfDocument: PdfDocument? = null
        return try {
            targetFile.parentFile?.mkdirs()
            pdfDocument = PdfDocument()

            val pagesData = parsePagesJson(doc)
            val totalPages = pagesData.size.coerceAtLeast(1)

            for (i in 0 until totalPages) {
                val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, i + 1).create()
                val page = pdfDocument.startPage(pageInfo)
                val canvas = page.canvas

                val pageJson = if (i < pagesData.size) pagesData[i] else null
                renderPageContent(canvas, doc, pageJson, i + 1, totalPages)

                pdfDocument.finishPage(page)
            }

            FileOutputStream(targetFile).use { out ->
                pdfDocument.writeTo(out)
                out.flush()
            }
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Error generating PDF for ${doc.id}: ${t.message}", t)
            false
        } finally {
            try {
                pdfDocument?.close()
            } catch (_: Throwable) {}
        }
    }

    private fun parsePagesJson(doc: DocumentEntity): List<JSONObject> {
        val list = mutableListOf<JSONObject>()
        val rawJson = (doc.pdfSamplePagesJson ?: "").trim()
        if (rawJson.isNotBlank() && rawJson.startsWith("[")) {
            try {
                val array = JSONArray(rawJson)
                for (i in 0 until array.length()) {
                    list.add(array.getJSONObject(i))
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to parse pdfSamplePagesJson for doc ${doc.id}: ${e.message}")
            }
        }
        if (list.isEmpty()) {
            val cat = (doc.category ?: "Général").uppercase()
            val grade = (doc.gradeLevel ?: "3e").uppercase()
            val subject = doc.subject ?: "Matière"
            val title = doc.title ?: "Document pédagogique"
            val desc = if (!doc.description.isNullOrBlank()) doc.description else "Document d'étude conforme au programme national d'enseignement du Burkina Faso."

            // Page 1: Énoncé / Cours
            val p1 = JSONObject().apply {
                put("pageNumber", 1)
                put("sectionHeader", "$cat • $grade • $subject")
                put("title", title)
                put("textBody", desc)
                put("exercises", JSONArray().apply {
                    put(JSONObject().apply {
                        put("number", "PARTIE I : QUESTIONS DE COURS & DÉFINITIONS")
                        put("points", "06 Points")
                        put("instructions", "Répondez avec clarté et concision selon les normes pédagogiques officielles.")
                        put("questions", JSONArray().apply {
                            put("1. Définir les concepts fondamentaux abordés dans ce document.")
                            put("2. Énoncer les règles et formules principales relatives au sujet.")
                            put("3. Illustrer à l'aide d'un exemple précis et contextualisé au Burkina Faso.")
                        })
                        put("solutionPreview", "Veiller à la précision du vocabulaire et à la justification rigoureuse.")
                    })
                })
            }
            list.add(p1)

            // Page 2: Application / Exercices
            val p2 = JSONObject().apply {
                put("pageNumber", 2)
                put("sectionHeader", "$subject • APPLICATION PRATIQUE")
                put("title", "Exercices d'évaluation & Résolution")
                put("textBody", "Cette section permet de tester la maîtrise des compétences et la capacité de raisonnement méthodique.")
                put("exercises", JSONArray().apply {
                    put(JSONObject().apply {
                        put("number", "PARTIE II : PROBLÈME OU ÉTUDE DE CAS")
                        put("points", "14 Points")
                        put("instructions", "Lisez attentivement l'énoncé. Toute démarche logique et bien rédigée sera valorisée.")
                        put("questions", JSONArray().apply {
                            put("1. Analyser la situation-problème et identifier les données utiles.")
                            put("2. Proposer une démarche de résolution pas-à-pas.")
                            put("3. Conclure en interprétant les résultats obtenus de façon critique.")
                        })
                        put("solutionPreview", "Structure de réponse : Hypothèse -> Démonstration -> Conclusion chiffrée ou argumentée.")
                    })
                })
            }
            list.add(p2)
        }
        return list
    }

    private fun renderPageContent(
        canvas: Canvas,
        doc: DocumentEntity,
        pageJson: JSONObject?,
        currentPage: Int,
        totalPages: Int
    ) {
        // 1. Draw Page Background
        val bgPaint = Paint().apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), PAGE_HEIGHT.toFloat(), bgPaint)

        // 2. Official Burkina Faso MENAPLN Header
        val headerPaint = Paint().apply {
            isAntiAlias = true
        }

        // Top green and red decorative stripe
        headerPaint.color = Color.rgb(0, 158, 73) // Burkina Green
        canvas.drawRect(30f, 20f, PAGE_WIDTH / 2f, 24f, headerPaint)
        headerPaint.color = Color.rgb(239, 43, 45) // Burkina Red
        canvas.drawRect(PAGE_WIDTH / 2f, 20f, PAGE_WIDTH - 30f, 24f, headerPaint)

        // Left Header: Ministère
        val textPaint = TextPaint().apply {
            isAntiAlias = true
            color = Color.rgb(30, 41, 59)
        }

        textPaint.textSize = 8.5f
        textPaint.isFakeBoldText = true
        canvas.drawText("BURKINA FASO", 35f, 40f, textPaint)
        textPaint.textSize = 7.5f
        textPaint.isFakeBoldText = false
        canvas.drawText("Un Peuple - Un But - Une Foi", 35f, 52f, textPaint)
        textPaint.textSize = 7f
        canvas.drawText("MINISTÈRE DE L'ÉDUCATION NATIONALE", 35f, 64f, textPaint)
        canvas.drawText("MENAPLN • DIRECTION DES EXAMENS", 35f, 74f, textPaint)

        // Right Header: Session / Examen
        textPaint.textSize = 8.5f
        textPaint.isFakeBoldText = true
        val catName = (doc.category ?: "EXAMEN").uppercase()
        val sessionText = "$catName • SESSION ${doc.year}"
        val sessionWidth = textPaint.measureText(sessionText)
        canvas.drawText(sessionText, (PAGE_WIDTH - 35f - sessionWidth).coerceAtLeast(35f), 40f, textPaint)

        textPaint.textSize = 7.5f
        textPaint.isFakeBoldText = false
        val tourText = "${doc.sessionTour ?: "1er Tour"} • ${doc.gradeLevel ?: ""}"
        val tourWidth = textPaint.measureText(tourText)
        canvas.drawText(tourText, (PAGE_WIDTH - 35f - tourWidth).coerceAtLeast(35f), 52f, textPaint)

        val coeffText = (doc.durationOrCoeff ?: "Durée: 2h00 • Coeff: 3").takeIf { it.isNotBlank() } ?: "Programme National"
        val coeffWidth = textPaint.measureText(coeffText)
        canvas.drawText(coeffText, (PAGE_WIDTH - 35f - coeffWidth).coerceAtLeast(35f), 64f, textPaint)

        // Horizontal Separator
        headerPaint.color = Color.rgb(203, 213, 225)
        headerPaint.strokeWidth = 1f
        canvas.drawLine(35f, 85f, PAGE_WIDTH - 35f, 85f, headerPaint)

        // 3. Document Title Box (Only on page 1, or compact header on subsequent pages)
        var currentY = 105f

        val sectionHeader = pageJson?.optString("sectionHeader", "") ?: ""
        if (sectionHeader.isNotBlank()) {
            val badgeBg = Paint().apply {
                color = Color.rgb(238, 242, 255)
                style = Paint.Style.FILL
            }
            val badgeBorder = Paint().apply {
                color = Color.rgb(199, 210, 254)
                style = Paint.Style.STROKE
                strokeWidth = 1f
            }
            val badgeRect = RectF(35f, currentY - 14f, PAGE_WIDTH - 35f, currentY + 12f)
            canvas.drawRoundRect(badgeRect, 6f, 6f, badgeBg)
            canvas.drawRoundRect(badgeRect, 6f, 6f, badgeBorder)

            textPaint.textSize = 9.5f
            textPaint.isFakeBoldText = true
            textPaint.color = Color.rgb(67, 56, 202) // Indigo
            canvas.drawText(sectionHeader, 45f, currentY + 3f, textPaint)
            currentY += 28f
        }

        // Title
        val pageTitle = pageJson?.optString("title", doc.title) ?: doc.title
        textPaint.textSize = 13.5f
        textPaint.isFakeBoldText = true
        textPaint.color = Color.rgb(15, 23, 42)

        val titleLayout = StaticLayout.Builder.obtain(
            pageTitle, 0, pageTitle.length, textPaint, PAGE_WIDTH - 70
        ).setAlignment(Layout.Alignment.ALIGN_NORMAL).build()

        canvas.save()
        canvas.translate(35f, currentY)
        titleLayout.draw(canvas)
        canvas.restore()
        currentY += titleLayout.height + 15f

        // 4. Main Body Text
        val bodyText = pageJson?.optString("textBody", "") ?: ""
        if (bodyText.isNotBlank()) {
            textPaint.textSize = 10f
            textPaint.isFakeBoldText = false
            textPaint.color = Color.rgb(51, 65, 85)

            val bodyLayout = StaticLayout.Builder.obtain(
                bodyText, 0, bodyText.length, textPaint, PAGE_WIDTH - 70
            ).setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(3f, 1f).build()

            canvas.save()
            canvas.translate(35f, currentY)
            bodyLayout.draw(canvas)
            canvas.restore()
            currentY += bodyLayout.height + 16f
        }

        // 5. Exercises / Questions / Solutions list
        val exercisesArray = pageJson?.optJSONArray("exercises")
        if (exercisesArray != null && exercisesArray.length() > 0) {
            for (j in 0 until exercisesArray.length()) {
                val exObj = exercisesArray.optJSONObject(j) ?: continue
                val exNumber = exObj.optString("number", "EXERCICE")
                val exPoints = exObj.optString("points", "")
                val instructions = exObj.optString("instructions", "")
                val solutionPreview = exObj.optString("solutionPreview", "")

                // Exercise Header Bar
                val exBgPaint = Paint().apply {
                    color = Color.rgb(241, 245, 249)
                    style = Paint.Style.FILL
                }
                val exRect = RectF(35f, currentY, PAGE_WIDTH - 35f, currentY + 20f)
                canvas.drawRoundRect(exRect, 4f, 4f, exBgPaint)

                textPaint.textSize = 9.5f
                textPaint.isFakeBoldText = true
                textPaint.color = Color.rgb(15, 23, 42)
                canvas.drawText(exNumber, 42f, currentY + 14f, textPaint)

                if (exPoints.isNotBlank()) {
                    textPaint.textSize = 8.5f
                    textPaint.color = Color.rgb(100, 116, 139)
                    val pWidth = textPaint.measureText(exPoints)
                    canvas.drawText(exPoints, PAGE_WIDTH - 42f - pWidth, currentY + 14f, textPaint)
                }
                currentY += 26f

                // Instructions
                if (instructions.isNotBlank()) {
                    textPaint.textSize = 9.5f
                    textPaint.isFakeBoldText = false
                    textPaint.color = Color.rgb(30, 41, 59)
                    val instLayout = StaticLayout.Builder.obtain(
                        instructions, 0, instructions.length, textPaint, PAGE_WIDTH - 76
                    ).setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(2.5f, 1f).build()

                    canvas.save()
                    canvas.translate(42f, currentY)
                    instLayout.draw(canvas)
                    canvas.restore()
                    currentY += instLayout.height + 8f
                }

                // Questions list
                val qArray = exObj.optJSONArray("questions")
                if (qArray != null) {
                    for (k in 0 until qArray.length()) {
                        val qText = qArray.optString(k, "")
                        if (qText.isNotBlank()) {
                            textPaint.textSize = 9f
                            textPaint.color = Color.rgb(51, 65, 85)
                            val qLayout = StaticLayout.Builder.obtain(
                                qText, 0, qText.length, textPaint, PAGE_WIDTH - 84
                            ).setAlignment(Layout.Alignment.ALIGN_NORMAL).build()

                            canvas.save()
                            canvas.translate(46f, currentY)
                            qLayout.draw(canvas)
                            canvas.restore()
                            currentY += qLayout.height + 6f
                        }
                    }
                }

                // Solution Preview / Barème
                if (solutionPreview.isNotBlank()) {
                    val solBg = Paint().apply {
                        color = Color.rgb(240, 253, 244) // Light green
                        style = Paint.Style.FILL
                    }
                    val solBorder = Paint().apply {
                        color = Color.rgb(187, 247, 208)
                        style = Paint.Style.STROKE
                        strokeWidth = 1f
                    }
                    val solLayout = StaticLayout.Builder.obtain(
                        "Corrigé / Indications : $solutionPreview", 0, ("Corrigé / Indications : $solutionPreview").length,
                        TextPaint().apply {
                            textSize = 8.5f
                            color = Color.rgb(22, 101, 52)
                        },
                        PAGE_WIDTH - 90
                    ).build()

                    val solRect = RectF(42f, currentY, PAGE_WIDTH - 42f, currentY + solLayout.height + 12f)
                    canvas.drawRoundRect(solRect, 4f, 4f, solBg)
                    canvas.drawRoundRect(solRect, 4f, 4f, solBorder)

                    canvas.save()
                    canvas.translate(48f, currentY + 6f)
                    solLayout.draw(canvas)
                    canvas.restore()
                    currentY += solLayout.height + 18f
                }
                currentY += 8f
            }
        }

        // 6. Page Footer
        val footerPaint = Paint().apply {
            color = Color.rgb(203, 213, 225)
            strokeWidth = 0.8f
        }
        canvas.drawLine(35f, PAGE_HEIGHT - 38f, PAGE_WIDTH - 35f, PAGE_HEIGHT - 38f, footerPaint)

        val footerNotes = pageJson?.optString("notesFooter", "BiblioBF • Bibliothèque Scolaire & Annales Numériques")
            ?: "BiblioBF • Bibliothèque Scolaire & Annales Numériques"
        textPaint.textSize = 7.5f
        textPaint.isFakeBoldText = false
        textPaint.color = Color.rgb(100, 116, 139)
        canvas.drawText(footerNotes, 35f, PAGE_HEIGHT - 24f, textPaint)

        val pageNumberText = "Page $currentPage / $totalPages"
        val pageNumWidth = textPaint.measureText(pageNumberText)
        canvas.drawText(pageNumberText, PAGE_WIDTH - 35f - pageNumWidth, PAGE_HEIGHT - 24f, textPaint)
    }
}
