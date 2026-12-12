package com.example.util

import java.text.Normalizer

/**
 * Intelligent parser for Burkinabè and West African student names.
 * Handles both "Prénom Nom" (e.g. "Mohamed Sawadogo") and "Nom Prénom" (e.g. "Sawadogo Mohamed", "OUEDRAOGO Aïcha")
 * so the app always addresses the student naturally by their first name (prénom).
 */
object BurkinabeNameParser {

    private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")

    private val COMMON_SURNAMES = setOf(
        "sawadogo", "savadogo", "ouedraogo", "kabore", "kabre", "compaore", "zongo",
        "traore", "coulibaly", "sanogo", "diallo", "barry", "ba", "sangare", "sankara",
        "zida", "tapsoba", "ilboudo", "nikiema", "bere", "ouattara", "kone", "bamba",
        "soro", "cisse", "konate", "sanou", "millogo", "soulama", "sourabie", "barro",
        "dabire", "some", "hien", "kambou", "pale", "somda", "bationo", "bazie", "bayala",
        "bado", "nignan", "napon", "sere", "sissao", "sissaogo", "belem", "tiemtore",
        "zoungrana", "kafando", "tiendrebeogo", "yameogo", "kouanda", "koanda", "simpore",
        "dabone", "yabre", "zampou", "nabaloum", "kouraogo", "guigma", "bambara", "bila",
        "congo", "kongo", "dera", "dianda", "gansonre", "gyengani", "kagambega", "ki",
        "kindo", "konfe", "kere", "lompo", "maiga", "minoungou", "nacoulma", "nana",
        "neya", "ouandaogo", "ouali", "ouangre", "pafadnam", "pare", "pitroipa", "rouamba",
        "sabou", "sana", "sandwidi", "sia", "sib", "sidibe", "sigue", "sinare", "sonde",
        "sore", "tall", "tamboura", "tarnagda", "thiombiano", "tindano", "toe", "tou",
        "yarga", "ye", "yonli", "zabramba", "zangre", "zebango", "zerbo", "zoma", "zoundi",
        "dicko", "bolli", "fofana", "keita", "diabate", "dembele", "dao", "kouyate",
        "toure", "sylla", "camara", "kaba", "drabo", "sebgo", "bangre", "lankoande",
        "tankoano", "dioma", "gouba", "tani", "kansie", "boni", "balima", "bagayan",
        "bambore", "bamogo", "bande", "bance", "banse", "baro", "bassi", "baya", "bazi",
        "bessin", "biyen", "bonkoungou", "bouda", "bougma", "coulidiati", "dagano",
        "dah", "dakuo", "damiba", "dao", "diarra", "diendere", "dimzoure", "dipama",
        "djigma", "doamba", "domba", "douamba", "faye", "ganame", "ganemtore", "gansomre",
        "gomina", "gouem", "goungounga", "guiebre", "guira", "guiro", "idia", "kabore",
        "kafando", "kam", "kambire", "kane", "karambiri", "karfo", "kassamba", "kiema",
        "kiendrebeogo", "kientega", "kinane", "kindo", "kologo", "kompaore", "konkobo",
        "konseiga", "korsaga", "koudo", "kyelem", "lagmvare", "lamizana", "lengane",
        "lingani", "lougue", "maiga", "meda", "menga", "moktar", "nadembega", "naka",
        "nakoulma", "nassa", "natama", "ndao", "nebie", "niamba", "nigna", "nombré",
        "nombre", "nyampa", "ouangraoua", "ouattara", "ouedraogo", "poda", "ramde",
        "roamba", "sako", "salambere", "salou", "sam", "sama", "samne", "sanfo",
        "sarambere", "sawadogo", "sebeogo", "sedogo", "segda", "semde", "serme",
        "sibiri", "silga", "simporé", "sirima", "soma", "sondo", "soubeiga", "sougue",
        "sow", "talle", "tampanga", "tapssoba", "tassembedo", "tiendrebeogo", "tinto",
        "tiraogo", "tiroh", "tonde", "traore", "wangrawa", "woba", "yamkoudougou",
        "yanogo", "yaro", "yelemou", "yoda", "yoni", "yougbare", "zagre", "zalle",
        "zeba", "zemba", "zi", "zigani", "zingué", "zingue", "zoetaba", "zongo", "zougrana"
    )

