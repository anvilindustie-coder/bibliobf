package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.BibliobfDatabase
import com.example.data.seed.AstucesCatalogSeeder
import com.example.data.seed.AstucesCategories
import com.example.data.seed.parseRichAstuceContent
import com.example.ui.screens.learn.resolveAstuceDrawableRes
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AstucesCatalogTest {

    private lateinit var db: BibliobfDatabase

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, BibliobfDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun builtinCatalog_contains36UniqueIllustratedAstucesAcross6Categories() {
        val astuces = AstucesCatalogSeeder.getAllBuiltinAstuces()
        assertEquals(36, astuces.size)
        assertEquals(36, astuces.map { it.id }.toSet().size)
        assertEquals(36, astuces.mapNotNull { it.thumbnailUri }.toSet().size)

        // 6 exact categories, 6 articles each
        assertEquals(6, AstucesCategories.all.size)
        AstucesCategories.all.forEach { cat ->
            val inCat = astuces.filter { it.category == cat.title }
            assertEquals("Catégorie ${cat.title} doit contenir 6 astuces", 6, inCat.size)
            assertTrue(cat.themeSummary.isNotBlank())
            assertTrue(cat.targetPublic.isNotBlank())
        }

        // Strict ordering createdAt descending (astuce_01 first -> astuce_36 last)
        for (i in 0 until astuces.size - 1) {
            assertTrue(astuces[i].createdAt > astuces[i + 1].createdAt)
        }

        val forbiddenPhrases = listOf(
            "directives visuelles",
            "grands points",
            "grands pintes",
            "illustration :"
        )

        astuces.forEach { astuce ->
            // Thumbnail drawable must resolve to a valid R.drawable resource
            assertNotNull("Miniature manquante pour ${astuce.id}", resolveAstuceDrawableRes(astuce.thumbnailUri))
            assertTrue("Résumé manquant pour ${astuce.id}", astuce.contentSummary.length >= 60)
            assertTrue("Conseil à retenir manquant pour ${astuce.id}", astuce.bonusTip.isNotBlank())

            val keyPoints = JSONArray(astuce.keyPointsJson)
            assertTrue("Points clés insuffisants pour ${astuce.id}", keyPoints.length() >= 3)

            val rich = parseRichAstuceContent(astuce.stepsJson)
            assertTrue("Introduction manquante pour ${astuce.id}", rich.introduction.length >= 80)
            assertTrue("Objectifs insuffisants pour ${astuce.id}", rich.objectives.size >= 3)
            assertTrue("Étapes insuffisantes pour ${astuce.id}", rich.steps.size >= 5)
            assertTrue(
                "Chaque astuce doit intégrer au moins un second visuel dans ses étapes (${astuce.id})",
                rich.steps.any { !it.imageUri.isNullOrBlank() }
            )
            assertTrue("Erreurs à éviter insuffisantes pour ${astuce.id}", rich.mistakesToAvoid.size >= 2)
            assertTrue("Conclusion manquante pour ${astuce.id}", rich.conclusion.length >= 60)

            val combinedLower = (
                astuce.title + " " + astuce.subtitle + " " + astuce.contentSummary + " " +
                    rich.introduction + " " + rich.conclusion + " " + astuce.bonusTip
                ).lowercase()
            forbiddenPhrases.forEach { forbidden ->
                assertFalse("Mot interdit '$forbidden' détecté dans ${astuce.id}", combinedLower.contains(forbidden))
            }
            assertFalse("Symbole $ inattendu dans ${astuce.id}", combinedLower.contains("$"))
        }
    }

    @Test
    fun seedBuiltinAstuces_isIdempotentAndPreservesFavorites() = runBlocking {
        val dao = db.astuceDao()
        AstucesCatalogSeeder.seedBuiltinAstuces(dao)

        val firstLoad = dao.getAllAstucesDirect()
        assertEquals(36, firstLoad.size)
        assertEquals("astuce_01", firstLoad.first().id)
        assertEquals("astuce_36", firstLoad.last().id)

        // Student marks astuce_04 as favorite
        dao.updateFavorite("astuce_04", true)
        assertTrue(dao.getAllAstucesDirect().first { it.id == "astuce_04" }.isFavorite)

        // Re-running startup seed preserves favorite status
        AstucesCatalogSeeder.seedBuiltinAstuces(dao)
        val afterReseed = dao.getAllAstucesDirect()
        assertEquals(36, afterReseed.size)
        assertTrue(afterReseed.first { it.id == "astuce_04" }.isFavorite)
    }

    @Test
    fun repository_buildAiAstucesCatalogContext_returnsRelevantAndBalancedAstuces() = runBlocking {
        val dao = db.astuceDao()
        AstucesCatalogSeeder.seedBuiltinAstuces(dao)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = com.example.data.repository.BibliobfRepository(
            documentDao = db.documentDao(),
            readingDao = db.readingDao(),
            interactionDao = db.interactionDao(),
            badgeDao = db.badgeDao(),
            notificationDao = db.notificationDao(),
            userDao = db.userDao(),
            chatMessageDao = db.chatMessageDao(),
            astuceDao = dao,
            context = context
        )

        val (pomodoroText, pomodoroMatches) = repo.buildAiAstucesCatalogContext(
            query = "Donne-moi des astuces avec la méthode Pomodoro pour réviser",
            userGrade = "3e"
        )
        assertTrue(pomodoroMatches.isNotEmpty())
        assertTrue(pomodoroMatches.any { it.id == "astuce_02" })
        assertTrue(pomodoroText.contains("ID: astuce_02"))

        val (generalText, generalMatches) = repo.buildAiAstucesCatalogContext(
            query = "Quelles astuces sont disponibles sur l'application ?",
            userGrade = "Terminale D"
        )
        assertTrue(generalMatches.size >= 6)
        assertTrue(generalMatches.map { it.category }.toSet().size >= 5)
        assertFalse(generalText.contains("36 fiches"))
        assertFalse(generalText.contains("6 thèmes"))
    }

    @Test
    fun responseTextSanitizer_trimsPartialAstuceCardTagWhileStreaming() {
        val sanitized = com.example.util.ResponseTextSanitizer.sanitizeEndOfResponse(
            "Voici mes conseils.\n[ASTUCE_CARD:astuce_0"
        )
        assertEquals("Voici mes conseils.", sanitized.first)
    }
}
