package com.example.data.seed

import com.example.data.local.*
import com.example.data.model.*

object DatabaseSeeder {

    suspend fun seedAll(
        userDao: UserDao,
        documentDao: DocumentDao,
        badgeDao: BadgeDao,
        notificationDao: NotificationDao
    ) {
        // 1. Seed Users (Default student + 2 secure admin accounts)
        val defaultStudent = UserEntity(
            id = "student_mohamed_1",
            email = "mohamedt@email.com",
            fullName = "Mohamed Traoré",
            gradeLevel = "3e",
            schoolName = "Lycée Philippe Zinda Kaboré",
            city = "Ouagadougou",
            seriesOrOption = "Enseignement Général",
            preferredSubjects = "Mathématiques, Physique-Chimie, SVT",
            role = "USER",
            profilePhotoUri = null,
            isVerified = true,
            isProfileCompleted = true,
            readingGoalPagesPerWeek = 40,
            createdAt = System.currentTimeMillis() - 86400000L * 14
        )

        // 2 secure admin accounts (passwords hashed on server-side architecture)
        val admin1 = UserEntity(
            id = "admin_bf_1",
            email = "admin@bibliobf.org",
            fullName = "Direction Pédagogique Bibliobf",
            gradeLevel = "Terminale",
            schoolName = "MENAPLN Burkina Faso",
            city = "Ouagadougou",
            seriesOrOption = "Enseignement Général & Technique",
            preferredSubjects = "Toutes les matières",
            role = "ADMIN",
            profilePhotoUri = null,
            isVerified = true,
            isProfileCompleted = true,
            createdAt = System.currentTimeMillis() - 86400000L * 60
        )

        val admin2 = UserEntity(
            id = "admin_bf_2",
            email = "inspecteur.ouaga@bibliobf.org",
            fullName = "Inspecteur Académique MENAPLN",
            gradeLevel = "Terminale",
            schoolName = "Inspection Régionale du Centre",
            city = "Ouagadougou",
            seriesOrOption = "Enseignement Général",
            preferredSubjects = "Toutes les matières",
            role = "ADMIN",
            profilePhotoUri = null,
            isVerified = true,
            isProfileCompleted = true,
            createdAt = System.currentTimeMillis() - 86400000L * 60
        )

        userDao.insertUser(defaultStudent)
        userDao.insertUser(admin1)
        userDao.insertUser(admin2)

        // 2. Seed Badges
        val badges = listOf(
            // Lectures
            BadgeEntity(id = "badge_read_1", code = "FIRST_READ", title = "Premier Pas", description = "Consulter et lire votre 1er document", iconName = "auto_stories", targetThreshold = 1),
            BadgeEntity(id = "badge_read_5", code = "READ_5", title = "Lecteur Curieux", description = "Lire 5 fiches ou devoirs différents", iconName = "menu_book", targetThreshold = 5),
            BadgeEntity(id = "badge_read_15", code = "READ_15", title = "Lecteur Assidu", description = "Consulter 15 documents d'études", iconName = "school", targetThreshold = 15),
            BadgeEntity(id = "badge_read_30", code = "READ_30", title = "Savant du Faso", description = "Maîtriser 30 fiches et annales officielles", iconName = "emoji_events", targetThreshold = 30),

            // Téléversements & Partages
            BadgeEntity(id = "badge_upload_1", code = "FIRST_UPLOAD", title = "Premier Partage", description = "Partager 1 sujet ou document avec la communauté", iconName = "cloud_upload", targetThreshold = 1),
            BadgeEntity(id = "badge_upload_3", code = "UPLOAD_3", title = "Contributeur Solidaire", description = "Téléverser 3 documents utiles pour vos camarades", iconName = "share", targetThreshold = 3),
            BadgeEntity(id = "badge_upload_5", code = "UPLOAD_5", title = "Pilier Communautaire", description = "Partager 5 fiches ou corrigés d'excellence", iconName = "volunteer_activism", targetThreshold = 5),

            // Temps passé sur l'application
            BadgeEntity(id = "badge_time_15m", code = "TIME_15M", title = "Échauffement Studieux", description = "Passer au moins 15 minutes à réviser", iconName = "timer", targetThreshold = 15),
            BadgeEntity(id = "badge_time_1h", code = "TIME_1H", title = "Concentration d'Or", description = "Cumuler 1 heure (60 min) d'apprentissage", iconName = "hourglass_bottom", targetThreshold = 60),
            BadgeEntity(id = "badge_time_3h", code = "TIME_3H", title = "Marathonien de l'Étude", description = "Atteindre 3 heures (180 min) de révision", iconName = "psychology", targetThreshold = 180),
            BadgeEntity(id = "badge_time_10h", code = "TIME_10H", title = "Maître du Savoir", description = "Accumuler 10 heures (600 min) d'étude sur l'app", iconName = "military_tech", targetThreshold = 600),

            // Régularité & Séries
            BadgeEntity(id = "badge_streak_3", code = "STREAK_3", title = "Discipline de Fer", description = "Étudier au moins 3 jours différents", iconName = "local_fire_department", targetThreshold = 3),
            BadgeEntity(id = "badge_streak_7", code = "STREAK_7", title = "Flamme Olympique", description = "7 jours d'assiduité scolaire exemplaire", iconName = "whatshot", targetThreshold = 7)
        )
        badgeDao.insertBadges(badges)

        // 3. Seed Notifications
        val notifications = listOf(
            NotificationEntity(
                id = "notif_welcome",
                userId = "student_mohamed_1",
                title = "Bienvenue sur BiblioBF !",
                message = "Explore les épreuves officielles et cours disponibles et commence tes révisions personnalisées.",
                type = "RECOMMENDATION",
                timestamp = System.currentTimeMillis() - 86400000L * 2,
                isRead = false,
                targetDocId = null
            )
        )
        notificationDao.insertNotifications(notifications)
    }