    private val COMMON_GIVEN_PREFIXES = setOf(
        "mohamed", "mouhamed", "mahamadou", "mamadou", "ibrahim", "ibrahima", "moussa",
        "issa", "issouf", "issoufou", "abdoul", "abdou", "abdoulaye", "aboubacar",
        "boubacar", "oumar", "oumarou", "amadou", "ahmadou", "adama", "adam", "aicha",
        "aichatou", "aminata", "amina", "fatimata", "fatoumata", "fanta", "mariam",
        "mariama", "salimata", "salif", "salifou", "rasmata", "rassidatou", "clarisse",
        "christelle", "jean", "paul", "pierre", "marie", "grace", "boureima", "seydou",
        "souleymane", "harouna", "ousmane", "alassane", "lassane", "fousseni", "karim",
        "karimou", "hamidou", "hamadou", "idi", "idrissa", "yaya", "yacouba", "zakaria",
        "aziz", "rachid", "rachidatou", "safiatou", "saadatou", "ramata", "bibata",
        "alimatou", "zainab", "zenabou", "hadja", "nematou", "kadidia", "kadiatou",
        "djibril", "djakaridja", "sekou", "siaka", "soumaila", "tidiane", "dramane",
        "noufou", "boukary", "rasmane", "mahamadi", "daouda", "madi", "moumini",
        "wend", "wendpanga", "kiswendsida", "pegdwende", "wendyam", "nomwende",
        "tegwende", "sidbewende", "baowendsom", "bertrand", "armand", "arnaud", "brice",
        "cedric", "christian", "claire", "daniel", "david", "denis", "didier", "edouard",
        "emile", "emmanuel", "eric", "esther", "eugene", "fabrice", "felix", "fernand",
        "florent", "franck", "francois", "gabriel", "georges", "gerard", "gilbert",
        "guillaume", "henri", "herve", "hubert", "ignace", "isabelle", "jacques",
        "jeanne", "jerome", "joel", "joseph", "jules", "julien", "julienne", "justin",
        "laurent", "lazare", "leon", "lionel", "louis", "luc", "lucas", "marcel", "marc",
        "martin", "mathieu", "maurice", "maxime", "michel", "moise", "nadine", "nathalie",
        "nicolas", "noel", "noelie", "norbert", "olivier", "pascal", "pascale", "patrice",
        "patrick", "pauline", "philippe", "raphael", "raymond", "rene", "richard",
        "robert", "rodrigue", "roger", "roland", "romain", "rosalie", "rose", "samuel",
        "sandrine", "sebastien", "serge", "simon", "sophie", "stephane", "sylvain",
        "sylvie", "theophile", "therese", "thierry", "thomas", "valerie", "victor",
        "vincent", "xavier", "yves", "yvette", "zoe", "elise", "alice", "ange", "charlotte"
    )

    private fun normalizeWord(raw: String): String {
        val decomposed = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD)
        return DIACRITICS_REGEX.replace(decomposed, "")
            .lowercase()
            .replace(Regex("[^a-z]"), "")
    }

    private fun formatProperWord(raw: String): String {
        val clean = raw.trim()
        if (clean.isEmpty()) return ""
        return clean.split("-").joinToString("-") { part ->
            part.lowercase().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        }
    }

    private fun isLikelyAllCaps(word: String): Boolean {
        val letters = word.filter { it.isLetter() }
        return letters.length >= 2 && letters.all { it.isUpperCase() }
    }

    /**
     * Extracts the student's first name (prénom) regardless of whether they typed
     * "Prénom Nom" or "Nom Prénom".
     */
    fun extractFirstName(fullName: String?): String {
        val raw = fullName?.trim().orEmpty()
        if (raw.isEmpty()) return "Élève"

        val words = raw.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return "Élève"
        if (words.size == 1) return formatProperWord(words[0])

        val firstRaw = words.first()
        val lastRaw = words.last()
        val firstNorm = normalizeWord(firstRaw)
        val lastNorm = normalizeWord(lastRaw)

        val firstIsSurname = firstNorm in COMMON_SURNAMES
        val lastIsSurname = lastNorm in COMMON_SURNAMES
        val firstIsGiven = firstNorm in COMMON_GIVEN_PREFIXES || firstRaw.lowercase().startsWith("wend")
        val lastIsGiven = lastNorm in COMMON_GIVEN_PREFIXES || lastRaw.lowercase().startsWith("wend")

        // Case 1: User typed "SAWADOGO Mohamed" (ALL CAPS surname first)
        if (isLikelyAllCaps(firstRaw) && !isLikelyAllCaps(lastRaw)) {
            return formatProperWord(words[1])
        }
        // Case 2: User typed "Mohamed SAWADOGO" (ALL CAPS surname last)
        if (!isLikelyAllCaps(firstRaw) && isLikelyAllCaps(lastRaw)) {
            return formatProperWord(firstRaw)
        }

        // Case 3: Clear surname vs given name match
        if (firstIsSurname && !lastIsSurname) {
            return formatProperWord(words[1])
        }
        if (lastIsSurname && !firstIsSurname) {
            return formatProperWord(firstRaw)
        }

        // Case 4: Common given name hint
        if (lastIsGiven && !firstIsGiven) {
            return formatProperWord(words[1])
        }
        if (firstIsGiven && !lastIsGiven) {
            return formatProperWord(firstRaw)
        }

        // Default: first word
        return formatProperWord(firstRaw)
    }
}
