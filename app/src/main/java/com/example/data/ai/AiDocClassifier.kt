package com.example.data.ai

import com.example.data.model.DocumentEntity
import com.example.data.model.EducationTaxonomy

data class ClassificationResult(
    val title: String,
    val subject: String,
    val gradeLevel: String,
    val docType: String,
    val category: String,
    val year: Int,
    val sessionTour: String,
    val durationOrCoeff: String,
    val isUncertain: Boolean,
    val confidenceScore: Float,
    val keywords: String
)

class AiDocClassifier {

    fun analyzeDocument(
        fileName: String,
        contentSample: String = "",
        userGrade: String? = null
    ): ClassificationResult {
        val rawName = fileName.replace(".pdf", "", ignoreCase = true)
            .replace(".jpg", "", ignoreCase = true)
            .replace(".jpeg", "", ignoreCase = true)
            .replace(".png", "", ignoreCase = true)
            .replace("_", " ")
            .replace("-", " ")
            .replace(".", " ")

        val combinedText = "$rawName $contentSample".lowercase()
            .replace("é", "e")
            .replace("è", "e")
            .replace("ê", "e")
            .replace("ë", "e")
            .replace("à", "a")
            .replace("â", "a")
            .replace("ç", "c")
            .replace("ô", "o")
            .replace("ù", "u")
            .replace("û", "u")

        // 1. Year Detection (2015 to 2030, fallback to current calendar year from phone)
        val currentPhoneYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
        val yearRegex = """\b(20[1-3][0-9])\b""".toRegex()
        val yearMatch = yearRegex.find(combinedText)?.value?.toIntOrNull() ?: currentPhoneYear

        // 2. Session / Tour / Period Detection
        var sessionTour = "Session Normale"
        when {
            combinedText.contains("1er tour") || combinedText.contains("premier tour") || combinedText.contains("1 tour") || combinedText.contains("tour 1") -> sessionTour = "1er Tour"
            combinedText.contains("2e tour") || combinedText.contains("2nd tour") || combinedText.contains("second tour") || combinedText.contains("2eme tour") || combinedText.contains("tour 2") -> sessionTour = "2nd Tour"
            combinedText.contains("trimestre 1") || combinedText.contains("trim 1") || combinedText.contains("t1") || combinedText.contains("1er trimestre") -> sessionTour = "Trimestre 1"
            combinedText.contains("trimestre 2") || combinedText.contains("trim 2") || combinedText.contains("t2") || combinedText.contains("2eme trimestre") -> sessionTour = "Trimestre 2"
            combinedText.contains("trimestre 3") || combinedText.contains("trim 3") || combinedText.contains("t3") || combinedText.contains("3eme trimestre") -> sessionTour = "Trimestre 3"
            combinedText.contains("remplacement") || combinedText.contains("session de remplacement") -> sessionTour = "Session de Remplacement"
            combinedText.contains("blanc") -> sessionTour = "Examen Blanc"
        }

        // 3. Grade Level & Series Detection (handling all typos & spaces: 1e, 1ere, 6eme, sixieme, troisieme, f1..f4, g1, g2, etc.)
        var grade = ""
        var gradeConfidence = 0.0f

        when {
            // Technical Terminales
            combinedText.contains("tle f1") || combinedText.contains("terminale f1") || combinedText.contains("bac f1") -> {
                grade = "Terminale F1"
                gradeConfidence = 0.99f
            }
            combinedText.contains("tle f2") || combinedText.contains("terminale f2") || combinedText.contains("bac f2") -> {
                grade = "Terminale F2"
                gradeConfidence = 0.99f
            }
            combinedText.contains("tle f3") || combinedText.contains("terminale f3") || combinedText.contains("bac f3") -> {
                grade = "Terminale F3"
                gradeConfidence = 0.99f
            }
            combinedText.contains("tle f4") || combinedText.contains("terminale f4") || combinedText.contains("bac f4") -> {
                grade = "Terminale F4"
                gradeConfidence = 0.99f
            }
            combinedText.contains("tle g1") || combinedText.contains("terminale g1") || combinedText.contains("bac g1") -> {
                grade = "Terminale G1"
                gradeConfidence = 0.99f
            }
            combinedText.contains("tle g2") || combinedText.contains("terminale g2") || combinedText.contains("bac g2") -> {
                grade = "Terminale G2"
                gradeConfidence = 0.99f
            }
            combinedText.contains("tle d") || combinedText.contains("terminale d") || combinedText.contains("bac d") -> {
                grade = "Terminale D"
                gradeConfidence = 0.98f
            }
            combinedText.contains("tle c") || combinedText.contains("terminale c") || combinedText.contains("bac c") -> {
                grade = "Terminale C"
                gradeConfidence = 0.98f
            }
            combinedText.contains("tle a") || combinedText.contains("terminale a") || combinedText.contains("tle a4") || combinedText.contains("bac a") -> {
                grade = "Terminale A"
                gradeConfidence = 0.98f
            }
            combinedText.contains("tle tech") || combinedText.contains("terminale technique") || combinedText.contains("bac tech") -> {
                grade = "Terminale Technique"
                gradeConfidence = 0.95f
            }
            combinedText.contains("terminale") || combinedText.contains("tle") || combinedText.contains("t le") || combinedText.contains("bac") -> {
                grade = "Terminale"
                gradeConfidence = 0.92f
            }

            // Technical 1ères
            combinedText.contains("1ere f1") || combinedText.contains("1ere f 1") || combinedText.contains("1e f1") || combinedText.contains("premiere f1") -> {
                grade = "1ère F1"
                gradeConfidence = 0.99f
            }
            combinedText.contains("1ere f2") || combinedText.contains("1ere f 2") || combinedText.contains("1e f2") || combinedText.contains("premiere f2") -> {
                grade = "1ère F2"
                gradeConfidence = 0.99f
            }
            combinedText.contains("1ere f3") || combinedText.contains("1ere f 3") || combinedText.contains("1e f3") || combinedText.contains("premiere f3") -> {
                grade = "1ère F3"
                gradeConfidence = 0.99f
            }
            combinedText.contains("1ere f4") || combinedText.contains("1ere f 4") || combinedText.contains("1e f4") || combinedText.contains("premiere f4") -> {
                grade = "1ère F4"
                gradeConfidence = 0.99f
            }
            combinedText.contains("1ere g1") || combinedText.contains("1ere g 1") || combinedText.contains("1e g1") || combinedText.contains("premiere g1") -> {
                grade = "1ère G1"
                gradeConfidence = 0.99f
            }
            combinedText.contains("1ere g2") || combinedText.contains("1ere g 2") || combinedText.contains("1e g2") || combinedText.contains("premiere g2") -> {
                grade = "1ère G2"
                gradeConfidence = 0.99f
            }
            combinedText.contains("1ere d") || combinedText.contains("1e d") || combinedText.contains("premiere d") -> {
                grade = "1ère D"
                gradeConfidence = 0.95f
            }
            combinedText.contains("1ere c") || combinedText.contains("1e c") || combinedText.contains("premiere c") -> {
                grade = "1ère C"
                gradeConfidence = 0.95f
            }
            combinedText.contains("1ere a") || combinedText.contains("1e a") || combinedText.contains("premiere a") -> {
                grade = "1ère A"
                gradeConfidence = 0.95f
            }
            combinedText.contains("1ere tech") || combinedText.contains("1e tech") || combinedText.contains("premiere tech") -> {
                grade = "1ère Technique"
                gradeConfidence = 0.95f
            }
            combinedText.contains("premiere") || combinedText.contains("1ere") || combinedText.contains("1er") || combinedText.contains(" 1e ") || combinedText.startsWith("1e ") || combinedText.endsWith(" 1e") || combinedText.contains("1eme") -> {
                grade = "1ère"
                gradeConfidence = 0.9f
            }

            // 2nde
            combinedText.contains("2nde c") || combinedText.contains("seconde c") || combinedText.contains("2nd c") || combinedText.contains("2de c") -> {
                grade = "2nde C"
                gradeConfidence = 0.95f
            }
            combinedText.contains("2nde a") || combinedText.contains("seconde a") || combinedText.contains("2nd a") || combinedText.contains("2de a") -> {
                grade = "2nde A"
                gradeConfidence = 0.95f
            }
            combinedText.contains("2nde ab3") || combinedText.contains("2nde t") || combinedText.contains("2nde tech") || combinedText.contains("seconde tech") -> {
                grade = "2nde Technique"
                gradeConfidence = 0.95f
            }
            combinedText.contains("seconde") || combinedText.contains("2nde") || combinedText.contains("2nd") || combinedText.contains("2de") || combinedText.contains(" 2e ") || combinedText.startsWith("2e ") -> {
                grade = "2nde"
                gradeConfidence = 0.9f
            }

            // 3e & BEPC
            combinedText.contains("troisieme") || combinedText.contains("3eme") || combinedText.contains("3em") || combinedText.contains(" 3e") || combinedText.startsWith("3e") || combinedText.contains("bepc") -> {
                grade = "3e"
                gradeConfidence = 0.98f
            }

            // 4e
            combinedText.contains("quatrieme") || combinedText.contains("4eme") || combinedText.contains("4em") || combinedText.contains(" 4e") || combinedText.startsWith("4e") -> {
                grade = "4e"
                gradeConfidence = 0.92f
            }

            // 5e
            combinedText.contains("cinquieme") || combinedText.contains("5eme") || combinedText.contains("5em") || combinedText.contains(" 5e") || combinedText.startsWith("5e") -> {
                grade = "5e"
                gradeConfidence = 0.92f
            }

            // 6e
            combinedText.contains("sixieme") || combinedText.contains("6eme") || combinedText.contains("6em") || combinedText.contains(" 6e") || combinedText.startsWith("6e") -> {
                grade = "6e"
                gradeConfidence = 0.92f
            }

            // Vocational & Superior
            combinedText.contains("bep 1") || combinedText.contains("bep1") -> {
                grade = "BEP 1"
                gradeConfidence = 0.95f
            }
            combinedText.contains("bep 2") || combinedText.contains("bep2") -> {
                grade = "BEP 2"
                gradeConfidence = 0.95f
            }
            combinedText.contains("bep") -> {
                grade = "BEP"
                gradeConfidence = 0.92f
            }
            combinedText.contains("cap 1") || combinedText.contains("cap1") -> {
                grade = "CAP 1"
                gradeConfidence = 0.95f
            }
            combinedText.contains("cap 2") || combinedText.contains("cap2") -> {
                grade = "CAP 2"
                gradeConfidence = 0.95f
            }
            combinedText.contains("cap") -> {
                grade = "CAP"
                gradeConfidence = 0.9f
            }
            combinedText.contains("bts") -> {
                grade = "BTS 1"
                gradeConfidence = 0.9f
            }
            combinedText.contains("licence") || combinedText.contains("universite") -> {
                grade = "Licence"
                gradeConfidence = 0.9f
            }
        }

        // If no grade recognized, default to user's grade or leave empty (do NOT force 3e)
        if (grade.isBlank()) {
            grade = userGrade?.takeIf { it.isNotBlank() } ?: ""
            gradeConfidence = if (grade.isNotBlank()) 0.7f else 0.0f
        }

        // 4. Subject Detection (Tolerates "S V T", "math", "mat", "mathematique", "sciences pc", "pc", "spc", etc.)
        var subject = ""
        var subjectConfidence = 0.0f

        // Token clean-up for space-separated acronyms e.g. "s v t" -> "svt", "s p c" -> "spc", "h g" -> "hg", "p c" -> "pc"
        val normalizedCombined = combinedText
            .replace("s v t", "svt")
            .replace("s.v.t", "svt")
            .replace("s-v-t", "svt")
            .replace("p c", "pc")
            .replace("p.c", "pc")
            .replace("p-c", "pc")
            .replace("s p c", "spc")
            .replace("s.p.c", "spc")
            .replace("h g", "hg")
            .replace("h.g", "hg")
            .replace("h-g", "hg")
            .replace("e c m", "ecm")
            .replace("e.c.m", "ecm")

        when {
            // SVT
            normalizedCombined.contains("svt") || normalizedCombined.contains("sciences de la vie") || 
            normalizedCombined.contains("vie et de la terre") || normalizedCombined.contains("biologie") || 
            normalizedCombined.contains("geologie") || normalizedCombined.contains("cellule") || 
            normalizedCombined.contains("genetique") || normalizedCombined.contains("immunologie") || 
            normalizedCombined.contains("reproduction") || normalizedCombined.contains("photosynthese") || 
            normalizedCombined.contains("tectonique") -> {
                subject = "SVT (Sciences de la Vie et de la Terre)"
                subjectConfidence = 0.99f
            }

            // Électrotechnique & Schémas
            normalizedCombined.contains("electrotechnique") || normalizedCombined.contains("schema electrique") || 
            normalizedCombined.contains("moteur asynchrone") || normalizedCombined.contains("transformateur") || 
            normalizedCombined.contains("courant alternatif") || normalizedCombined.contains("automatisme") || 
            normalizedCombined.contains("triphase") || normalizedCombined.contains("habillement electrique") || 
            normalizedCombined.contains("contacteur") || normalizedCombined.contains("grafcet") -> {
                subject = "Électrotechnique & Schémas"
                subjectConfidence = 0.99f
            }

            // Électronique & Systèmes
            normalizedCombined.contains("electronique") || normalizedCombined.contains("transistor") || 
            normalizedCombined.contains("amplificateur") || normalizedCombined.contains("diode") || 
            normalizedCombined.contains("microcontroleur") || normalizedCombined.contains("porte logique") -> {
                subject = "Électronique & Systèmes"
                subjectConfidence = 0.99f
            }

            // Construction & Génie Mécanique
            normalizedCombined.contains("construction mecanique") || normalizedCombined.contains("genie mecanique") || 
            normalizedCombined.contains("mecanique appliquee") || normalizedCombined.contains("resistance des materiaux") || 
            normalizedCombined.contains("rdm") || normalizedCombined.contains("statique du solide") || 
            normalizedCombined.contains("cinematique du solide") || normalizedCombined.contains("liaison mecanique") -> {
                subject = "Construction & Génie Mécanique"
                subjectConfidence = 0.99f
            }

            // Génie Civil & Bâtiment
            normalizedCombined.contains("genie civil") || normalizedCombined.contains("batiment") || 
            normalizedCombined.contains("beton arme") || normalizedCombined.contains("coffrage") || 
            normalizedCombined.contains("ferraillage") || normalizedCombined.contains("maconnerie") || 
            normalizedCombined.contains("charpente") || normalizedCombined.contains("metres") -> {
                subject = "Génie Civil & Bâtiment"
                subjectConfidence = 0.99f
            }

            // Dessin Technique & DAO
            normalizedCombined.contains("dessin technique") || normalizedCombined.contains("dessin industriel") || 
            normalizedCombined.contains("projection orthogonale") || normalizedCombined.contains("coupe et section") || 
            normalizedCombined.contains("autocad") || normalizedCombined.contains("dao") -> {
                subject = "Dessin Technique & DAO"
                subjectConfidence = 0.98f
            }

            // Comptabilité & Finance
            normalizedCombined.contains("comptabilite") || normalizedCombined.contains("compta") || 
            normalizedCombined.contains("bilan") || normalizedCombined.contains("journal comptable") || 
            normalizedCombined.contains("grand livre") || normalizedCombined.contains("balance") || 
            normalizedCombined.contains("tva") || normalizedCombined.contains("tresorerie") -> {
                subject = "Comptabilité & Finance"
                subjectConfidence = 0.99f
            }

            // Secrétariat & Communication
            normalizedCombined.contains("secretariat") || normalizedCombined.contains("communication d'entreprise") || 
            normalizedCombined.contains("correspondance administrative") || normalizedCombined.contains("dactylographie") -> {
                subject = "Secrétariat & Communication"
                subjectConfidence = 0.98f
            }

            // Économie d'Entreprise & Droit
            normalizedCombined.contains("economie d'entreprise") || normalizedCombined.contains("droit commercial") || 
            normalizedCombined.contains("droit du travail") || normalizedCombined.contains("organisation des entreprises") -> {
                subject = "Économie d'Entreprise & Droit"
                subjectConfidence = 0.98f
            }

            // Mécanique Automobile
            normalizedCombined.contains("mecanique auto") || normalizedCombined.contains("moteur thermique") || 
            normalizedCombined.contains("moteur diesel") || normalizedCombined.contains("embrayage") || 
            normalizedCombined.contains("boite de vitesse") || normalizedCombined.contains("freinage") -> {
                subject = "Mécanique Automobile"
                subjectConfidence = 0.98f
            }

            // Topographie & Travaux Publics
            normalizedCombined.contains("topographie") || normalizedCombined.contains("nivellement") || 
            normalizedCombined.contains("travaux publics") || normalizedCombined.contains("assainissement") -> {
                subject = "Topographie & Travaux Publics"
                subjectConfidence = 0.98f
            }

            // Énergies Renouvelables
            normalizedCombined.contains("energie solaire") || normalizedCombined.contains("photovoltaique") || 
            normalizedCombined.contains("panneau solaire") || normalizedCombined.contains("onduleur") || 
            normalizedCombined.contains("energie renouvelable") -> {
                subject = "Énergies Renouvelables"
                subjectConfidence = 0.98f
            }

            // Physique-Chimie (PC / Sciences PC / PCT)
            normalizedCombined.contains("physique") || normalizedCombined.contains("chimie") || 
            normalizedCombined.contains("sciences pc") || normalizedCombined.contains("science pc") || 
            normalizedCombined.contains("spc") || normalizedCombined.contains("pct") || 
            normalizedCombined.contains("sciences physiques") || normalizedCombined.contains("loi ohm") || 
            normalizedCombined.contains("solution aqueuse") || normalizedCombined.contains("oxydoreduction") || 
            normalizedCombined.contains("optique") || normalizedCombined.contains("cinematique") || 
            normalizedCombined.contains("conducteur") || normalizedCombined.contains("acide") || 
            normalizedCombined.contains("base") || normalizedCombined.contains("ph ") || 
            (normalizedCombined.contains("pc") && !normalizedCombined.contains("bepc")) -> {
                subject = "Physique-Chimie (PC)"
                subjectConfidence = 0.98f
            }

            // Mathématiques (math, mat, maths, mathematique, mathematiques...)
            normalizedCombined.contains("mathematique") || normalizedCombined.contains("maths") || 
            normalizedCombined.contains("math") || normalizedCombined.contains("mat") || 
            normalizedCombined.contains("mth") || normalizedCombined.contains("algebre") || 
            normalizedCombined.contains("geometrie") || normalizedCombined.contains("trigonometrie") || 
            normalizedCombined.contains("equation") || normalizedCombined.contains("polynome") || 
            normalizedCombined.contains("thales") || normalizedCombined.contains("pythagore") || 
            normalizedCombined.contains("probabilite") || normalizedCombined.contains("integrale") || 
            normalizedCombined.contains("derivee") || normalizedCombined.contains("barycentre") || 
            normalizedCombined.contains("vecteur") -> {
                subject = "Mathématiques"
                subjectConfidence = 0.99f
            }

            // Français (fr, frs, francais...)
            normalizedCombined.contains("francais") || normalizedCombined.contains("frs") || 
            normalizedCombined.contains("dictee") || normalizedCombined.contains("grammaire") || 
            normalizedCombined.contains("redaction") || normalizedCombined.contains("dissertation") || 
            normalizedCombined.contains("litterature") || normalizedCombined.contains("commentaire compose") || 
            normalizedCombined.contains("texte suivi de questions") || (normalizedCombined.contains("fr") && !normalizedCombined.contains("frais") && !normalizedCombined.contains("froid")) -> {
                subject = "Français"
                subjectConfidence = 0.98f
            }

            // Histoire-Géographie (hg, histoire, geographie...)
            normalizedCombined.contains("histoire") || normalizedCombined.contains("geographie") || 
            normalizedCombined.contains("hg") || normalizedCombined.contains("histoire geo") || 
            normalizedCombined.contains("decolonisation") || normalizedCombined.contains("burkina faso") || 
            normalizedCombined.contains("premiere guerre") || normalizedCombined.contains("seconde guerre") -> {
                subject = "Histoire-Géographie"
                subjectConfidence = 0.98f
            }

            // Philosophie (philo, philosophie...)
            normalizedCombined.contains("philo") || normalizedCombined.contains("philosophie") || 
            normalizedCombined.contains("descartes") || normalizedCombined.contains("kant") || 
            normalizedCombined.contains("conscience") || normalizedCombined.contains("liberte") || 
            normalizedCombined.contains("autrui") || normalizedCombined.contains("verite") -> {
                subject = "Philosophie"
                subjectConfidence = 0.98f
            }

            // Anglais
            normalizedCombined.contains("anglais") || normalizedCombined.contains("english") || 
            normalizedCombined.contains("vocabulary") || normalizedCombined.contains("reading comprehension") || 
            normalizedCombined.contains("grammar test") || normalizedCombined.contains("ang") -> {
                subject = "Anglais"
                subjectConfidence = 0.98f
            }

            // Allemand
            normalizedCombined.contains("allemand") || normalizedCombined.contains("deutsch") || 
            normalizedCombined.contains("german") -> {
                subject = "Allemand"
                subjectConfidence = 0.95f
            }

            // Économie & Gestion
            normalizedCombined.contains("economie") || normalizedCombined.contains("ses") || 
            normalizedCombined.contains("gestion") || normalizedCombined.contains("droit") -> {
                subject = "Économie & Gestion"
                subjectConfidence = 0.95f
            }

            // Informatique
            normalizedCombined.contains("informatique") || normalizedCombined.contains("info") || 
            normalizedCombined.contains("algorithme") || normalizedCombined.contains("bureautique") || 
            normalizedCombined.contains("tic") || normalizedCombined.contains("programmation") -> {
                subject = "Informatique"
                subjectConfidence = 0.95f
            }

            // Éducation Civique
            normalizedCombined.contains("education civique") || normalizedCombined.contains("ecm") || 
            normalizedCombined.contains("civisme") || normalizedCombined.contains("morale") -> {
                subject = "Éducation Civique"
                subjectConfidence = 0.95f
            }

            // EPS
            normalizedCombined.contains("eps") || normalizedCombined.contains("sport") || 
            normalizedCombined.contains("education physique") -> {
                subject = "EPS"
                subjectConfidence = 0.9f
            }
        }

        // If subject is still undetermined, mark as 'Document utile' without guessing randomly
        if (subject.isBlank()) {
            subject = "Document utile"
            subjectConfidence = if (combinedText.contains("utile")) 0.9f else 0.4f
        }

        // 5. Document Type Detection
        var docType = "Sujet d'examen"
        when {
            combinedText.contains("corrige") || combinedText.contains("solution") || combinedText.contains("bareme") || combinedText.contains("corrigé-type") -> docType = "Corrigé détaillé"
            combinedText.contains("cours") || combinedText.contains("lecon") || combinedText.contains("chapitre") || combinedText.contains("manuel") -> docType = "Cours complet"
            combinedText.contains("exercice") || combinedText.contains("exos") || combinedText.contains("travaux pratiques") || combinedText.contains("tp") || combinedText.contains("td") -> docType = "Exercices & Devoirs"
            combinedText.contains("devoir") || combinedText.contains("composition") || combinedText.contains("evaluation") || combinedText.contains("interrogation") -> docType = "Devoir"
            combinedText.contains("blanc") -> docType = "Examen Blanc"
            combinedText.contains("fiche") || combinedText.contains("synthese") || combinedText.contains("formulaire") -> docType = "Fiche de révision"
            subject == "Document utile" -> docType = "Document utile"
        }

        // 6. Category
        var category = if (subject == "Document utile") "Utile" else "Général"
        when {
            combinedText.contains("bepc") -> category = "BEPC"
            combinedText.contains("bac") || grade.startsWith("Terminale") || grade.startsWith("Tle") -> {
                category = when {
                    grade.contains("F1") || grade.contains("F2") || grade.contains("F3") || grade.contains("F4") || grade.contains("G1") || grade.contains("G2") || grade.contains("Technique") || combinedText.contains("technique") || combinedText.contains("technologique") -> "BAC Technologique"
                    grade.contains("Pro") || combinedText.contains("professionnel") -> "BAC Professionnel"
                    else -> "BAC Général"
                }
            }
            combinedText.contains("bep") || grade.startsWith("BEP") -> category = "BEP"
            combinedText.contains("cap") || grade.startsWith("CAP") -> category = "CAP"
            combinedText.contains("bts") || grade.startsWith("BTS") -> category = "BTS"
            combinedText.contains("composition") || combinedText.contains("devoir") -> category = "Composition"
            combinedText.contains("concours") -> category = "Concours Directs"
            combinedText.contains("utile") || combinedText.contains("utiles") -> category = "Utile"
        }

        // 7. Duration and Coeff estimation
        val durationOrCoeff = when {
            grade.contains("Terminale") && (subject.contains("Math") || subject.contains("Électro") || subject.contains("Mécanique") || subject.contains("Génie")) -> "Durée: 4h00 • Coeff: 5"
            grade.contains("Terminale") && (subject.contains("PC") || subject.contains("SVT") || subject.contains("Compta")) -> "Durée: 3h00 • Coeff: 4"
            grade.contains("Terminale") && subject.contains("Philo") -> "Durée: 4h00 • Coeff: 3"
            grade == "3e" && subject.contains("Math") -> "Durée: 2h00 • Coeff: 3"
            grade == "3e" && (subject.contains("PC") || subject.contains("SVT") || subject.contains("Histoire")) -> "Durée: 1h30 • Coeff: 2"
            grade == "3e" && subject.contains("Français") -> "Durée: 2h00 • Coeff: 3"
            else -> "Durée: 2h00 • Coeff: 3"
        }

        // 8. Clean Title Generation
        val tokens = rawName.split(" ").filter { it.isNotBlank() }
        val capitalizedTokens = tokens.map { tok ->
            val lower = tok.lowercase()
            when {
                lower in listOf("bepc", "bac", "cep", "cap", "bep", "bts", "pc", "svt", "eps", "td", "tp", "f1", "f2", "f3", "f4", "g1", "g2") -> lower.uppercase()
                lower in listOf("de", "du", "des", "la", "le", "les", "et", "en", "d'", "l'") -> lower
                else -> tok.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            }
        }

        var candidateTitle = capitalizedTokens.joinToString(" ")
        if (candidateTitle.length < 5 || candidateTitle.equals("Document", ignoreCase = true)) {
            candidateTitle = when {
                subject.isNotBlank() && grade.isNotBlank() && subject != "Document utile" -> "$subject • $grade ($yearMatch)"
                subject.isNotBlank() && subject != "Document utile" -> "$subject ($yearMatch)"
                rawName.isNotBlank() -> rawName
                else -> "Document utile ($yearMatch)"
            }
        }

        val isUncertain = (gradeConfidence < 0.75f || subjectConfidence < 0.75f)

        return ClassificationResult(
            title = candidateTitle,
            subject = subject,
            gradeLevel = grade,
            docType = docType,
            category = category,
            year = yearMatch,
            sessionTour = sessionTour,
            durationOrCoeff = durationOrCoeff,
            isUncertain = isUncertain,
            confidenceScore = (gradeConfidence + subjectConfidence) / 2f,
            keywords = "$candidateTitle $subject $grade $docType $category $yearMatch $sessionTour"
        )
    }
}