    private fun buildSampleMathBepcPdfJson(): String {
        return """
        [
          {
            "pageNumber": 1,
            "sectionHeader": "BURKINA FASO • MINISTÈRE DE L'ÉDUCATION NATIONALE",
            "title": "EXAMEN DU BEPC — SESSION 2025\nÉPREUVE DE MATHÉMATIQUES (1er Tour)",
            "textBody": "Durée : 2 heures • Coefficient : 3\nL'usage de la calculatrice n'est pas autorisé. La clarté des raisonnements et la propreté de la copie seront prises en compte.",
            "exercises": [
              {
                "number": "EXERCICE 1",
                "points": "5 points",
                "instructions": "Calculs numériques et calcul littéral :",
                "questions": [
                  "1. Calculer A = (3/4) + (5/6) - (2/3) et donner le résultat sous forme d'une fraction irréductible.",
                  "2. Résoudre dans R l'équation : 2x - 3 = 7.",
                  "3. Factoriser l'expression algébrique : B = x² - 5x + 6."
                ],
                "solutionPreview": "A = 11/12 ; x = 5 ; B = (x - 2)(x - 3)"
              },
              {
                "number": "EXERCICE 2",
                "points": "5 points",
                "instructions": "Étude d'une fonction numérique f définie sur R par f(x) = 2x² - 3x + 1 :",
                "questions": [
                  "a) Calculer f(2) et f(-1).",
                  "b) Développer et réduire l'expression : E = (x + 1)(2x - 1).",
                  "c) Résoudre dans R l'équation : 2x² - 3x + 1 = 0."
                ],
                "solutionPreview": "f(2) = 3 ; f(-1) = 6 ; E = 2x² + x - 1 ; Solutions : x = 1 ou x = 1/2"
              }
            ],
            "notesFooter": "Page 1 sur 4 • Direction des Examens et Concours"
          },
          {
            "pageNumber": 2,
            "sectionHeader": "BEPC 2025 • MATHÉMATIQUES (Suite)",
            "title": "GÉOMÉTRIE DANS LE PLAN",
            "textBody": "Dans un repère orthonormé (O, I, J), on considère les points A(2 ; 3), B(-1 ; 1) et C(4 ; 0).",
            "exercises": [
              {
                "number": "EXERCICE 3",
                "points": "5 points",
                "instructions": "Vecteurs et repérage :",
                "questions": [
                  "1. Placer les points A, B et C dans le repère.",
                  "2. Déterminer les coordonnées des vecteurs AB et BC.",
                  "3. Calculer les distances AB, BC et AC. En déduire la nature du triangle ABC.",
                  "4. Déterminer les coordonnées du point D tel que ABCD soit un parallélogramme."
                ],
                "solutionPreview": "AB(-3, -2) ; BC(5, -1) ; D(7, 2)"
              }
            ],
            "notesFooter": "Page 2 sur 4 • Tournez la page S.V.P."
          },
          {
            "pageNumber": 3,
            "sectionHeader": "BEPC 2025 • MATHÉMATIQUES (Suite)",
            "title": "PROBLÈME DE SYNTHÈSE",
            "textBody": "Un groupement maraîcher à Koudougou dispose d'un terrain rectangulaire de périmètre 120 mètres. La longueur dépasse la largeur de 20 mètres.",
            "exercises": [
              {
                "number": "PROBLÈME",
                "points": "5 points",
                "instructions": "Modélisation et optimisation :",
                "questions": [
                  "1. Déterminer la longueur et la largeur de ce terrain.",
                  "2. Calculer l'aire du terrain en m².",
                  "3. Le groupement réserve 40% de la surface pour la culture des tomates et le reste pour les oignons. Calculer la surface allouée à chaque culture."
                ],
                "solutionPreview": "Longueur = 40m, Largeur = 20m ; Aire = 800 m² ; Tomates = 320 m², Oignons = 480 m²"
              }
            ],
            "notesFooter": "Page 3 sur 4 • Fin de l'épreuve écrite"
          }
        ]
        """.trimIndent()
    }

