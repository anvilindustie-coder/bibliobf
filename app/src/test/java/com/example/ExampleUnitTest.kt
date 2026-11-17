package com.example

import com.example.data.model.EducationTaxonomy
import org.junit.Assert.*
import org.junit.Test

/**
 * Example local unit test, which will execute on the development machine (host).
 *
 * See [testing documentation](http://d.android.com/tools/testing).
 */
class ExampleUnitTest {
  @Test
  fun addition_isCorrect() {
    assertEquals(4, 2 + 2)
  }

  @Test
  fun gradeLevels_includeBacPro1AndBacPro2Explicitly() {
    assertTrue(EducationTaxonomy.GRADE_LEVELS.contains("Bac Pro 1"))
    assertTrue(EducationTaxonomy.GRADE_LEVELS.contains("Bac Pro 2"))
    assertFalse(EducationTaxonomy.GRADE_LEVELS.contains("Bac Pro"))
  }

  @Test
  fun technicalProfile_returnsRealSubjectsAndPracticalWork() {
    val subjects = EducationTaxonomy.getSubjectsForProfile(
      gradeLevel = "Bac Pro 1",
      seriesOrOption = "Électrotechnique / Énergie (F3 / BEP / Bac Pro)"
    )
    assertTrue(subjects.contains("Électrotechnique"))
    assertTrue(subjects.contains("Schéma / Auto"))
    assertTrue(subjects.contains("Technologie"))
    assertTrue(subjects.contains("Dessin industriel"))
    assertTrue(subjects.contains("Projet"))
    assertTrue(subjects.contains("Droit"))
    assertTrue(subjects.contains("Gestion"))
    assertTrue(subjects.contains("TP Mesures & Essais"))
    assertTrue(subjects.contains("TP Câblage Électrique"))
    assertTrue(subjects.contains("TP Câblage Électronique"))
    assertTrue(subjects.contains("Mathématiques (MTHS)"))
    assertTrue(subjects.contains("Physique-Chimie (PC)"))
    assertTrue(subjects.contains("Français (FR)"))
    assertTrue(subjects.contains("Anglais (ANG)"))
    assertTrue(subjects.contains("Histoire-Géographie (HG)"))
    assertTrue(subjects.contains("Éducation Civique (EC)"))
    assertTrue(subjects.contains("Informatique"))
    assertTrue(subjects.contains("EPS"))
  }

  @Test
  fun generalProfile_excludesTechnicalOnlySubjects() {
    val subjects = EducationTaxonomy.getSubjectsForProfile(
      gradeLevel = "Terminale D",
      seriesOrOption = "Série D (Scientifique)"
    )
    assertTrue(subjects.contains("Mathématiques (MTHS)"))
    assertTrue(subjects.contains("SVT (Sciences de la Vie et de la Terre)"))
    assertTrue(subjects.contains("Physique-Chimie (PC)"))
    assertFalse(subjects.contains("TP Câblage Électrique"))
    assertFalse(subjects.contains("Schéma / Auto"))
  }

  @Test
  fun subjectNormalization_mapsLegacyNames() {
    assertEquals("Mathématiques (MTHS)", EducationTaxonomy.normalizeSubjectName("Mathématiques"))
    assertEquals("Physique-Chimie (PC)", EducationTaxonomy.normalizeSubjectName("Physique-Chimie"))
    assertEquals("Dessin industriel", EducationTaxonomy.normalizeSubjectName("Dessin Technique & DAO"))
    assertEquals("TP Mesures & Essais", EducationTaxonomy.normalizeSubjectName("mesures&essaie"))
  }
}
