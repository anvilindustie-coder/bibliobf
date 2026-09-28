package com.example.util

object GradeMatcher {
    /**
     * Vérifie si un document correspond à la classe de l'élève.
     * Si le document est général ou sans classe spécifiée, ou si l'élève n'a pas défini de classe,
     * il est considéré comme compatible.
     */
    fun matchesGrade(docGrade: String?, userGrade: String?): Boolean {
        if (docGrade.isNullOrBlank()) return true
        if (userGrade.isNullOrBlank()) return true

        val d = normalizeGrade(docGrade)
        val u = normalizeGrade(userGrade)

        if (d == u) return true
        if (d.contains("tous") || d.contains("toutes") || d.contains("general") || d.contains("national")) return true

        // Collège (6e, 5e, 4e, 3e)
        val isCollegeUser = u.startsWith("6e") || u.startsWith("5e") || u.startsWith("4e") || u.startsWith("3e")
        if (isCollegeUser && (d.contains("college") || d.contains("1er cycle"))) return true

        // Lycée (2nde, 1ere, Tle)
        val isLyceeUser = u.startsWith("2nde") || u.startsWith("1ere") || u.startsWith("tle") || u.startsWith("terminale")
        if (isLyceeUser && (d.contains("lycee") || d.contains("2nd cycle") || d.contains("secondaire"))) return true

        // BEP (BEP 1, BEP 2, BEP)
        if (u.contains("bep")) {
            if (u.contains("bep 1") || u.contains("bep1")) {
                return d.contains("bep 1") || d.contains("bep1") || d == "bep" || d.contains("professionnel") || d.contains("technique")
            }
            if (u.contains("bep 2") || u.contains("bep2")) {
                return d.contains("bep 2") || d.contains("bep2") || d == "bep" || d.contains("professionnel") || d.contains("technique")
            }
            return d.contains("bep") || d.contains("technique") || d.contains("professionnel")
        }

        // CAP (CAP 1, CAP 2, CAP 3)
        if (u.contains("cap")) {
            return d.contains("cap") || d.contains("professionnel") || d.contains("technique")
        }

        // Bac Pro / Enseignement Professionnel
        if (u.contains("pro")) {
            return d.contains("pro") || d.contains("technique") || d.contains("professionnel") || d.contains("bac")
        }

        // Seconde / 2nde
        if (u.startsWith("2nde") || u.startsWith("seconde") || u.startsWith("2nd")) {
            return d.startsWith("2nde") || d.startsWith("seconde") || d.startsWith("2nd") || 
                   d == "bep" || d == "cap"
        }

        // Troisième / 3e / BEPC
        if (u.startsWith("3e") || u.startsWith("3eme") || u.startsWith("troisieme") || u == "bepc") {
            return d.startsWith("3e") || d.startsWith("3eme") || d.startsWith("troisieme") || d == "bepc"
        }

        // Terminale / BAC / Tle
        if (u.startsWith("terminale") || u.startsWith("tle") || u.startsWith("bac")) {
            return d.startsWith("terminale") || d.startsWith("tle") || d.startsWith("bac")
        }

        // Première / 1ère / 1ere
        if (u.startsWith("1ere") || u.startsWith("1ère") || u.startsWith("premiere")) {
            return d.startsWith("1ere") || d.startsWith("1ère") || d.startsWith("premiere")
        }

        // 4e / Quatrième
        if (u.startsWith("4e") || u.startsWith("4eme") || u.startsWith("quatrieme")) {
            return d.startsWith("4e") || d.startsWith("4eme") || d.startsWith("quatrieme")
        }

        // 5e / Cinquième
        if (u.startsWith("5e") || u.startsWith("5eme") || u.startsWith("cinquieme")) {
            return d.startsWith("5e") || d.startsWith("5eme") || d.startsWith("cinquieme")
        }

        // 6e / Sixième
        if (u.startsWith("6e") || u.startsWith("6eme") || u.startsWith("sixieme")) {
            return d.startsWith("6e") || d.startsWith("6eme") || d.startsWith("sixieme")
        }

        return d.contains(u) || u.contains(d)
    }

    private fun normalizeGrade(grade: String): String {
        return grade.trim().lowercase()
            .replace("è", "e")
            .replace("é", "e")
            .replace("ê", "e")
            .replace("°", "")
            .replace("ème", "e")
            .replace("eme", "e")
    }
}
