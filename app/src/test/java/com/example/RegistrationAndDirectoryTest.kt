package com.example

import com.example.data.model.EducationTaxonomy
import com.example.data.model.RemoteSchoolsManager
import com.example.data.model.SchoolDirectory
import com.example.data.model.UserEntity
import com.example.util.BurkinabeNameParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RegistrationAndDirectoryTest {

    @Before
    fun setUp() {
        RemoteSchoolsManager.clearCacheForTests()
    }

    @Test
    fun `grade levels exclude BEP 3 and duplicate generic bac entries`() {
        val grades = EducationTaxonomy.GRADE_LEVELS
        assertFalse("BEP 3 should not exist", grades.contains("BEP 3"))
        assertFalse("BAC Général should not be a grade level", grades.contains("BAC Général"))
        assertFalse("1ère Technique duplicate removed", grades.contains("1ère Technique"))
        assertFalse("Terminale Technique duplicate removed", grades.contains("Terminale Technique"))
        assertTrue(grades.contains("BEP 1"))
        assertTrue(grades.contains("BEP 2"))
        assertTrue(grades.contains("Terminale D"))
    }

    @Test
    fun `burkinabe name parser extracts first name regardless of word order`() {
        assertEquals("Mohamed", BurkinabeNameParser.extractFirstName("Mohamed Sawadogo"))
        assertEquals("Mohamed", BurkinabeNameParser.extractFirstName("Sawadogo Mohamed"))
        assertEquals("Aïcha", BurkinabeNameParser.extractFirstName("OUEDRAOGO Aïcha"))
        assertEquals("Boureima", BurkinabeNameParser.extractFirstName("KABORE Boureima"))
        assertEquals("Clarisse", BurkinabeNameParser.extractFirstName("Clarisse Zoungrana"))
        assertEquals("Seydou", BurkinabeNameParser.extractFirstName("Traoré Seydou"))
        assertEquals("Élève", BurkinabeNameParser.extractFirstName("   "))
    }

    @Test
    fun `school directory contains 50+ Burkina cities without duplicates`() {
        val cities = SchoolDirectory.getAllCities().filterNot { it == "Autre ville" }
        assertTrue("Expected at least 50 cities, got ${cities.size}", cities.size >= 50)
        assertEquals(cities.size, cities.map { it.lowercase() }.distinct().size)
        assertTrue(cities.contains("Ouagadougou"))
        assertTrue(cities.contains("Bobo-Dioulasso"))
        assertTrue(cities.contains("Gorom-Gorom"))
        assertTrue(cities.contains("Koupéla"))
    }

    @Test
    fun `school search recognizes official sigles and filters strictly by selected city`() {
        val ouagaPmk = SchoolDirectory.searchSchools("PMK", city = "Ouagadougou", strictCity = true)
        assertEquals("Prytanée Militaire de Kadiogo (PMK)", ouagaPmk.firstOrNull())

        val ouagaLpzk = SchoolDirectory.searchSchools("lpzk", city = "Ouagadougou", strictCity = true)
        assertEquals("Lycée Philippe Zinda Kaboré (LPZK)", ouagaLpzk.firstOrNull())

        val ouagaLtn = SchoolDirectory.searchSchools("LTN-ASL", city = "Ouagadougou", strictCity = true)
        assertEquals("Lycée Technique National Aboubacar Sangoulé Lamizana (LTN-ASL)", ouagaLtn.firstOrNull())

        // Strict city isolation: LPZK in Ouagadougou must NOT appear when Bobo-Dioulasso is selected
        val boboLpzk = SchoolDirectory.searchSchools("lpzk", city = "Bobo-Dioulasso", strictCity = true)
        assertTrue("Ouagadougou school must not bleed into Bobo-Dioulasso", boboLpzk.isEmpty())

        // Bobo-Dioulasso sigles
        val boboLoc = SchoolDirectory.searchSchools("LOC", city = "Bobo-Dioulasso", strictCity = true)
        assertEquals("Lycée Ouézzin Coulibaly (LOC)", boboLoc.firstOrNull())

        // Kaya sigles & abbreviations ("ste therese" -> Collège Privé Sainte-Thérèse d'Avila, "PMKK" -> Moussa Kargougou)
        val kayaPmkk = SchoolDirectory.searchSchools("PMKK", city = "Kaya", strictCity = true)
        assertEquals("Lycée Provincial Moussa Kargougou de Kaya (PMKK)", kayaPmkk.firstOrNull())
        val kayaSchools = SchoolDirectory.getSchoolsForCity("Kaya", strictCity = true)
        assertTrue(kayaSchools.contains("Lycée Provincial Moussa Kargougou de Kaya (PMKK)"))
        assertFalse(kayaSchools.contains("Lycée Provincial de Kaya (LPK)"))

        val kayaLprk = SchoolDirectory.searchSchools("LPRK", city = "Kaya", strictCity = true)
        assertEquals("Lycée Professionnel Régional de Kaya (LPRK)", kayaLprk.firstOrNull())

        val kayaSteTherese = SchoolDirectory.searchSchools("ste therese", city = "Kaya", strictCity = true)
        assertTrue(kayaSteTherese.any { it.contains("Sainte-Thérèse d'Avila") })
    }

    @Test
    fun `remote custom schools json roundtrip and city merge work properly`() {
        val customMap = mapOf(
            "Ouagadougou" to listOf("Lycée Pilote du Faso (LPF2)"),
            "Pouytenga" to listOf("Lycée Municipal de Pouytenga (LMP)")
        )
        val json = RemoteSchoolsManager.serializeCustomSchoolsJson(customMap)
        val parsed = RemoteSchoolsManager.parseCustomSchoolsJson(json)
        assertEquals(customMap, parsed)

        val mergedCities = SchoolDirectory.getAllCities(parsed)
        assertTrue(mergedCities.contains("Pouytenga"))

        val ouagaSearch = SchoolDirectory.searchSchools("LPF2", city = "Ouagadougou", strictCity = true, customMap = parsed)
        assertEquals("Lycée Pilote du Faso (LPF2)", ouagaSearch.firstOrNull())
    }

    @Test
    fun `school search handles sigle typos and shows multiple similar matches`() {
        // Transposition typo in Kaya: "lrpk" -> LPRK first, alongside similar LPK/LSRK
        val kayaTypo = SchoolDirectory.searchSchools("lrpk", city = "Kaya", strictCity = true)
        assertEquals("Lycée Professionnel Régional de Kaya (LPRK)", kayaTypo.firstOrNull())
        assertTrue(kayaTypo.size >= 2)

        // Transposition typo in Ouaga: "lzpk" -> LPZK
        val ouagaTypo = SchoolDirectory.searchSchools("lzpk", city = "Ouagadougou", strictCity = true)
        assertEquals("Lycée Philippe Zinda Kaboré (LPZK)", ouagaTypo.firstOrNull())

        // Shared sigle "LB" in Ouagadougou shows both matching schools for user choice
        val ouagaLb = SchoolDirectory.searchSchools("LB", city = "Ouagadougou", strictCity = true)
        assertTrue(ouagaLb.contains("Lycée Bogodogo (LB)"))
        assertTrue(ouagaLb.contains("Lycée de Baoghin (LB)"))
    }
}
