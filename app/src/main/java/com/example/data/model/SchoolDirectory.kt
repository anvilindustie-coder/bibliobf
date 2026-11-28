package com.example.data.model

object SchoolDirectory {

    val CITIES = listOf(
        "Kaya",
        "Ouagadougou",
        "Bobo-Dioulasso",
        "Koudougou",
        "Ouahigouya",
        "Fada N'Gourma",
        "Dédougou",
        "Banfora",
        "Autre ville"
    )

    // Kaya & Centre-Nord (ordonnés avec Provincial en tête, puis Professionnel LPRK, puis Scientifique LSRK)
    val KAYA_SCHOOLS = listOf(
        "Lycée Provincial de Kaya",
        "Lycée Professionnel Régional de Kaya (LPRK)",
        "Lycée Scientifique Régional de Kaya (LSRK)",
        "Lycée Municipal de Kaya",
        "Lycée Professionnel Dr Joseph Issoufou Conombo (LPR-JIC)",
        "Lycée Sainte Thérèse de Kaya",
        "Collège Privé Protestant de Kaya (CPP)",
        "Lycée Privé Moderne de Kaya",
        "Lycée Privé Wend-Manegda de Kaya",
        "Lycée Privé Béthanie de Kaya",
        "Lycée Privé Évangélique de Kaya",
        "Lycée Privé Naaba Koanga de Kaya",
        "Lycée Privé Franco-Arabe Al-Houda de Kaya",
        "Lycée Privé Bangré de Kaya",
        "Lycée Départemental de Boussouma",
        "Lycée Départemental de Barsalogho",
        "Lycée Départemental de Pissila",
        "Lycée Départemental de Mané",
        "Lycée Départemental de Korsimoro"
    )

    // Ouagadougou (Centre)
    val OUAGADOUGOU_SCHOOLS = listOf(
        "Lycée Philippe Zinda Kaboré",
        "Lycée Bogodogo (LBO)",
        "Lycée Mixte de Gounghin",
        "Collège Saint Jean-Baptiste de la Salle",
        "Lycée Nelson Mandela",
        "Lycée Marien N'Gouabi",
        "Lycée Technique National Aboubacar Sangoulé Lamizana (LTN-ASL)",
        "Lycée Municipal Vénégré"
    )

    // Bobo-Dioulasso (Hauts-Bassins)
    val BOBO_SCHOOLS = listOf(
        "Lycée Ouezzin Coulibaly (LOC)",
        "Lycée Municipal de Bobo-Dioulasso",
        "Lycée Professionnel Régional Guimbi Ouattara"
    )

    // Koudougou (Centre-Ouest)
    val KOUDOUGOU_SCHOOLS = listOf(
        "Lycée Provincial de Koudougou",
        "Lycée Municipal de Koudougou"
    )

    // Autres régions du Burkina Faso
    val OTHER_REGIONS_SCHOOLS = listOf(
        "Lycée Yadéga de Ouahigouya",
        "Lycée Diaba Lompo de Fada N'Gourma",
        "Lycée Provincial de Banfora",
        "Lycée Provincial de Dédougou"
    )

    // Liste complète consolidée sans aucun doublon
    val ALL_SCHOOLS: List<String> = (KAYA_SCHOOLS + OUAGADOUGOU_SCHOOLS + BOBO_SCHOOLS + KOUDOUGOU_SCHOOLS + OTHER_REGIONS_SCHOOLS + listOf("Autre établissement")).distinct()

    /**
     * Retourne les établissements ordonnés en fonction de la ville sélectionnée par l'élève,
     * sans nécessiter de permission GPS.
     */
    fun getSchoolsForCity(city: String?): List<String> {
        val targetCity = city?.trim()?.lowercase() ?: "kaya"
        val prioritized = when {
            targetCity.contains("kaya") -> KAYA_SCHOOLS + (ALL_SCHOOLS - KAYA_SCHOOLS.toSet())
            targetCity.contains("ouaga") -> OUAGADOUGOU_SCHOOLS + (ALL_SCHOOLS - OUAGADOUGOU_SCHOOLS.toSet())
            targetCity.contains("bobo") -> BOBO_SCHOOLS + (ALL_SCHOOLS - BOBO_SCHOOLS.toSet())
            targetCity.contains("koudougou") -> KOUDOUGOU_SCHOOLS + (ALL_SCHOOLS - KOUDOUGOU_SCHOOLS.toSet())
            targetCity.contains("ouahigouya") -> listOf("Lycée Yadéga de Ouahigouya") + (ALL_SCHOOLS - setOf("Lycée Yadéga de Ouahigouya"))
            targetCity.contains("fada") -> listOf("Lycée Diaba Lompo de Fada N'Gourma") + (ALL_SCHOOLS - setOf("Lycée Diaba Lompo de Fada N'Gourma"))
            else -> ALL_SCHOOLS
        }
        return prioritized.distinct()
    }

    /**
     * Recherche dynamique au fur et à mesure que l'élève tape le nom de son lycée.
     */
    fun searchSchools(query: String, city: String? = null): List<String> {
        val baseList = getSchoolsForCity(city)
        val cleanQuery = query.trim().lowercase()
        if (cleanQuery.isBlank()) {
            return baseList
        }
        val matches = baseList.filter { school ->
            school.lowercase().contains(cleanQuery)
        }
        return if (matches.isEmpty()) {
            listOf(query.trim(), "Autre établissement")
        } else {
            matches
        }
    }
}