    private fun buildSampleMathCorrigePdfJson(): String {
        return """
        [
          {
            "pageNumber": 1,
            "sectionHeader": "CORRIGÉ OFFICIEL • BEPC 2025",
            "title": "CORRIGÉ DÉTAILLÉ DE L'ÉPREUVE DE MATHS",
            "textBody": "Barème officiel de notation sur 20 points.",
            "exercises": [
              {
                "number": "SOLUTION EXERCICE 1",
                "points": "5 points (2 + 1.5 + 1.5)",
                "instructions": "1. Calcul de A = 3/4 + 5/6 - 2/3 :\nLe PPCM de 4, 6 et 3 est 12.\nA = (3×3)/12 + (5×2)/12 - (2×4)/12 = (9 + 10 - 8)/12 = 11/12.\n\n2. Résolution de 2x - 3 = 7 :\n2x = 7 + 3 <=> 2x = 10 <=> x = 5. L'ensemble solution est S = {5}.\n\n3. Factorisation de B = x² - 5x + 6 :\nOn cherche deux nombres de somme -5 et de produit 6 : -2 et -3.\nB = (x - 2)(x - 3).",
                "questions": [],
                "solutionPreview": "Complet"
              }
            ],
            "notesFooter": "Page 1 sur 6 • Barème conforme MENAPLN"
          }
        ]
        """.trimIndent()
    }

    private fun buildSampleFrancaisPdfJson(): String {
        return """
        [
          {
            "pageNumber": 1,
            "sectionHeader": "COMPOSITION DE FRANÇAIS • CLASSE DE 3e",
            "title": "TEXTE : L'ENGAGEMENT DE LA JEUNESSE BURKINABÈ",
            "textBody": "« La jeunesse est le fer de lance du développement durable. Éduquer une fille ou un garçon, c'est semer les graines de la paix, du civisme et de la prospérité économique pour toute la nation... »\n\nI. QUESTIONS DE COMPRÉHENSION (4 pts)\n1. Quel est le thème principal du texte ?\n2. Citez deux devoirs du jeune citoyen évoqués par l'auteur.\n\nII. MANIEMENT DE LA LANGUE (6 pts)\n1. Donnez la nature et la fonction de la proposition soulignée.\n2. Mettez la phrase suivante à la voix passive.\n\nIII. EXPRESSION ÉCRITE / RÉDACTION (10 pts)\nSujet : Pensez-vous que les nouvelles technologies facilitent l'apprentissage des élèves ? Rédigez un texte argumentatif structuré avec des exemples précis.",
            "exercises": [],
            "notesFooter": "Page 1 sur 3"
          }
        ]
        """.trimIndent()
    }

    private fun buildSampleSvtPdfJson(): String {
        return """
        [
          {
            "pageNumber": 1,
            "sectionHeader": "SCIENCES DE LA VIE ET DE LA TERRE • 3e",
            "title": "CHAPITRE 3 : LA REPRODUCTION HUMAINE",
            "textBody": "1. L'appareil reproducteur masculin et féminin.\n2. La production continue des spermatozoïdes dès la puberté.\n3. Le cycle ovarien et le cycle utérin (durée moyenne de 28 jours).\n4. La fécondation a lieu dans le tiers supérieur de la trompe de Fallope.\n5. Les méthodes contraceptives modernes et la prévention des IST.",
            "exercises": [
              {
                "number": "ACTIVITÉ D'APPLICATION",
                "points": "Auto-évaluation",
                "instructions": "Questions de révision :",
                "questions": [
                  "1. Définir : gamète, puberté, nidation.",
                  "2. Schématiser et annoter la rencontre des gamètes."
                ]
              }
            ],
            "notesFooter": "Page 1 sur 8 • Schémas de synthèse"
          }
        ]
        """.trimIndent()
    }

    private fun buildSamplePcPdfJson(): String {
        return """
        [
          {
            "pageNumber": 1,
            "sectionHeader": "PHYSIQUE-CHIMIE • 3e / 2nde",
            "title": "ÉLECTRICITÉ : LOI D'OHM ET PUISSANCE",
            "textBody": "Rappel de cours :\n• Loi d'Ohm : U = R × I (U en Volts, R en Ohms, I en Ampères)\n• Puissance électrique : P = U × I (P en Watts)\n• Énergie électrique : E = P × t (E en Joules ou kWh)",
            "exercises": [
              {
                "number": "EXERCICE TYPE",
                "points": "5 points",
                "instructions": "Calcul sur une lampe de poche :",
                "questions": [
                  "1. Une résistance de 20 Ohms est traversée par un courant de 0.5 A. Calculer la tension U à ses bornes.",
                  "2. Calculer la puissance consommée par ce récepteur."
                ]
              }
            ],
            "notesFooter": "Page 1 sur 5"
          }
        ]
        """.trimIndent()
    }

