package com.example.data.seed

import com.example.data.local.*
import com.example.data.model.*

object DatabaseSeeder {

    suspend fun seedAll(
        userDao: UserDao,
        documentDao: DocumentDao,
        badgeDao: BadgeDao,
        notificationDao: NotificationDao,
        readingDao: ReadingDao? = null,
        interactionDao: InteractionDao? = null
    ) {
        // 1. Seed Users (Default student)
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

        userDao.insertUser(defaultStudent)

        // 2. Seed Real Educational Badges Catalog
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
            BadgeEntity(id = "badge_streak_7", code = "STREAK_7", title = "Flamme Olympique", description = "7 jours d'assiduité scolaire exemplaire", iconName = "whatshot", targetThreshold = 7),

            // Favoris & Téléchargements
            BadgeEntity(id = "badge_fav_1", code = "FIRST_FAV", title = "Coup de Cœur", description = "Ajouter 1 document dans vos favoris", iconName = "favorite", targetThreshold = 1),
            BadgeEntity(id = "badge_dl_1", code = "FIRST_DOWNLOAD", title = "Mode Hors-Ligne", description = "Télécharger 1 document pour réviser sans connexion", iconName = "download", targetThreshold = 1)
        )
        badgeDao.insertBadges(badges)
        seedStarterCurriculumDocumentsIfEmpty(documentDao)
    }

    suspend fun seedStarterCurriculumDocumentsIfEmpty(documentDao: DocumentDao) {
        if (documentDao.getAllDocumentIds().isNotEmpty()) return
        val now = System.currentTimeMillis()
        val starters = listOf(
            DocumentEntity(
                id = "starter_math_bepc_2025",
                title = "BEPC 2025 : Épreuve de Mathématiques (1er Tour)",
                description = "Sujet officiel complet de mathématiques du BEPC avec calculs numériques, fonctions, vecteurs et problème de synthèse.",
                subject = "Mathématiques",
                gradeLevel = "3e",
                docType = "Sujet",
                category = "BEPC",
                year = 2025,
                sessionTour = "1er Tour",
                authorName = "MENAPLN Burkina Faso",
                authorId = "official_curriculum",
                downloadCount = 42,
                readCount = 85,
                rating = 4.8f,
                pageCount = 4,
                durationOrCoeff = "Durée: 2h00 • Coeff: 3",
                fileSizeFormatted = "1.2 Mo",
                isVerifiedByAdmin = true,
                publicationDateMillis = now - 86_400_000L * 2,
                contentKeywords = "BEPC 2025 mathématiques fractions équations vecteurs problème",
                pdfSamplePagesJson = buildSampleMathBepcPdfJson()
            ),
            DocumentEntity(
                id = "starter_math_corrige_bepc_2025",
                title = "Corrigé Officiel BEPC 2025 : Mathématiques",
                description = "Correction détaillée étape par étape avec barème conforme MENAPLN.",
                subject = "Mathématiques",
                gradeLevel = "3e",
                docType = "Corrigé",
                category = "BEPC",
                year = 2025,
                sessionTour = "1er Tour",
                authorName = "MENAPLN Burkina Faso",
                authorId = "official_curriculum",
                downloadCount = 39,
                readCount = 74,
                rating = 4.9f,
                pageCount = 6,
                durationOrCoeff = "Barème sur 20 pts",
                fileSizeFormatted = "1.4 Mo",
                isVerifiedByAdmin = true,
                publicationDateMillis = now - 86_400_000L * 3,
                contentKeywords = "corrigé BEPC mathématiques factorisation équation PPCM",
                pdfSamplePagesJson = buildSampleMathCorrigePdfJson()
            ),
            DocumentEntity(
                id = "starter_pc_elec_3e_2nde_bep1",
                title = "Cours & Exercices : Loi d'Ohm, Puissance et Énergie Électrique",
                description = "Rappels essentiels U = R × I, P = U × I, E = P × t et exercices types d'électricité pour 3e, 2nde et BEP 1.",
                subject = "Physique-Chimie",
                gradeLevel = "BEP 1",
                docType = "Cours",
                category = "Cours",
                year = 2025,
                sessionTour = "Annuel",
                authorName = "Enseignement Technique BF",
                authorId = "official_curriculum",
                downloadCount = 34,
                readCount = 61,
                rating = 4.7f,
                pageCount = 5,
                durationOrCoeff = "Fiche complète • Coeff: 3",
                fileSizeFormatted = "980 Ko",
                isVerifiedByAdmin = true,
                publicationDateMillis = now - 86_400_000L * 4,
                contentKeywords = "électricité loi ohm puissance énergie circuit BEP 1 physique chimie",
                pdfSamplePagesJson = buildSamplePcPdfJson()
            ),
            DocumentEntity(
                id = "starter_bep1_electrotech_fiches",
                title = "Électrotechnique BEP 1 : Circuits Série, Parallèle & Sécurité",
                description = "Bases du câblage industriel, lois de Kirchhoff, grandeurs électriques et schémas normalisés en atelier BEP.",
                subject = "Électrotechnique",
                gradeLevel = "BEP 1",
                docType = "Cours",
                category = "Cours",
                year = 2025,
                sessionTour = "Annuel",
                authorName = "Lycée Technique National",
                authorId = "official_curriculum",
                downloadCount = 29,
                readCount = 54,
                rating = 4.8f,
                pageCount = 6,
                durationOrCoeff = "Module 1 • Coeff: 4",
                fileSizeFormatted = "1.1 Mo",
                isVerifiedByAdmin = true,
                publicationDateMillis = now - 86_400_000L * 5,
                contentKeywords = "électrotechnique BEP 1 kirchhoff tension intensité schéma électrique sécurité",
                pdfSamplePagesJson = """[{"pageNumber":1,"sectionHeader":"ENSEIGNEMENT TECHNIQUE • BEP 1","title":"FONDAMENTAUX D'ÉLECTROTECHNIQUE","textBody":"1. Grandeurs électriques fondamentales :\n• Tension électrique U en Volts (V)\n• Intensité du courant I en Ampères (A)\n• Résistance électrique R en Ohms (Ω)\n\n2. Lois des nœuds et des mailles (Kirchhoff) :\n• Dans un circuit série, l'intensité est identique partout et les tensions s'additionnent : U = U1 + U2.\n• Dans un circuit en dérivation, la tension est identique aux bornes de chaque branche et les courants s'additionnent : I = I1 + I2.\n\n3. Protection des personnes et des installations :\nDisjoncteur divisionnaire, interrupteur différentiel 30 mA et mise à la terre.","exercises":[{"number":"EXERCICE D'ATELIER","points":"10 points","instructions":"Un atelier comporte deux lampes montées en dérivation sous U = 230 V, absorbant I1 = 0,45 A et I2 = 0,65 A.","questions":["1. Calculer l'intensité totale I appelée sur la ligne.","2. Déterminer la puissance totale consommée P."],"solutionPreview":"I = 1,10 A ; P = 253 W"}],"notesFooter":"Page 1 sur 6 • Programme BEP 1 Électrotechnique"}]"""
            ),
            DocumentEntity(
                id = "starter_fr_3e_compo",
                title = "Composition de Français : L'Engagement de la Jeunesse",
                description = "Texte d'étude, questions de compréhension, maniement de la langue et sujet d'expression écrite corrigé.",
                subject = "Français",
                gradeLevel = "3e",
                docType = "Devoir",
                category = "Composition",
                year = 2025,
                sessionTour = "1er Trimestre",
                authorName = "MENAPLN Burkina Faso",
                authorId = "official_curriculum",
                downloadCount = 27,
                readCount = 50,
                rating = 4.6f,
                pageCount = 3,
                durationOrCoeff = "Durée: 2h00 • Coeff: 3",
                fileSizeFormatted = "850 Ko",
                isVerifiedByAdmin = true,
                publicationDateMillis = now - 86_400_000L * 6,
                contentKeywords = "français composition compréhension grammaire rédaction jeunesse 3e BEP",
                pdfSamplePagesJson = buildSampleFrancaisPdfJson()
            ),
            DocumentEntity(
                id = "starter_svt_3e_repro",
                title = "Cours de SVT : La Reproduction Humaine et Cycle Ovarien",
                description = "Fiche illustrée sur l'appareil reproducteur, les cycles hormonaux, la fécondation et la prévention.",
                subject = "SVT",
                gradeLevel = "3e",
                docType = "Cours",
                category = "Cours",
                year = 2025,
                sessionTour = "Annuel",
                authorName = "MENAPLN Burkina Faso",
                authorId = "official_curriculum",
                downloadCount = 25,
                readCount = 47,
                rating = 4.7f,
                pageCount = 8,
                durationOrCoeff = "Chapitre 3",
                fileSizeFormatted = "1.5 Mo",
                isVerifiedByAdmin = true,
                publicationDateMillis = now - 86_400_000L * 7,
                contentKeywords = "SVT reproduction humaine cycle ovarien fécondation gamète",
                pdfSamplePagesJson = buildSampleSvtPdfJson()
            ),
            DocumentEntity(
                id = "starter_hg_3e_examen_blanc",
                title = "Histoire-Géographie : Décolonisation et Agriculture au Burkina",
                description = "Examen blanc commenté : indépendance de la Haute-Volta, RDA, contraintes climatiques et solutions agricoles.",
                subject = "Histoire-Géographie",
                gradeLevel = "3e",
                docType = "Sujet",
                category = "Examen",
                year = 2025,
                sessionTour = "Examen Blanc",
                authorName = "MENAPLN Burkina Faso",
                authorId = "official_curriculum",
                downloadCount = 24,
                readCount = 45,
                rating = 4.6f,
                pageCount = 3,
                durationOrCoeff = "Durée: 2h00 • Coeff: 2",
                fileSizeFormatted = "920 Ko",
                isVerifiedByAdmin = true,
                publicationDateMillis = now - 86_400_000L * 8,
                contentKeywords = "histoire géographie décolonisation Burkina Faso agriculture RDA",
                pdfSamplePagesJson = buildSampleHgPdfJson()
            ),
            DocumentEntity(
                id = "starter_philo_tle_bac_2024",
                title = "BAC 2024 : Épreuve de Philosophie (Séries A et D)",
                description = "Sujets officiels de dissertation (État et liberté, science et existence) et commentaire de Descartes.",
                subject = "Philosophie",
                gradeLevel = "Tle",
                docType = "Sujet",
                category = "BAC",
                year = 2024,
                sessionTour = "Session Normale",
                authorName = "Office du Baccalauréat",
                authorId = "official_curriculum",
                downloadCount = 31,
                readCount = 60,
                rating = 4.8f,
                pageCount = 2,
                durationOrCoeff = "Durée: 4h00 • Coeff: 2",
                fileSizeFormatted = "760 Ko",
                isVerifiedByAdmin = true,
                publicationDateMillis = now - 86_400_000L * 9,
                contentKeywords = "philosophie BAC dissertation État liberté science Descartes",
                pdfSamplePagesJson = buildSamplePhiloPdfJson()
            ),
            DocumentEntity(
                id = "starter_math_bacd_2024",
                title = "BAC D 2024 : Épreuve de Mathématiques (Nombres Complexes)",
                description = "Session normale BAC D : équations dans C, plan complexe et probabilités.",
                subject = "Mathématiques",
                gradeLevel = "Tle",
                docType = "Sujet",
                category = "BAC",
                year = 2024,
                sessionTour = "Session Normale",
                authorName = "Office du Baccalauréat",
                authorId = "official_curriculum",
                downloadCount = 36,
                readCount = 68,
                rating = 4.9f,
                pageCount = 8,
                durationOrCoeff = "Durée: 4h00 • Coeff: 4",
                fileSizeFormatted = "1.8 Mo",
                isVerifiedByAdmin = true,
                publicationDateMillis = now - 86_400_000L * 10,
                contentKeywords = "mathématiques BAC D nombres complexes discriminant plan complexe",
                pdfSamplePagesJson = buildSampleMathBacDPdfJson()
            ),
            DocumentEntity(
                id = "starter_math_6e_fractions",
                title = "Mathématiques 6e : Les Fractions Simples et Décimales",
                description = "Cours clair et exemples guidés sur les partages, simplifications et additions de fractions.",
                subject = "Mathématiques",
                gradeLevel = "6e",
                docType = "Cours",
                category = "Cours",
                year = 2025,
                sessionTour = "Annuel",
                authorName = "MENAPLN Burkina Faso",
                authorId = "official_curriculum",
                downloadCount = 21,
                readCount = 38,
                rating = 4.5f,
                pageCount = 4,
                durationOrCoeff = "Chapitre 4",
                fileSizeFormatted = "740 Ko",
                isVerifiedByAdmin = true,
                publicationDateMillis = now - 86_400_000L * 11,
                contentKeywords = "mathématiques 6e fractions décimales dénominateur numérateur",
                pdfSamplePagesJson = buildSampleMath6ePdfJson()
            )
        )
        documentDao.insertDocuments(starters)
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
        val testJunkIds = listOf(
            "doc_test_1",
            "doc_test_2",
            "test_check_perm"
        )
        for (id in testJunkIds) {
            documentDao.deleteDocumentById(id)
        }
    }

    suspend fun seedNovelsIfMissing(documentDao: DocumentDao) {
        // Purge only junk test documents
        purgeSeededNovels(documentDao)
    }

    suspend fun seedLearningHubData(
        videoDao: EducationalVideoDao,
        quizDao: QuizDao,
        flashcardDao: FlashcardDao
    ) {
        if (videoDao.getVideoCount() > 0) return

        val videos = listOf(
            // --- 3e (BEPC) ---
            EducationalVideoEntity(
                id = "vid_math_3e_thales",
                youtubeVideoId = "3f4_wBq3CqU",
                title = "Théorème de Thalès et sa réciproque",
                channelTitle = "Écoles au Burkina",
                playlistId = "PLODyIFBfIFMemqYgzl0Xe_-TvyOysG1IS",
                gradeLevel = "3e",
                subject = "Mathématiques",
                durationText = "22 min",
                thumbnailUrl = "https://img.youtube.com/vi/3f4_wBq3CqU/hqdefault.jpg",
                summaryText = "Démonstrations pas à pas, calcul des longueurs, rapports de proportionnalité et justification de droites parallèles."
            ),
            EducationalVideoEntity(
                id = "vid_pc_3e_oxydo",
                youtubeVideoId = "M7lc1UVf-VE",
                title = "Notion d'Oxydoréduction et Réactions Chimiques",
                channelTitle = "Écoles au Burkina",
                playlistId = "PLODyIFBfIFMemqYgzl0Xe_-TvyOysG1IS",
                gradeLevel = "3e",
                subject = "Physique-Chimie",
                durationText = "19 min",
                thumbnailUrl = "https://img.youtube.com/vi/M7lc1UVf-VE/hqdefault.jpg",
                summaryText = "Comprendre les gains et pertes d'électrons, les agents oxydants et réducteurs, et l'équilibrage des équations-bilans."
            ),
            EducationalVideoEntity(
                id = "vid_svt_3e_digestion",
                youtubeVideoId = "b9nJj8_gq7c",
                title = "La Digestion et l'Absorption des Nutriments",
                channelTitle = "Écoles au Burkina",
                playlistId = "PLODyIFBfIFMemqYgzl0Xe_-TvyOysG1IS",
                gradeLevel = "3e",
                subject = "SVT",
                durationText = "25 min",
                thumbnailUrl = "https://img.youtube.com/vi/b9nJj8_gq7c/hqdefault.jpg",
                summaryText = "Action des enzymes digestives (amylase, pepsine), transformation des aliments et passage dans le sang au niveau des villosités."
            ),
            EducationalVideoEntity(
                id = "vid_fr_3e_subordonnees",
                youtubeVideoId = "L_LUpnjgPso",
                title = "Les Propositions Subordonnées Conjonctives",
                channelTitle = "Écoles au Burkina",
                playlistId = "PLODyIFBfIFMemqYgzl0Xe_-TvyOysG1IS",
                gradeLevel = "3e",
                subject = "Français",
                durationText = "16 min",
                thumbnailUrl = "https://img.youtube.com/vi/L_LUpnjgPso/hqdefault.jpg",
                summaryText = "Distinguer la subordonnée complétive de la circonstancielle de cause, conséquence et but pour l'épreuve de dictée-questions."
            ),

            // --- Terminale (BAC) ---
            EducationalVideoEntity(
                id = "vid_math_tle_complexes",
                youtubeVideoId = "kJQP7kiw5Fk",
                title = "Nombres Complexes : Forme Trigonométrique et Module",
                channelTitle = "Écoles au Burkina",
                playlistId = "PLODyIFBfIFMemqYgzl0Xe_-TvyOysG1IS",
                gradeLevel = "Tle",
                subject = "Mathématiques",
                durationText = "31 min",
                thumbnailUrl = "https://img.youtube.com/vi/kJQP7kiw5Fk/hqdefault.jpg",
                summaryText = "Module, argument, formules d'Euler et de Moivre, résolution des équations du second degré à coefficients complexes."
            ),
            EducationalVideoEntity(
                id = "vid_pc_tle_mouvement",
                youtubeVideoId = "fJ9rUzIMcZQ",
                title = "Lois de Newton et Mouvement dans un Champ Uniforme",
                channelTitle = "Écoles au Burkina",
                playlistId = "PLODyIFBfIFMemqYgzl0Xe_-TvyOysG1IS",
                gradeLevel = "Tle",
                subject = "Physique-Chimie",
                durationText = "28 min",
                thumbnailUrl = "https://img.youtube.com/vi/fJ9rUzIMcZQ/hqdefault.jpg",
                summaryText = "Application du principe fondamental de la dynamique, équations horaires et trajectoire parabolique du projectile."
            ),
            EducationalVideoEntity(
                id = "vid_philo_tle_conscience",
                youtubeVideoId = "ysz5S6PUM-U",
                title = "La Conscience, l'Inconscient et le Sujet",
                channelTitle = "Écoles au Burkina",
                playlistId = "PLODyIFBfIFMemqYgzl0Xe_-TvyOysG1IS",
                gradeLevel = "Tle",
                subject = "Philosophie",
                durationText = "24 min",
                thumbnailUrl = "https://img.youtube.com/vi/ysz5S6PUM-U/hqdefault.jpg",
                summaryText = "Problématique de la connaissance de soi : Descartes, Freud et la critique de l'illusion de la maîtrise consciente."
            ),
            EducationalVideoEntity(
                id = "vid_hg_tle_guerrefroide",
                youtubeVideoId = "aqz-KE-bpKQ",
                title = "Les Grandes Phases de la Guerre Froide (1947-1991)",
                channelTitle = "Écoles au Burkina",
                playlistId = "PLODyIFBfIFMemqYgzl0Xe_-TvyOysG1IS",
                gradeLevel = "Tle",
                subject = "Histoire-Géographie",
                durationText = "21 min",
                thumbnailUrl = "https://img.youtube.com/vi/aqz-KE-bpKQ/hqdefault.jpg",
                summaryText = "Bipolarisation du monde, crises majeures (Berlin, Cuba), coexistence pacifique et effondrement du bloc soviétique."
            ),

            // --- 6e / 5e / 4e / 2nde ---
            EducationalVideoEntity(
                id = "vid_math_6e_fractions",
                youtubeVideoId = "kJQP7kiw5Fk",
                title = "Fractions et Nombres Décimaux : Notions de Base",
                channelTitle = "Écoles au Burkina",
                playlistId = "PLODyIFBfIFMemqYgzl0Xe_-TvyOysG1IS",
                gradeLevel = "6e",
                subject = "Mathématiques",
                durationText = "15 min",
                thumbnailUrl = "https://img.youtube.com/vi/kJQP7kiw5Fk/hqdefault.jpg",
                summaryText = "Représentation graphique, simplification de fractions et calculs élémentaires sur les partages."
            ),
            EducationalVideoEntity(
                id = "vid_svt_4e_plaques",
                youtubeVideoId = "3f4_wBq3CqU",
                title = "La Tectonique des Plaques et le Volcanisme",
                channelTitle = "Écoles au Burkina",
                playlistId = "PLODyIFBfIFMemqYgzl0Xe_-TvyOysG1IS",
                gradeLevel = "4e",
                subject = "SVT",
                durationText = "20 min",
                thumbnailUrl = "https://img.youtube.com/vi/3f4_wBq3CqU/hqdefault.jpg",
                summaryText = "Structure interne du globe, dorsales océaniques, zones de subduction et phénomènes sismiques."
            )
        )
        videoDao.insertVideos(videos)

        // Seed companion Quiz for Thalès
        val quizThales = QuizEntity(
            id = "quiz_thales_3e",
            sourceId = "vid_math_3e_thales",
            sourceType = "VIDEO",
            title = "Quiz : Théorème de Thalès (3e)",
            gradeLevel = "3e",
            subject = "Mathématiques",
            bestScore = 0,
            totalQuestions = 3,
            timesTaken = 0
        )
        val questionsThales = listOf(
            QuizQuestionEntity(
                id = "q_thales_1",
                quizId = "quiz_thales_3e",
                questionText = "Quelle est la condition géométrique indispensable pour appliquer le théorème de Thalès ?",
                optionA = "Deux angles droits consécutifs",
                optionB = "Deux droites sécantes coupées par deux parallèles",
                optionC = "Un triangle équilatéral parfait",
                optionD = "Un cercle circonscrit",
                correctOptionIndex = 1,
                explanation = "Le théorème de Thalès requiert que deux droites sécantes soient coupées par deux droites strictement parallèles."
            ),
            QuizQuestionEntity(
                id = "q_thales_2",
                quizId = "quiz_thales_3e",
                questionText = "Si (DE) // (BC) dans ABC avec D sur [AB] et E sur [AC], quel rapport est correct ?",
                optionA = "AD/AB = AE/AC = DE/BC",
                optionB = "AD/AC = AE/AB",
                optionC = "AB/DE = AC/BC",
                optionD = "AD * AB = AE * AC",
                correctOptionIndex = 0,
                explanation = "D'après la propriété directe, les rapports des côtés correspondants sont égaux : AD/AB = AE/AC = DE/BC."
            ),
            QuizQuestionEntity(
                id = "q_thales_3",
                quizId = "quiz_thales_3e",
                questionText = "À quoi sert la réciproque du théorème de Thalès ?",
                optionA = "À calculer l'aire d'un disque",
                optionB = "À déterminer la longueur d'une hauteur",
                optionC = "À démontrer que deux droites sont parallèles",
                optionD = "À trouver le milieu d'un segment",
                correctOptionIndex = 2,
                explanation = "La réciproque sert à prouver le parallélisme de deux droites lorsque les rapports de longueurs sont égaux et les points alignés dans le même ordre."
            )
        )
        quizDao.insertQuiz(quizThales)
        quizDao.insertQuestions(questionsThales)

        // Seed companion Flashcard Deck
        val deckThales = FlashcardDeckEntity(
            id = "deck_thales_3e",
            sourceId = "vid_math_3e_thales",
            title = "Formules Clés : Thalès & Pythagore",
            gradeLevel = "3e",
            subject = "Mathématiques",
            cardCount = 3,
            masteredCount = 0
        )
        val cardsThales = listOf(
            FlashcardItemEntity(
                id = "card_th_1",
                deckId = "deck_thales_3e",
                question = "Théorème direct de Thalès (utilité principale)",
                answer = "Calculer la longueur d'un segment inconnu dans une configuration de droites parallèles sécantes.",
                isMastered = false
            ),
            FlashcardItemEntity(
                id = "card_th_2",
                deckId = "deck_thales_3e",
                question = "Réciproque de Thalès (utilité principale)",
                answer = "Démontrer que deux droites sont parallèles à partir de l'égalité des rapports et de l'ordre d'alignement.",
                isMastered = false
            ),
            FlashcardItemEntity(
                id = "card_th_3",
                deckId = "deck_thales_3e",
                question = "Différence entre Thalès et Pythagore",
                answer = "Thalès s'intéresse au parallélisme et à la proportionnalité ; Pythagore s'applique au triangle rectangle pour l'orthogonalité.",
                isMastered = false
            )
        )
        flashcardDao.insertDeck(deckThales)
        flashcardDao.insertItems(cardsThales)
    }
}

