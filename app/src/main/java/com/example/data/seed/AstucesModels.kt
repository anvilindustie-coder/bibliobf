package com.example.data.seed

import com.example.data.model.AstuceEntity
import org.json.JSONArray
import org.json.JSONObject

data class AstuceCategoryMeta(
    val id: String,
    val title: String,
    val shortTitle: String,
    val targetPublic: String,
    val themeSummary: String,
    val accentHex: Long
)

data class RichAstuceStep(
    val title: String,
    val description: String,
    val imageUri: String? = null,
    val imageCaption: String? = null
)

data class RichAstuceContent(
    val introduction: String = "",
    val heroCaption: String = "",
    val objectives: List<String> = emptyList(),
    val steps: List<RichAstuceStep> = emptyList(),
    val mistakesToAvoid: List<String> = emptyList(),
    val conclusion: String = ""
)

object AstucesCategories {
    const val CAT_REVISION = "Révision et mémorisation"
    const val CAT_MAISON = "Comportement et travail à la maison"
    const val CAT_CLASSE = "Suivi des cours et réussite en classe"
    const val CAT_ORGANISATION = "Organisation, temps et discipline"
    const val CAT_PRIMAIRE = "Conseils pour les plus petits"
    const val CAT_TECHNIQUE = "Enseignement technique et formation professionnelle"

    val all: List<AstuceCategoryMeta> = listOf(
        AstuceCategoryMeta(
            id = "cat_revision",
            title = CAT_REVISION,
            shortTitle = "Révision & Mémoire",
            targetPublic = "Primaire, Collège, Lycée et Supérieur",
            themeSummary = "Des méthodes actives et éprouvées pour comprendre durablement ses cours, retenir sans stress grâce à la répétition espacée, réussir ses fiches et aborder sereinement devoirs et examens.",
            accentHex = 0xFF0284C7
        ),
        AstuceCategoryMeta(
            id = "cat_maison",
            title = CAT_MAISON,
            shortTitle = "Travail à la maison",
            targetPublic = "Du Primaire au Lycée",
            themeSummary = "Comment aménager un coin d'étude calme à la maison, maîtriser les distractions du téléphone, concilier responsabilités familiales et scolarité tout en cultivant respect et motivation.",
            accentHex = 0xFFEA580C
        ),
        AstuceCategoryMeta(
            id = "cat_classe",
            title = CAT_CLASSE,
            shortTitle = "Réussite en classe",
            targetPublic = "Collège, Lycée général, Technique et Pro",
            themeSummary = "Prendre des notes claires et structurées, poser les bonnes questions au professeur, réviser à chaud le soir même et rattraper efficacement un cours après une absence.",
            accentHex = 0xFF0D9488
        ),
        AstuceCategoryMeta(
            id = "cat_organisation",
            title = CAT_ORGANISATION,
            shortTitle = "Organisation & Temps",
            targetPublic = "Collège, Lycée, BEP, CAP et Supérieur",
            themeSummary = "Construire un emploi du temps réaliste, vaincre la procrastination, classer chaque matière sans confusion et protéger son sommeil comme son équilibre sportif.",
            accentHex = 0xFF4F46E5
        ),
        AstuceCategoryMeta(
            id = "cat_primaire",
            title = CAT_PRIMAIRE,
            shortTitle = "Plus petits (CP–CM2)",
            targetPublic = "Primaire (CP1 au CM2) et début Collège",
            themeSummary = "Des repères bienveillants et progressifs pour apprendre à lire avec aisance, retenir les tables de multiplication, soigner son écriture, devenir autonome et aimer découvrir.",
            accentHex = 0xFF16A34A
        ),
        AstuceCategoryMeta(
            id = "cat_technique",
            title = CAT_TECHNIQUE,
            shortTitle = "Technique & Pro",
            targetPublic = "BEP 1, BEP 2, CAP, Bac Pro et Technique",
            themeSummary = "Maîtriser les travaux pratiques en toute sécurité, réussir le dessin technique normalisé, appliquer les lois d'électrotechnique et de mécanique et tirer le meilleur parti du stage en entreprise.",
            accentHex = 0xFFD97706
        )
    )

    fun findMeta(categoryTitle: String): AstuceCategoryMeta? {
        return all.firstOrNull {
            it.title.equals(categoryTitle, ignoreCase = true) ||
                it.shortTitle.equals(categoryTitle, ignoreCase = true)
        }
    }
}