    private fun buildSampleHgPdfJson(): String {
        return """
        [
          {
            "pageNumber": 1,
            "sectionHeader": "HISTOIRE-GÉOGRAPHIE • 3e",
            "title": "EXAMEN BLANC : DÉCOLONISATION ET AGRICULTURE AU BURKINA",
            "textBody": "PREMIÈRE PARTIE : HISTOIRE\n1. Définir : Décolonisation, Union Française, RDA.\n2. Citez deux figures emblématiques de l'indépendance de la Haute-Volta (actuel Burkina Faso).\n\nDEUXIÈME PARTIE : GÉOGRAPHIE\n1. Expliquez deux contraintes majeures de l'agriculture burkinabè (climat sahélien, aléas pluviométriques).\n2. Proposez deux solutions modernes (aménagements hydro-agricoles, semences améliorées).",
            "exercises": [],
            "notesFooter": "Page 1 sur 3"
          }
        ]
        """.trimIndent()
    }

    private fun buildSamplePhiloPdfJson(): String {
        return """
        [
          {
            "pageNumber": 1,
            "sectionHeader": "BACCALAURÉAT BURKINABÈ • SESSION 2024",
            "title": "ÉPREUVE DE PHILOSOPHIE (Séries A et D)",
            "textBody": "Le candidat traitera au choix l'un des trois sujets suivants :\n\nSUJET 1 (Dissertation) :\nL'État est-il le garant ou l'obstacle de la liberté individuelle ?\n\nSUJET 2 (Dissertation) :\nLa science peut-elle répondre à toutes les interrogations de l'homme sur son existence ?\n\nSUJET 3 (Commentaire de texte) :\nExpliquez et discutez le texte de René Descartes extrait du Discours de la Méthode sur le doute méthodique.",
            "exercises": [],
            "notesFooter": "Page 1 sur 2 • Office du Baccalauréat"
          }
        ]
        """.trimIndent()
    }

    private fun buildSampleMathBacDPdfJson(): String {
        return """
        [
          {
            "pageNumber": 1,
            "sectionHeader": "BAC D 2024 • MATHÉMATIQUES",
            "title": "SESSION NORMALE — ÉPREUVE ÉCRITE",
            "textBody": "Durée : 4 heures • Coefficient : 4\n\nEXERCICE 1 (Nombres Complexes - 4 points)\nOn considère l'équation dans C : z² - (3 + 2i)z + 5 + i = 0.\n1. Calculer le discriminant et déterminer les solutions.\n2. Représenter les points images dans le plan complexe.",
            "exercises": [],
            "notesFooter": "Page 1 sur 8"
          }
        ]
        """.trimIndent()
    }

    private fun buildSampleMath6ePdfJson(): String {
        return """
        [
          {
            "pageNumber": 1,
            "sectionHeader": "MATHÉMATIQUES 6e • CYCLE 3",
            "title": "LES FRACTIONS SIMPLES ET DÉCIMALES",
            "textBody": "Une fraction représente le partage d'une unité en parts égales.\nExemple : 1/2 = la moitié, 1/4 = le quart.\nPour additionner deux fractions de même dénominateur, on additionne les numérateurs et on conserve le dénominateur commun.",
            "exercises": [],
            "notesFooter": "Page 1 sur 4"
          }
        ]
        """.trimIndent()
    }

    suspend fun purgeSeededNovels(documentDao: DocumentDao) {
        val seededMockIds = listOf(
            "doc_roman_une_si_longue_lettre",
            "doc_roman_crepuscule_temps_anciens",
            "doc_roman_enfant_noir",
            "doc_roman_parachutage",
            "doc_roman_soleils_independances",
            "doc_roman_alchimiste",
            "doc_roman_mystere_bobo",
            "doc_roman_contes_savane",
            "doc_bepc_math_2025_t1",
            "doc_bepc_math_2025_corrig",
            "doc_francais_3e_comp_2024",
            "doc_svt_3e_cours_repro",
            "doc_pc_3e_exos_electricite",
            "doc_hg_3e_bepc_blanc_2025",
            "doc_bac_philo_tle_2024",
            "doc_bac_math_tle_d_2024",
            "doc_6e_math_fractions",
            "doc_2nde_pc_mouvement"
        )
        for (id in seededMockIds) {
            documentDao.deleteDocumentById(id)
        }
    }

    suspend fun seedNovelsIfMissing(documentDao: DocumentDao) {
        // Automatic content generation disabled per user request
        purgeSeededNovels(documentDao)
    }
}