fun buildRichAstuceEntity(
    id: String,
    orderIndex: Int,
    title: String,
    subtitle: String,
    category: String,
    gradeLevel: String,
    readingTimeMinutes: Int,
    difficultyLevel: String,
    thumbnailUri: String,
    heroCaption: String,
    introduction: String,
    objectives: List<String>,
    chapterSummary: String,
    keyPoints: List<String>,
    steps: List<RichAstuceStep>,
    mistakesToAvoid: List<String>,
    conclusion: String,
    keyTakeaway: String
): AstuceEntity {
    val baseTimestamp = 1_760_000_000_000L - (orderIndex * 60_000L)

    val keyPointsArr = JSONArray().apply {
        keyPoints.forEach { put(it) }
    }

    val richStepsRoot = JSONObject().apply {
        put("intro", introduction)
        put("heroCaption", heroCaption)
        put("objectives", JSONArray().apply { objectives.forEach { put(it) } })
        put("steps", JSONArray().apply {
            steps.forEach { step ->
                put(JSONObject().apply {
                    put("title", step.title)
                    put("description", step.description)
                    if (!step.imageUri.isNullOrBlank()) {
                        put("imageUri", step.imageUri)
                    }
                    if (!step.imageCaption.isNullOrBlank()) {
                        put("imageCaption", step.imageCaption)
                    }
                })
            }
        })
        put("mistakes", JSONArray().apply { mistakesToAvoid.forEach { put(it) } })
        put("conclusion", conclusion)
    }

    return AstuceEntity(
        id = id,
        title = title,
        subtitle = subtitle,
        category = category,
        gradeLevel = gradeLevel,
        readingTimeMinutes = readingTimeMinutes,
        difficultyLevel = difficultyLevel,
        thumbnailUri = thumbnailUri,
        pdfUri = null,
        contentSummary = chapterSummary,
        keyPointsJson = keyPointsArr.toString(),
        stepsJson = richStepsRoot.toString(),
        bonusTip = keyTakeaway,
        isFavorite = false,
        createdAt = baseTimestamp
    )
}

fun parseRichAstuceContent(stepsJson: String): RichAstuceContent {
    val trimmed = stepsJson.trim()
    if (trimmed.isBlank()) return RichAstuceContent()
    return try {
        if (trimmed.startsWith("{")) {
            val obj = JSONObject(trimmed)
            val objectivesArr = obj.optJSONArray("objectives") ?: JSONArray()
            val objectives = buildList {
                for (i in 0 until objectivesArr.length()) {
                    add(objectivesArr.optString(i, "").trim())
                }
            }.filter { it.isNotBlank() }

            val stepsArr = obj.optJSONArray("steps") ?: JSONArray()
            val steps = buildList {
                for (i in 0 until stepsArr.length()) {
                    val s = stepsArr.getJSONObject(i)
                    add(
                        RichAstuceStep(
                            title = s.optString("title", "Étape ${i + 1}"),
                            description = s.optString("description", ""),
                            imageUri = s.optString("imageUri", "").takeIf { it.isNotBlank() },
                            imageCaption = s.optString("imageCaption", "").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }

            val mistakesArr = obj.optJSONArray("mistakes") ?: JSONArray()
            val mistakes = buildList {
                for (i in 0 until mistakesArr.length()) {
                    add(mistakesArr.optString(i, "").trim())
                }
            }.filter { it.isNotBlank() }

            RichAstuceContent(
                introduction = obj.optString("intro", ""),
                heroCaption = obj.optString("heroCaption", ""),
                objectives = objectives,
                steps = steps,
                mistakesToAvoid = mistakes,
                conclusion = obj.optString("conclusion", "")
            )
        } else {
            val arr = JSONArray(trimmed)
            val steps = buildList {
                for (i in 0 until arr.length()) {
                    val s = arr.getJSONObject(i)
                    add(
                        RichAstuceStep(
                            title = s.optString("title", "Étape ${i + 1}"),
                            description = s.optString("description", ""),
                            imageUri = s.optString("imageUri", "").takeIf { it.isNotBlank() },
                            imageCaption = s.optString("imageCaption", "").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
            RichAstuceContent(steps = steps)
        }
    } catch (_: Exception) {
        RichAstuceContent()
    }
}
