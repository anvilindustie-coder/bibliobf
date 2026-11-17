package com.example.data.seed

import com.example.data.model.AstuceEntity

internal fun buildCat5And6Astuces(): List<AstuceEntity> = listOf(
    // =========================================================================
    // CATÉGORIE 5 : CONSEILS POUR LES PLUS PETITS (25 à 30)
    // =========================================================================
    buildRichAstuceEntity(
        id = "astuce_25",
        orderIndex = 25,
        title = "Comment apprendre à lire plus facilement ?",
        subtitle = "Des étapes douces et joyeuses pour passer des lettres aux premières histoires.",
        category = AstucesCategories.CAT_PRIMAIRE,
        gradeLevel = "Primaire (CP1 au CM2) • Début Collège",
        readingTimeMinutes = 5,
        difficultyLevel = "Facile",
        thumbnailUri = "drawable://astuce_prim_read_1794846923883",
        heroCaption = "Suivre la ligne avec le doigt aux côtés d'un parent rend la lecture rassurante et agréable.",
        introduction = "Au début de l'école primaire, voir toute une page remplie de lettres peut intimider un jeune élève. Parfois on hésite, on inverse des sons ou on a peur de se tromper à voix haute. Apprendre à lire devient beaucoup plus facile quand on avance pas à pas, un son et un mot à la fois, dans le calme et avec encouragement.",
        objectives = listOf(
            "Bien distinguer chaque lettre et le son qu'elle produit.",
            "Assembler facilement les consonnes et les voyelles en syllabes.",
            "Lire d'abord des mots simples puis de courtes phrases complètes.",
            "Prendre plaisir à lire 10 minutes par jour avec un adulte bienveillant."
        ),
        chapterSummary = "On apprend à lire facilement en maîtrisant d'abord le son de chaque lettre, en chantonnant l'assemblage des syllabes, en lisant des mots simples du quotidien, puis en lisant 10 minutes chaque jour à voix haute avec un parent ou un grand frère.",
        keyPoints = listOf(
            "Suivre les syllabes avec le doigt aide les yeux à ne pas sauter de ligne.",
            "Il vaut mieux lire 10 minutes chaque soir avec plaisir qu'une heure dans les larmes.",
            "Comprendre le sens du mot lu est aussi important que de bien le prononcer."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Bien reconnaître chaque lettre et son vrai son",
                description = "Avant d'aller vite, assure-toi de reconnaître chaque voyelle (a, e, i, o, u, y) et chaque consonne non seulement par son nom mais surtout par le son qu'elle fait (par exemple la lettre « m » fait le son « mmm », la lettre « s » fait « sss »). Joue à trouver des objets autour de toi qui commencent par ce son."
            ),
            RichAstuceStep(
                title = "Marier les sons pour former des syllabes",
                description = "Glisse ton doigt doucement sous les deux lettres pour les unir sans coupure : « b + a = ba », « m + a = ma », « l + i = li ». Entraîne-toi aussi sur les sons composés importants comme « ou », « on », « ch », « au » et « oi ».",
                imageUri = "diagram://reading_syllables_steps",
                imageCaption = "Progression naturelle : Lettres & sons → Syllabes (m+a=ma) → Mots simples → Courtes phrases."
            ),
            RichAstuceStep(
                title = "Lire des mots simples et vérifier leur sens",
                description = "Lis chaque syllabe l'une après l'autre puis redis le mot entier d'un seul souffle : « ma - man → maman », « é - co - le → école ». Demande-toi tout de suite ce que veut dire ce mot : lire, c'est voir des images dans sa tête !"
            ),
            RichAstuceStep(
                title = "Construire de petites phrases jour après jour",
                description = "Quand les mots deviennent faciles, assemble des phrases courtes de trois ou quatre mots (« Ali va à l'école. »). Respecte les petits arrêts aux points pour que la lecture ressemble à une vraie conversation."
            ),
            RichAstuceStep(
                title = "Lire chaque soir 10 minutes avec un adulte",
                description = "Installe-toi avec maman, papa, un grand frère ou une grande sœur. Lis une page à voix haute ; si un mot résiste, prends le temps de le décomposer sans te fâcher, puis relis la phrase une deuxième fois plus vite : tu seras fier de tes progrès !"
            )
        ),
        mistakesToAvoid = listOf(
            "Deviner la fin d'un mot au hasard après avoir lu seulement la première lettre.",
            "Comparer un enfant qui débute avec un élève plus grand.",
            "Forcer un enfant déjà très fatigué tard le soir."
        ),
        conclusion = "Chaque petite syllabe déchiffrée aujourd'hui ouvre demain la porte à de belles histoires et à toutes les matières de l'école. Bravo pour chaque minute de lecture !",
        keyTakeaway = "Suis les syllabes du doigt, redis le mot en entier et lis 10 minutes chaque jour avec le sourire."
    ),

    buildRichAstuceEntity(
        id = "astuce_26",
        orderIndex = 26,
        title = "Comment apprendre ses tables de multiplication ?",
        subtitle = "Retenir toutes les tables facilement grâce au sens concret, aux jeux et aux petites séries.",
        category = AstucesCategories.CAT_PRIMAIRE,
        gradeLevel = "Primaire (CE1 au CM2) • 6e",
        readingTimeMinutes = 5,
        difficultyLevel = "Facile",
        thumbnailUri = "drawable://astuce_prim_mult_1794847015095",
        heroCaption = "Manipuler des rangées de cubes ou de perles aide à comprendre ce que signifie vraiment multiplier.",
        introduction = "Apprendre toutes les tables de multiplication de 2 à 9 d'un seul coup semble énorme et ennuyeux ! Pourtant, la multiplication n'est qu'une addition répétée très pratique. Avec de petits trucs malins et quelques minutes de jeu chaque jour, tu peux retenir toutes tes tables sans jamais les oublier.",
        objectives = listOf(
            "Comprendre concrètement que multiplier c'est compter plusieurs paquets égaux.",
            "Utiliser des astuces intelligentes qui réduisent déjà de moitié ce qu'il faut retenir.",
            "Apprendre une seule table par semaine par séances courtes de 5 minutes.",
            "Vérifier sa rapidité sans regarder les réponses."
        ),
        chapterSummary = "Les tables de multiplication s'apprennent vite quand on comprend le principe des paquets égaux, qu'on sait que 3 × 7 = 7 × 3 (ce qui divise l'effort par deux), qu'on travaille une table à la fois pendant 5 minutes par jour et qu'on se teste avec des petits jeux.",
        keyPoints = listOf(
            "L'ordre ne change rien : 4 × 7 donne exactement le même résultat que 7 × 4 !",
            "Commence par les plus faciles (tables de 2, 5, 10), puis 3, 4, et garde 6, 7, 8, 9 pour la fin.",
            "5 minutes de jeu oral chaque jour suffisent pour connaître toutes ses tables en un mois."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Comprendre ce que veut dire multiplier avec des objets",
                description = "Avant d'apprendre par cœur, dessine ou pose des graines sur la table : 3 rangées de 4 graines, c'est 4 + 4 + 4 = 12, donc 3 × 4 = 12 ! Quand tu as compris cette image, tu peux même retrouver un résultat oublié en comptant vite."
            ),
            RichAstuceStep(
                title = "Utiliser le secret magique qui supprime la moitié des tables",
                description = "Rappelle-toi toujours que l'ordre ne change pas le produit : si tu connais 3 × 8 = 24, tu connais déjà 8 × 3 = 24 ! De même, la table de 2 c'est juste doubler le nombre, la table de 5 finit toujours par 0 ou 5, et la table de 10 ajoute simplement un zéro à la fin.",
                imageUri = "diagram://multiplication_grid_tricks",
                imageCaption = "Trois astuces clés : paquets égaux, commutativité (3×7 = 7×3) et astuce des doubles/dizaines."
            ),
            RichAstuceStep(
                title = "Apprendre une seule nouvelle table à la fois",
                description = "Ne mélange pas la table de 6 et la table de 7 le même soir. Choisis une seule table pour toute la semaine (par exemple la table de 4). Lis-la dans l'ordre le lundi, puis dans le désordre dès le mercredi."
            ),
            RichAstuceStep(
                title = "S'entraîner 5 minutes par jour avec des petits jeux",
                description = "Fabrique 10 petits cartons : devant tu écris « 6 × 4 = ? » et derrière la réponse « 24 ». Demande à un parent ou à un ami de tirer les cartes au hasard, ou fais un petit chrono : combien de bonnes réponses en 1 minute ?"
            ),
            RichAstuceStep(
                title = "Vérifier sans tricher et noter uniquement les 2 ou 3 calculs difficiles",
                description = "Tout le monde connaît vite 2 × 2 ou 5 × 5, mais beaucoup hésitent sur 7 × 8 = 56 ou 6 × 7 = 42. Écris ces trois calculs précis en gros sur une petite feuille au-dessus de ton coin devoir jusqu'à ce qu'ils deviennent automatiques !"
            )
        ),
        mistakesToAvoid = listOf(
            "Réciter toujours toute la table depuis « × 1 » dans sa tête pour trouver « × 8 ».",
            "Vouloir apprendre les tables de 6, 7, 8 et 9 toutes le même dimanche soir.",
            "Compter sur ses doigts indéfiniment sans s'entraîner dans le désordre."
        ),
        conclusion = "Connaître ses tables par cœur rend toutes les opérations, les divisions et les problèmes de géométrie rapides et faciles jusqu'au lycée !",
        keyTakeaway = "Travaille 1 seule table à la fois pendant 5 minutes par jour, surtout dans le désordre."
    ),

    buildRichAstuceEntity(
        id = "astuce_27",
        orderIndex = 27,
        title = "Comment améliorer son écriture et éviter les fautes ?",
        subtitle = "Prendre soin de la tenue du stylo, du tracé des lettres et de la relecture anti-fautes.",
        category = AstucesCategories.CAT_PRIMAIRE,
        gradeLevel = "Primaire (CP1 au CM2) • Début Collège",
        readingTimeMinutes = 5,
        difficultyLevel = "Facile",
        thumbnailUri = "drawable://astuce_prim_write_1794847015603",
        heroCaption = "Comparer une écriture pressée avec des lettres régulières bien posées sur la ligne donne envie de s'appliquer.",
        introduction = "Parfois on connaît très bien la bonne réponse, mais le cahier est plein de ratures, les lettres sortent des lignes et l'on perd des points en dictée par simple étourderie. Une belle écriture propre et une courte relecture attentive rendent le cahier agréable et font tout de suite gagner des points.",
        objectives = listOf(
            "Tenir correctement son stylo et placer sa feuille sans se crisper.",
            "Former des lettres régulières qui respectent les interlignes du cahier.",
            "Corriger les oublis simples grâce à une relecture ciblée en 3 vérifications.",
            "S'améliorer en dictée avec de courtes séances régulières."
        ),
        chapterSummary = "Bien écrire et éviter les fautes demande une bonne prise du stylo entre le pouce et l'index, des lettres de taille régulière posées sur la ligne, une courte dictée d'entraînement chaque semaine et une relecture systématique des majuscules, points et accords.",
        keyPoints = listOf(
            "Pose ton avant-bras sur la table, incline légèrement le cahier et ne serre pas trop fort le stylo.",
            "La relecture finale repère au moins la moitié des fautes d'étourderie (accords, « s » du pluriel, accents).",
            "Une phrase propre sans gribouillis se corrige avec un seul trait net tiré à la règle."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Bien tenir son stylo et installer sa posture",
                description = "Pince le stylo doucement entre le pouce et l'index, posé sur le majeur (sans écraser le doigt), à environ 2 centimètres de la pointe. Garde les deux pieds posés et la main libre posée à plat sur le cahier pour l'empêcher de bouger."
            ),
            RichAstuceStep(
                title = "Respecter les lignes et la hauteur des lettres",
                description = "Assieds chaque lettre bien sur la grosse ligne du cahier. Fais attention aux petites lettres (a, e, o, m, n) qui restent dans le premier interligne, aux grandes boucles (l, b, h, k) qui montent et aux lettres qui descendent (g, j, p, q, y). Laisse toujours l'espace d'un petit doigt entre deux mots.",
                imageUri = "diagram://writing_lines_posture",
                imageCaption = "Repères sur cahier réglé : base sur la ligne principale, hauteurs régulières et 3 vérifications à la relecture."
            ),
            RichAstuceStep(
                title = "Ralentir un peu pour écrire proprement sans ratures",
                description = "Écrire trop vite déforme toutes les lettres et fait faire des fautes. En écrivant un tout petit peu plus calmement, tu écris lisiblement du premier coup — et si tu te trompes, barre proprement le mot d'un seul trait fin à la règle au lieu de faire une grosse tache d'encre."
            ),
            RichAstuceStep(
                title = "Relire chaque phrase juste après l'avoir écrite",
                description = "Prends le réflexe de faire 3 vérifications rapides sur tes phrases : 1) Ai-je mis la majuscule au début et le point à la fin ? 2) Si j'ai écrit « les » ou « des », le nom et l'adjectif portent-ils bien un « s » ou un « x » ? 3) Le verbe s'accorde-t-il bien avec celui qui fait l'action ?"
            ),
            RichAstuceStep(
                title = "S'entraîner avec de petites dictées de 3 phrases",
                description = "Deux fois par semaine, demande à un parent ou un camarade de te dicter trois courtes phrases tirées de ton livre de lecture, puis corrige ensemble chaque faute en expliquant pourquoi : c'est la meilleure gymnastique pour les yeux et l'orthographe."
            )
        ),
        mistakesToAvoid = listOf(
            "Écrire avec le nez collé contre la page ou le dos tout tordu.",
            "Oublier les points sur les « i », les barres des « t » et les accents (é, è, à).",
            "Rendre sa feuille dès qu'on a posé le point final sans relire une seule ligne."
        ),
        conclusion = "Un cahier soigné montre le respect que tu as pour ton travail et pour ton lecteur. Quelques minutes d'application chaque jour suffisent pour transformer ton écriture.",
        keyTakeaway = "Tiens ton stylo sans crisper, respecte les lignes et relis toujours les pluriels et verbes avant de rendre."
    ),

    buildRichAstuceEntity(
        id = "astuce_28",
        orderIndex = 28,
        title = "Comment devenir autonome dans ses devoirs ?",
        subtitle = "Prendre confiance pour réfléchir d'abord par soi-même avant de demander de l'aide.",
        category = AstucesCategories.CAT_PRIMAIRE,
        gradeLevel = "Primaire (CP1 au CM2) • Début Collège",
        readingTimeMinutes = 5,
        difficultyLevel = "Facile",
        thumbnailUri = "drawable://astuce_prim_auto_1794847034067",
        heroCaption = "Essayer calmement de comprendre la consigne avec son cahier et son matériel développe une vraie confiance.",
        introduction = "Beaucoup d'enfants appellent tout de suite maman ou papa dès qu'ils ouvrent leur cahier le soir : « Je ne comprends pas ! Aide-moi ! », parfois sans même avoir lu la question jusqu'au bout. Apprendre à faire ses devoirs seul est pourtant passionnant et te rend très fort en classe quand tu es seul devant ton devoir.",
        objectives = listOf(
            "Prendre l'habitude de lire et reformuler la consigne deux fois avant de commencer.",
            "Chercher dans sa leçon du jour un modèle similaire.",
            "Débloquer sa séance en commençant par les questions les plus faciles.",
            "Savoir demander une aide ciblée uniquement après avoir vraiment essayé."
        ),
        chapterSummary = "Devenir autonome dans ses devoirs signifie lire deux fois la consigne, chercher un exemple dans la leçon du jour, démarrer par les exercices faciles sur un brouillon, puis demander une aide précise seulement sur ce qui résiste après un vrai essai.",
        keyPoints = listOf(
            "La moitié des erreurs vient d'une consigne lue trop vite : repère le verbe d'action (« calcule », « souligne », « recopie »).",
            "Faire d'abord les exercices faciles donne l'élan pour réussir les plus difficiles.",
            "Demander de l'aide intelligemment, ce n'est pas demander la réponse mais demander « comment démarrer »."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Lire attentivement la consigne deux fois de suite",
                description = "Lis la question à voix douce et souligne le mot important qui dit ce qu'il faut faire : « entoure », « classe », « calcule », « explique » ou « recopie ». Demande-toi ensuite dans ta tête : « Qu'est-ce qu'on me demande exactement ? »"
            ),
            RichAstuceStep(
                title = "Chercher l'exemple modèle dans le cahier de leçon",
                description = "Avant de dire « je ne sais pas faire », ouvre ton cahier de cours à la leçon d'aujourd'hui : l'enseignant donne presque toujours en classe un exemple très proche de l'exercice à faire à la maison !",
                imageUri = "diagram://homework_autonomy_steps",
                imageCaption = "Les 4 réflexes de l'autonomie : Lire 2 fois → Regarder l'exemple → Essayer au brouillon → Vérifier."
            ),
            RichAstuceStep(
                title = "Commencer par les exercices les plus simples sur un brouillon",
                description = "Si un devoir compte quatre questions et que la première te paraît un peu dure, commence tranquillement par la question n° 2 ou n° 3 que tu sais déjà faire. Ton cerveau s'échauffe et la question difficile devient souvent plus claire ensuite."
            ),
            RichAstuceStep(
                title = "Essayer au moins une piste avant d'appeler un adulte",
                description = "Fais un vrai essai sur ton brouillon pendant 3 ou 4 minutes. Si tu bloques toujours, montre ton brouillon à ton parent ou grand frère en disant : « J'ai compris le début jusque-là, mais je ne suis pas sûr pour cette étape. » Là, tu progresses pour de bon !"
            ),
            RichAstuceStep(
                title = "Relire et vérifier son devoir avant de fermer le cahier",
                description = "Contrôle que toutes les questions ont une réponse, que ton écriture est propre et que tu as bien mis ton nom et la date si c'est une feuille à rendre."
            )
        ),
        mistakesToAvoid = listOf(
            "Dire « c'est trop dur » avant même d'avoir lu toute la phrase de la consigne.",
            "Laisser un parent ou un grand frère écrire ou dicter toutes les réponses à ta place.",
            "Oublier de corriger l'exercice quand l'enseignant passe à la correction en classe."
        ),
        conclusion = "Quelle fierté de réussir un exercice tout seul ! Chaque devoir tenté par toi-même te rend plus courageux et plus prêt pour les contrôles en classe.",
        keyTakeaway = "Lis toujours la consigne deux fois et fais d'abord un vrai essai au brouillon avec ta leçon."
    ),

    buildRichAstuceEntity(
        id = "astuce_29",
        orderIndex = 29,
        title = "Comment apprendre à respecter les règles de l'école ?",
        subtitle = "Vivre ensemble dans le calme, la ponctualité, le soin et la camaraderie.",
        category = AstucesCategories.CAT_PRIMAIRE,
        gradeLevel = "Primaire (CP1 au CM2) • Collège",
        readingTimeMinutes = 4,
        difficultyLevel = "Facile",
        thumbnailUri = "drawable://astuce_prim_rules_1794847035060",
        heroCaption = "Prendre soin des tables, du tableau et des livres avec ses camarades rend la classe accueillante pour tous.",
        introduction = "Une école n'est pas seulement un bâtiment avec des tableaux : c'est une petite communauté où des centaines d'élèves travaillent chaque jour ensemble. Sans règles simples de ponctualité, de calme et de respect, personne ne pourrait ni écouter, ni apprendre dans la paix. Respecter ces règles rend l'école joyeuse pour tout le monde.",
        objectives = listOf(
            "Comprendre pourquoi chaque règle de l'école protège le bien-être de tous.",
            "Prendre l'habitude d'être ponctuel, poli et attentif envers enseignants et camarades.",
            "Prendre soin du matériel scolaire et garder sa classe et sa cour propres.",
            "Refuser les moqueries et régler les petits désaccords sans bagarre."
        ),
        chapterSummary = "Respecter les règles de l'école consiste à arriver à l'heure, écouter ses enseignants et ses camarades sans se moquer, protéger les bancs, livres et murs, participer à la propreté de la classe et résoudre les tensions par la parole.",
        keyPoints = listOf(
            "Arriver à l'heure montre du respect pour l'enseignant et te met en paix pour commencer la journée.",
            "Les livres, tables-bancs et tableaux servent aussi aux élèves qui viendront après toi : prends-en soin.",
            "Les mots calmes et l'aide d'un adulte règlent toujours mieux un problème que les coups ou les insultes."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Être ponctuel dès la sonnerie du matin et après la récréation",
                description = "En arrivant 5 à 10 minutes avant l'heure, tu as le temps de saluer tes amis, de te ranger calmement et d'entrer en classe sans courir ni perturber la leçon déjà commencée."
            ),
            RichAstuceStep(
                title = "Respecter les enseignants et écouter ses camarades",
                description = "Écoute les consignes du maître ou de la maîtresse avec attention, dis « bonjour », « s'il vous plaît » et « merci ». Quand un autre élève lit au tableau ou répond, reste silencieux et respectueux comme tu aimerais qu'on le soit quand c'est ton tour.",
                imageUri = "diagram://school_rules_pillars",
                imageCaption = "Les 4 piliers du vivre-ensemble : Ponctualité • Écoute & Politesse • Soin du matériel • Entraide sans moquerie."
            ),
            RichAstuceStep(
                title = "Prendre soin de ses affaires et du matériel de l'école",
                description = "Ne gribouille jamais sur les bancs, les murs ni dans les manuels prêtés par l'école. Range tes cahiers proprement, prête volontiers un crayon si tu en as deux et prends soin de ce qu'on te prête."
            ),
            RichAstuceStep(
                title = "Éviter les bagarres, les surnoms blessants et les moqueries",
                description = "Chacun avance à son rythme à l'école : ne te moque jamais d'un camarade qui porte des habits simples, qui hésite en lecture ou qui vient d'arriver. Si quelqu'un t'embête ou te pousse dans la cour, ne rends pas les coups : éloigne-toi et préviens un enseignant ou un surveillant."
            ),
            RichAstuceStep(
                title = "Participer activement à la propreté de la classe et de la cour",
                description = "Jette toujours les papiers et sachets d'eau à la poubelle plutôt que par terre, et fais ta part avec le sourire quand c'est le tour de ton groupe de balayer la salle ou d'essuyer le tableau."
            )
        ),
        mistakesToAvoid = listOf(
            "Courir et crier dans les couloirs alors que d'autres classes travaillent.",
            "Rire d'un camarade qui fait une erreur au tableau.",
            "Abîmer ou jeter les affaires d'un autre élève « pour rigoler »."
        ),
        conclusion = "Quand chaque élève fait sa part avec gentillesse et discipline, la classe devient un endroit sûr où chacun a plaisir à venir apprendre et se faire de vrais amis.",
        keyTakeaway = "Sois à l'heure, respecte chacun sans moquerie et laisse ta place plus propre qu'à ton arrivée."
    ),

    buildRichAstuceEntity(
        id = "astuce_30",
        orderIndex = 30,
        title = "Comment développer sa curiosité et aimer apprendre ?",
        subtitle = "Observer le monde autour de soi, poser des questions et découvrir en s'amusant.",
        category = AstucesCategories.CAT_PRIMAIRE,
        gradeLevel = "Primaire (CP1 au CM2) • Collège",
        readingTimeMinutes = 5,
        difficultyLevel = "Facile",
        thumbnailUri = "drawable://astuce_prim_science_1794846970744",
        heroCaption = "Un globe, des livres imagés et une simple loupe transforment la classe en terrain d'exploration.",
        introduction = "Apprendre n'est pas seulement répéter des leçons pour avoir une note : c'est comprendre les secrets passionnants de la nature, des pays, des nombres, des plantes et de l'histoire humaine ! Quand un élève garde sa curiosité éveillée, l'école devient une aventure captivante plutôt qu'une corvée.",
        objectives = listOf(
            "Oser poser des questions « Pourquoi ? » et « Comment ? » autour de soi.",
            "Observer attentivement la nature, les objets et les cartes du monde.",
            "Découvrir des documentaires, des contes et de petites expériences simples et sûres.",
            "Relier ce qu'on apprend à l'école à la vie de tous les jours."
        ),
        chapterSummary = "Développer sa curiosité passe par l'observation du quotidien, le courage de poser des questions, la lecture d'histoires et de documentaires variés et de petites expériences simples et sans danger pour voir la science agir de ses propres yeux.",
        keyPoints = listOf(
            "Il n'y a jamais de « question bête » quand on cherche vraiment à comprendre comment fonctionne le monde.",
            "Chaque plante, nuage, horloge ou carte géographique cache une belle histoire scientifique.",
            "Essayer de petites expériences sûres (faire germer une graine de haricot) rend la leçon vivante."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Observer attentivement le monde autour de soi",
                description = "Sur le chemin de l'école ou dans la cour, regarde les insectes, la forme des feuilles, les phases de la Lune le soir ou comment fonctionne une poulie sur un puits. Prendre l'habitude d'observer réveille immédiatement l'esprit scientifique."
            ),
            RichAstuceStep(
                title = "Oser poser des questions et noter ce qui intrigue",
                description = "Quand tu te demandes « Pourquoi le ciel change de couleur au coucher du soleil ? » ou « Où se trouve ce pays sur la carte ? », garde ta question dans un petit coin de carnet pour la poser à ton professeur, à tes parents ou à l'assistant BiblioBF.",
                imageUri = "diagram://curiosity_loop",
                imageCaption = "Boucle de la découverte : Observer → Se questionner → Chercher / Expérimenter → Partager."
            ),
            RichAstuceStep(
                title = "Explorer des livres documentaires et des récits passionnants",
                description = "En plus de tes manuels scolaires, feuillette des livres sur les animaux d'Afrique, les volcans, les planètes, les grands inventeurs ou l'histoire du Burkina Faso. Tu découvriras que la lecture répond à mille questions passionnantes."
            ),
            RichAstuceStep(
                title = "Réaliser de petites expériences simples et sans danger",
                description = "Avec l'accord d'un adulte, plante une graine de haricot dans un pot transparent contre du coton humide pour observer chaque jour la racine et la tige pousser, ou fabrique un petit circuit simple avec une pile plate et une ampoule de lampe torche."
            ),
            RichAstuceStep(
                title = "Raconter une nouvelle découverte autour de soi",
                description = "Le soir au dîner, partage une chose étonnante que tu as apprise aujourd'hui à l'école ou dans un livre. Expliquer une découverte avec enthousiasme fait grandir encore plus ton envie d'apprendre !"
            )
        ),
        mistakesToAvoid = listOf(
            "Avoir honte de demander comment quelque chose fonctionne.",
            "Penser que les leçons n'ont aucun rapport avec la vraie vie en dehors de l'école.",
            "Faire des expériences avec le courant secteur (prises murales) ou des produits dangereux : toujours rester sur des expériences sûres avec un adulte !"
        ),
        conclusion = "Les grands savants, écrivains et ingénieurs ont tous commencé comme des enfants curieux qui posaient beaucoup de questions. Garde toujours tes yeux grands ouverts !",
        keyTakeaway = "Pose au moins une question « Pourquoi ? » par semaine et cherche sa réponse en observant ou en lisant."
    ),

    // =========================================================================
    // CATÉGORIE 6 : ENSEIGNEMENT TECHNIQUE ET FORMATION PROFESSIONNELLE (31 à 36)
    // =========================================================================
    buildRichAstuceEntity(
        id = "astuce_31",
        orderIndex = 31,
        title = "Comment réussir les travaux pratiques en atelier ?",
        subtitle = "Allier préparation rigoureuse, sécurité absolue et précision du geste professionnel.",
        category = AstucesCategories.CAT_TECHNIQUE,
        gradeLevel = "BEP 1 • BEP 2 • CAP • Bac Pro • Technique",
        readingTimeMinutes = 6,
        difficultyLevel = "Moyen",
        thumbnailUri = "drawable://astuce_tech_tp_1794847036127",
        heroCaption = "Lire attentivement la fiche de TP avec ses équipements de protection avant de toucher à un appareil évite toute erreur.",
        introduction = "En filière technique et professionnelle (BEP, CAP, Bac Pro), les travaux pratiques pèsent lourd dans la réussite et préparent directement le futur métier. Beaucoup d'apprenants perdent des points ou commettent des erreurs graves simplement parce qu'ils se précipitent sur les machines sans avoir analysé le dossier technique ni vérifié la sécurité.",
        objectives = listOf(
            "Lire et comprendre intégralement la fiche de TP et les cotes ou schémas avant d'agir.",
            "Préparer son poste de travail avec uniquement les outils et matériaux vérifiés.",
            "Appliquer strictement le port des Équipements de Protection Individuelle (EPI) et consignes de sécurité.",
            "Contrôler chaque étape de fabrication ou de câblage avant validation finale."
        ),
        chapterSummary = "Réussir un TP d'atelier repose sur une méthode professionnelle en 5 temps : lecture complète de la consigne, contrôle des EPI et du poste de travail, préparation exacte de l'outillage, exécution ordonnée étape par étape et contrôle dimensionnel ou fonctionnel final.",
        keyPoints = listOf(
            "Un bon technicien passe d'abord 10 % du temps à lire et préparer pour gagner 50 % d'erreurs en moins.",
            "Jamais de mise sous tension ou de démarrage machine avant vérification complète et accord de l'enseignant.",
            "Un poste propre en permanence évite les accidents et les pannes de pièces perdues."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Lire toute la fiche de TP et analyser le schéma avant de toucher aux outils",
                description = "Lis chaque ligne de la gamme de fabrication ou du schéma de montage du début jusqu'à la fin. Repère l'ordre imposé des opérations, les tolérances de mesure et les matériaux demandés. Surligne les points critiques dès cette lecture."
            ),
            RichAstuceStep(
                title = "Vérifier et enfiler ses Équipements de Protection Individuelle (EPI)",
                description = "Avant d'entrer dans la zone active, porte systématiquement ta blouse ou tenue de travail boutonnée, tes lunettes de protection, chaussures de sécurité et gants adaptés (ou retire gants/bijoux près des pièces tournantes selon la consigne stricte du poste). Attache les cheveux longs et ne laisse rien pendre."
            ),
            RichAstuceStep(
                title = "Identifier et aligner les outils et composants sur le poste",
                description = "Sortir uniquement les instruments nécessaires (tournevis isolés, multimètre calibré, réglet, pied à coulisse, clés adaptées) et vérifier leur bon état. Un poste ordonné évite de chercher une vis ou de poser un outil tranchant au bord de l'établi.",
                imageUri = "diagram://workshop_tp_workflow",
                imageCaption = "Séquence pro : 1. Dossier & schéma → 2. EPI & sécurité → 3. Poste ordonné → 4. Exécution → 5. Contrôle."
            ),
            RichAstuceStep(
                title = "Suivre la gamme d'opérations avec soin sans sauter d'étape",
                description = "Respecte rigoureusement la chronologie demandée (traçage avant perçage, câblage hors tension et test de continuité avant essai, réglage du calibre le plus élevé d'abord sur un appareil de mesure). Prends des notes rapides si une valeur mesurée diffère de la valeur théorique."
            ),
            RichAstuceStep(
                title = "Effectuer le contrôle qualité final et remettre le poste en état",
                description = "Avant de présenter ton travail, vérifie propreté, solidité des fixations, cotes au pied à coulisse ou isolement du circuit. Nettoie l'établi, range chaque outil à sa place d'origine et rédige tes conclusions sur la feuille de TP."
            )
        ),
        mistakesToAvoid = listOf(
            "Brancher ou mettre en marche un montage avant le contrôle de l'enseignant.",
            "Utiliser un outil inapproprié (par exemple un tournevis comme burin ou une pince à la place d'une clé).",
            "Travailler sur un établi encombré de chutes de fil, copeaux et câbles emmêlés."
        ),
        conclusion = "La compétence d'un technicien se reconnaît à son calme, à son ordre et à son respect sans faille de la sécurité. Ces réflexes acquis au lycée professionnel te suivront toute ta carrière.",
        keyTakeaway = "Lis tout le TP, mets tes EPI, prépare un poste propre et ne teste jamais avant contrôle complet."
    ),

    buildRichAstuceEntity(
        id = "astuce_32",
        orderIndex = 32,
        title = "Comment bien préparer un dessin technique ?",
        subtitle = "Maîtriser le format A4, le cadre, le cartouche normalisé, les types de traits et la propreté.",
        category = AstucesCategories.CAT_TECHNIQUE,
        gradeLevel = "BEP 1 • BEP 2 • CAP • Bac Pro • Séries Techniques",
        readingTimeMinutes = 6,
        difficultyLevel = "Moyen",
        thumbnailUri = "drawable://astuce_tech_draft_1794846949334",
        heroCaption = "Fixer proprement la feuille A4 et utiliser avec précision règle, équerre et compas assure un tracé net.",
        introduction = "En dessin technique (construction mécanique, bâtiment ou électrotechnique), un devoir juste sur le fond peut perdre plusieurs points à cause de traits bavés, d'un cartouche mal tracé ou d'une confusion entre trait fort et trait fin. La clarté graphique est une véritable langue internationale entre techniciens et ingénieurs.",
        objectives = listOf(
            "Analyser le sujet et choisir la bonne disposition (portrait ou paysage) de la feuille.",
            "Tracer correctement le cadre normalisé et le cartouche d'inscription.",
            "Distinguer et respecter l'épaisseur et le rôle des différents types de traits normalisés.",
            "Vérifier l'alignement des vues, les cotes et la propreté finale de la planche."
        ),
        chapterSummary = "Un dessin technique réussi commence par l'analyse de l'échelle et de l'orientation A4 (210 × 297 mm), le tracé du cadre à 10 mm des bords et du cartouche normalisé en bas à droite, puis l'usage exact des traits continus forts, fins et interrompus sur une feuille impeccable.",
        keyPoints = listOf(
            "Format A4 normalisé = 210 × 297 mm ; cadre généralement tracé à 10 mm des bords (ou 20 mm si reliure).",
            "Toujours travailler d'abord en traits de construction très fins au crayon dur (2H/H), puis repasser les contours en trait fort (HB) à la fin.",
            "Garde tes instruments propres : essuie souvent ta règle et ton équerre avant de poser la feuille."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Analyser le sujet, l'échelle et l'orientation de la feuille",
                description = "Lis d'abord l'énoncé et calcule l'encombrement des vues demandées selon l'échelle imposée (ex. Échelle 1:1 grandeur réelle, 1:2 réduction, 2:1 agrandissement). Décide ainsi immédiatement si la feuille A4 se place en format vertical (portrait) ou horizontal (paysage) et fixe les coins proprement."
            ),
            RichAstuceStep(
                title = "Tracer avec précision le cadre et le cartouche normalisé",
                description = "Trace le cadre en trait continu fort à 10 mm du bord de la feuille (sauf si l'établissement demande une marge de reliure de 20 mm à gauche). En bas à droite du cadre, réalise le cartouche normé contenant exactement les cases : Titre de la pièce, Échelle, Méthode de projection, Date, Nom et Établissement.",
                imageUri = "diagram://drawing_a4_cartouche",
                imageCaption = "Disposition normalisée : Feuille A4 (210 × 297 mm), cadre à 10 mm et cartouche en bas à droite."
            ),
            RichAstuceStep(
                title = "Utiliser les instruments correctement (équerre contre règle)",
                description = "Pour tracer des parallèles ou perpendiculaires parfaites, fais glisser l'équerre bien plaquée contre la règle fixe plutôt que « à l'œil ». Affûte régulièrement la mine de ton porte-mine ou crayon et pose le compas bien vertical."
            ),
            RichAstuceStep(
                title = "Respecter strictement la hiérarchie des traits normalisés",
                description = "Les arêtes et contours vus se tracent en trait continu fort (épais et net). Les lignes d'attache, cotes et hachures sont en trait continu fin. Les arêtes cachées utilisent un trait interrompu court fin régulier, et les axes de symétrie utilisent un trait mixte fin (long-court-long)."
            ),
            RichAstuceStep(
                title = "Coter lisiblement et contrôler la propreté finale",
                description = "Place les chiffres de cotation en millimètres centrés au-dessus des lignes de cote (sans écrire « mm » derrière chaque valeur si c'est l'unité générale du cartouche). Gomme les traits de construction dépassants avec une gomme propre et vérifie qu'aucune trace de doigt ne salit le papier."
            )
        ),
        mistakesToAvoid = listOf(
            "Appuyer tout de suite trop fort au crayon dès les premiers traits de construction : impossible de corriger proprement !",
            "Inverser les traits forts et les axes ou tracer des pointillés irréguliers à main levée.",
            "Oublier le symbole d'échelle ou les informations obligatoires du cartouche."
        ),
        conclusion = "Un dessin technique propre, net et normalisé permet à n'importe quel atelier de comprendre et de fabriquer la pièce sans aucune ambiguïté. La rigueur du trait reflète le sérieux du futur technicien.",
        keyTakeaway = "Construis toujours d'abord très fin (2H), puis repasse tes contours en trait fort net après vérification."
    ),

    buildRichAstuceEntity(
        id = "astuce_33",
        orderIndex = 33,
        title = "Comment comprendre et appliquer les formules en électrotechnique ?",
        subtitle = "Maîtriser grandeurs, unités, loi d'Ohm et formules de puissance sans se tromper.",
        category = AstucesCategories.CAT_TECHNIQUE,
        gradeLevel = "BEP 1 • BEP 2 • CAP Élec • Bac Pro • Séries F2/F3",
        readingTimeMinutes = 6,
        difficultyLevel = "Moyen",
        thumbnailUri = "drawable://astuce_tech_work_1794846930842",
        heroCaption = "Relier le schéma du circuit réel, le multimètre et les lois d'électrotechnique rend les calculs concrets.",
        introduction = "En électrotechnique, beaucoup d'élèves apprennent les formules comme des lettres sans vie et se trompent aussitôt qu'il faut isoler une inconnue ou convertir des milliampères en ampères. En reliant chaque formule à ce qui se passe physiquement dans le circuit et aux unités officielles, tout devient logique et sûr.",
        objectives = listOf(
            "Reconnaître instantanément les 4 grandeurs de base et leurs unités normalisées.",
            "Comprendre et savoir retourner correctement la loi d'Ohm (U = R × I).",
            "Appliquer les formules de puissance électrique (P = U × I et P = R × I²) en courant continu et adapté.",
            "Éviter toutes les erreurs de conversion et vérifier la vraisemblance du résultat."
        ),
        chapterSummary = "Maîtriser l'électrotechnique demande de connaître les unités SI (Volt V, Ampère A, Ohm Ω, Watt W), de convertir systématiquement les préfixes (mA, kΩ, kW) avant tout calcul, d'appliquer U = R × I et P = U × I puis de contrôler l'ordre de grandeur.",
        keyPoints = listOf(
            "Grandeurs & Unités : Tension U en Volts (V), Intensité I en Ampères (A), Résistance R en Ohms (Ω), Puissance P en Watts (W).",
            "Loi d'Ohm : U = R × I (donc I = U / R et R = U / I).",
            "Puissance en continu (ou récepteur purement résistif) : P = U × I et P = R × I²."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Associer chaque grandeur électrique à une image concrète et son unité",
                description = "Visualise le circuit comme un écoulement d'eau : la tension U (en Volts, V) est la pression qui pousse ; l'intensité I (en Ampères, A) est le débit qui circule ; la résistance R (en Ohms, Ω) est le rétrécissement qui freine ; et la puissance P (en Watts, W) est la force utile fournie par l'appareil chaque seconde."
            ),
            RichAstuceStep(
                title = "Comprendre et savoir manipuler la loi d'Ohm",
                description = "Retiens la relation fondamentale U = R × I. Si tu cherches I, tu divises U par R (I = U / R). Si tu cherches R, tu divises U par I (R = U / I). Exemple vérifié : une résistance de 100 Ω soumise à 12 V laisse passer I = 12 / 100 = 0,12 A (soit 120 mA).",
                imageUri = "diagram://electrotech_ohms_power",
                imageCaption = "Montage type & triangle de lois exactes : U = R × I (V, Ω, A) et P = U × I (W, V, A)."
            ),
            RichAstuceStep(
                title = "Maîtriser les formules de puissance et d'énergie électrique",
                description = "En courant continu (ou pour une résistance chauffante), la puissance électrique s'écrit P = U × I. En remplaçant U par R × I, on obtient aussi P = R × I² (effet Joule). L'énergie consommée pendant un temps t (en secondes pour les Joules, ou en heures pour les Wh) vaut E = P × t."
            ),
            RichAstuceStep(
                title = "Convertir obligatoirement dans les unités principales avant le calcul",
                description = "C'est l'erreur numéro 1 aux examens ! Avant de poser les chiffres dans la formule, convertis toujours : 1 mA = 0,001 A (÷ 1 000) ; 1 kΩ = 1 000 Ω (× 1 000) ; 1 kW = 1 000 W. Ne multiplie jamais des Volts par des milliampères pour obtenir des Watts !"
            ),
            RichAstuceStep(
                title = "Vérifier l'unité finale et la cohérence physique du résultat",
                description = "Demande-toi toujours à la fin : « Est-ce que ce chiffre est réaliste ? » Si tu trouves qu'une petite lampe de poche consomme 50 000 W ou 200 A, tu sais immédiatement qu'il manque une conversion ou qu'une division a été inversée."
            )
        ),
        mistakesToAvoid = listOf(
            "Oublier de convertir les mA en A ou les kΩ en Ω avant d'appliquer U = R × I ou P = U × I.",
            "Inverser I = U / R en écrivant R / U par étourderie.",
            "Rendre un résultat numérique nu sans écrire son unité finale (V, A, Ω ou W)."
        ),
        conclusion = "L'électrotechnique devient passionnante quand chaque lettre correspond à une grandeur mesurable au multimètre. Sois intransigeant sur les conversions d'unités et tu sécuriseras tous tes exercices.",
        keyTakeaway = "Convertis toujours d'abord en V, A, Ω et W avant d'appliquer U = R × I et P = U × I."
    ),

    buildRichAstuceEntity(
        id = "astuce_34",
        orderIndex = 34,
        title = "Comment réussir ses exercices de mécanique et de physique appliquée ?",
        subtitle = "Appliquer une méthode rigoureuse de résolution : données, schéma, formule et unités.",
        category = AstucesCategories.CAT_TECHNIQUE,
        gradeLevel = "BEP 1 • BEP 2 • CAP • Bac Pro • Séries Techniques",
        readingTimeMinutes = 6,
        difficultyLevel = "Moyen",
        thumbnailUri = "drawable://astuce_tech_meca_1794847036263",
        heroCaption = "Schématiser le mécanisme, relever chaque mesure et poser clairement les unités garantissent la justesse du calcul.",
        introduction = "En mécanique et en physique appliquée, un énoncé comporte souvent un schéma technique, plusieurs pièces, des vitesses, des masses ou des forces dans des unités différentes. Se jeter sur la calculatrice dès la première lecture mène presque toujours à une erreur de formule ou d'unité. Une méthode structurée en 6 étapes sécurise chaque exercice.",
        objectives = listOf(
            "Décoder un énoncé de mécanique ou physique sans oublier aucune donnée cachée.",
            "Représenter la situation par un schéma simple orienté avec les vecteurs ou grandeurs.",
            "Choisir la formule littérale exacte avant toute application numérique.",
            "Réussir toutes les conversions (mm en m, km/h en m/s, g en kg, tr/min en rad/s) et rédiger proprement."
        ),
        chapterSummary = "Résoudre un problème de mécanique ou de physique appliquée suit toujours 6 étapes invariables : lire et souligner l'énoncé, schématiser la situation, lister Données et Inconnue avec conversions SI, écrire la formule littérale, calculer numériquement et conclure avec l'unité exacte.",
        keyPoints = listOf(
            "Écris TOUJOURS la formule avec les lettres d'abord (expression littérale) avant de remplacer par des chiffres.",
            "Conversions clés : m = kg, longueur = m (1 m = 1 000 mm), force = N (P = m × g avec g ≈ 9,81 N/kg), vitesse = m/s (÷ 3,6 depuis km/h).",
            "Une phrase réponse claire avec chiffre arrondi et unité rapporte tous les points de rédaction."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Lire l'énoncé lentement crayon à la main et schématiser",
                description = "Lis deux fois le texte pour comprendre le système étudié (poulie, levier, mobile en mouvement, pièce soumise à une force). Fais un petit croquis propre au brouillon en y reportant les longueurs, angles et flèches de forces."
            ),
            RichAstuceStep(
                title = "Extraire dans une colonne « Données » et « Ce que je cherche »",
                description = "Écris clairement en haut de ta copie toutes les valeurs connues avec leur symbole et leur unité d'origine (ex. m = 450 g ; d = 250 mm ; v = 36 km/h), puis écris juste en dessous la grandeur demandée (ex. « Calculer le poids P en N »).",
                imageUri = "diagram://mechanics_method_steps",
                imageCaption = "Chaîne de résolution fiable : Énoncé & croquis → Données + Conversions SI → Formule littérale → Calcul + Unité."
            ),
            RichAstuceStep(
                title = "Effectuer toutes les conversions dans le Système International (SI)",
                description = "Avant de calculer, passe systématiquement en unités légales SI : grammes en kilogrammes (450 g = 0,45 kg), millimètres en mètres (250 mm = 0,25 m), kilomètres par heure en mètres par seconde (36 km/h ÷ 3,6 = 10 m/s), minutes en secondes (× 60)."
            ),
            RichAstuceStep(
                title = "Choisir et écrire la formule littérale exacte",
                description = "Écris la relation uniquement avec les symboles (par exemple P = m × g, W = F × d, v = d / t ou M = F × d) puis, si nécessaire, transforme la formule littérale pour isoler l'inconnue (ex. t = d / v) AVANT d'entrer les nombres."
            ),
            RichAstuceStep(
                title = "Faire l'application numérique proprement et vérifier l'unité finale",
                description = "Remplace chaque lettre par sa valeur convertie dans le même ordre, effectue le calcul à la calculatrice puis relis deux fois le résultat. Encadre ta phrase de conclusion finale avec le bon nombre de chiffres significatifs et l'unité officielle exacte."
            )
        ),
        mistakesToAvoid = listOf(
            "Taper directement des chiffres à la calculatrice sans écrire ni formule littérale ni unité sur la copie.",
            "Mélanger des millimètres et des mètres, ou des minutes et des secondes, dans la même formule.",
            "Oublier de vérifier si le résultat a du sens (ex. un camion de 2 kg ou une vitesse de 50 000 m/s)."
        ),
        conclusion = "Même si tu bloques sur le dernier calcul numérique, écrire clairement les données converties et la formule littérale exacte montre ta maîtrise scientifique et te fait gagner de précieux points en examen.",
        keyTakeaway = "Respecte l'ordre sacré : Données converties → Formule en lettres → Application numérique → Unité."
    ),

    buildRichAstuceEntity(
        id = "astuce_35",
        orderIndex = 35,
        title = "Comment bien utiliser les outils et machines en atelier ?",
        subtitle = "Prévenir les accidents, préserver le matériel et adopter les gestes professionnels.",
        category = AstucesCategories.CAT_TECHNIQUE,
        gradeLevel = "BEP 1 • BEP 2 • CAP • Bac Pro • Ateliers",
        readingTimeMinutes = 5,
        difficultyLevel = "Essentiel",
        thumbnailUri = "drawable://astuce_tech_tools_1794847036058",
        heroCaption = "Un panneau d'outils ordonné, des EPI accessibles et un établi dégagé sont la signature d'un atelier sûr.",
        introduction = "Un atelier mécanique, électrique ou de menuiserie rassemble des outils coupants, tournants, lourds ou sous tension. Une seule seconde d'inattention ou l'usage d'un outil abîmé peut provoquer une blessure grave ou casser une machine coûteuse. Maîtriser son matériel commence toujours par la prudence et le respect des gestes métiers.",
        objectives = listOf(
            "Identifier exactement chaque outil et respecter son domaine d'utilisation.",
            "Contrôler l'état de l'outil et de la machine avant toute mise en service.",
            "Appliquer rigoureusement les règles d'EPI et de zone de sécurité.",
            "Nettoyer, entretenir et ranger méthodiquement après utilisation."
        ),
        chapterSummary = "Utiliser correctement outils et machines exige de choisir le bon outil pour la bonne tâche, d'inspecter son état (manche, câble, lame, protection), de porter les EPI adaptés sans vêtement flottant, d'appliquer la procédure machine puis de nettoyer et ranger au terme de la séance.",
        keyPoints = listOf(
            "Un outil a une fonction précise : ne force jamais avec le mauvais outil ou un outil défectueux.",
            "Repère toujours l'emplacement du bouton d'arrêt d'urgence avant d'allumer une machine.",
            "Ne porte jamais de gants, bracelet ou foulard près d'une machine rotative (perceuse, tour) qui pourrait happer le tissu."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Choisir exactement l'outil adapté à la tâche",
                description = "Utilise la clé plate ou à pipe du diamètre exact de l'écrou (jamais une pince qui arrondit les angles), le tournevis correspondant exactement à la fente ou à l'empreinte de la vis, et l'outil isolé certifié 1000 V pour tout travail proche d'installations électriques."
            ),
            RichAstuceStep(
                title = "Inspecter visuellement l'état du matériel avant emploi",
                description = "Vérifie que le manche du marteau ou de la lime est solidement fixé, que les câbles d'alimentation ne sont ni coupés ni dénudés, que les lames ou forets sont bien serrés et que les capots de protection sont en place. Signale immédiatement tout outil abîmé à l'instructeur."
            ),
            RichAstuceStep(
                title = "Porter les protections adaptées et dégager la zone de travail",
                description = "Mets tes lunettes contre les projections, protections auditives en milieu bruyant, chaussures coquées et masque si sciage ou ponçage. Vérifie que personne n'est dans la trajectoire d'étincelles ou de copeaux, et localise d'avance le bouton rouge d'arrêt d'urgence.",
                imageUri = "diagram://workshop_epi_safety",
                imageCaption = "Contrôle sécurité atelier : 1. Bon outil sain → 2. EPI adaptés → 3. Arrêt d'urgence repéré → 4. Nettoyage balayette."
            ),
            RichAstuceStep(
                title = "Respecter la posture et les procédures de mise en marche",
                description = "Serre toujours solidement la pièce à usiner ou percer dans un étau ou bridage (jamais tenue à la main !), tiens-toi bien équilibré sur tes appuis, travaille sans précipitation et coupe l'alimentation électrique avant tout réglage ou changement d'outil."
            ),
            RichAstuceStep(
                title = "Nettoyer et ranger soigneusement après la séance",
                description = "Enlève les copeaux à l'aide d'une balayette ou d'un crochet — jamais à main nue ! Essuie les outils, vérifie qu'aucune vis ne manque sur le tableau mural et laisse le poste propre pour le groupe suivant."
            )
        ),
        mistakesToAvoid = listOf(
            "Tenir une petite pièce métallique à la main sous une perceuse à colonne au lieu d'utiliser l'étau.",
            "Chasser les copeaux chauds ou tranchants avec les doigts ou en soufflant dessus.",
            "Laisser un fer à souder ou une machine branchée sans surveillance pendant la pause."
        ),
        conclusion = "La vraie maîtrise technique se voit à la propreté des gestes et à zéro accident. Respecter l'outil et la sécurité protège ta santé et garantit la précision de ton travail.",
        keyTakeaway = "Vérifie l'état de l'outil, bride toujours la pièce avant usinage et coupe l'énergie avant chaque réglage."
    ),

    buildRichAstuceEntity(
        id = "astuce_36",
        orderIndex = 36,
        title = "Comment réussir son stage professionnel ?",
        subtitle = "Se démarquer par son sérieux, apprendre les vrais gestes du métier et réussir son rapport.",
        category = AstucesCategories.CAT_TECHNIQUE,
        gradeLevel = "BEP 2 • CAP • Bac Pro • Formations Professionnelles",
        readingTimeMinutes = 7,
        difficultyLevel = "Moyen",
        thumbnailUri = "drawable://astuce_tech_stage_1794846949689",
        heroCaption = "Observer attentivement le professionnel, noter chaque jour dans son carnet et poser des questions utiles font un excellent stage.",
        introduction = "Le stage en entreprise est un moment décisif de la formation professionnelle : c'est l'occasion de passer de la théorie du lycée à la réalité du métier, de se faire apprécier par de vrais patrons et parfois même de décrocher un futur emploi ! Encore faut-il bien s'y préparer et savoir observer, noter et rédiger.",
        objectives = listOf(
            "Préparer sérieusement sa candidature, sa tenue et ses objectifs avant l'entrée en stage.",
            "Adopter dès le premier jour un comportement exemplaire (ponctualité, politesse, sécurité).",
            "Apprendre activement auprès des techniciens et remplir un carnet de bord chaque soir.",
            "Rédiger un rapport de stage clair, fidèle et convaincant pour le jury."
        ),
        chapterSummary = "Réussir son stage s'appuie sur quatre temps forts : préparer CV et convention à l'avance, faire preuve d'une ponctualité et d'une écoute irréprochables sur place, noter chaque tâche accomplie dans un carnet de stage quotidien puis structurer un rapport clair relié aux compétences du diplôme.",
        keyPoints = listOf(
            "La ponctualité, la tenue propre et l'envie d'apprendre comptent autant que le niveau scolaire aux yeux d'un tuteur.",
            "Note 10 minutes chaque soir dans un carnet de stage : au bout de 4 semaines, tu as déjà 80 % de ton rapport !",
            "Demande toujours l'autorisation avant de prendre des photos d'équipements ou de documents d'entreprise."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Clarifier les objectifs et préparer son dossier avant le départ",
                description = "Lis attentivement les attentes de ton établissement (durée, tâches à observer, grille d'évaluation du tuteur). Prépare un CV simple et soigné sans fautes d'orthographe, ta lettre de motivation et les exemplaires de convention de stage signés à temps."
            ),
            RichAstuceStep(
                title = "Soigner la première impression : ponctualité, tenue et politesse",
                description = "Arrive 10 minutes en avance dès le premier matin en tenue propre adaptée (ou avec tes propres EPI si demandé). Salue chaque membre de l'équipe, écoute les règles internes de sécurité et range ton téléphone pendant les heures de travail."
            ),
            RichAstuceStep(
                title = "Observer activement, poser des questions et prendre des initiatives utiles",
                description = "Regarde comment le technicien s'organise avant de toucher. Pose des questions pertinentes au bon moment (« Pourquoi choisit-on ce réglage ? Comment vérifiez-vous cette panne ? »). Quand une tâche simple est terminée, demande poliment : « Que puis-je faire ou préparer maintenant ? »",
                imageUri = "diagram://internship_stage_cycle",
                imageCaption = "Du 1er jour au jury : Dossier prêt → Attitude pro → Carnet de bord quotidien → Rapport structuré."
            ),
            RichAstuceStep(
                title = "Tenir un carnet de stage rigoureux chaque soir",
                description = "Ne compte pas sur ta mémoire un mois plus tard ! Prends 10 minutes chaque soir pour noter la date, l'activité effectuée, les outils ou appareils utilisés, les difficultés rencontrées et comment vous les avez résolues."
            ),
            RichAstuceStep(
                title = "Rédiger un rapport de stage structuré et remercier l'entreprise",
                description = "Organise ton rapport proprement : 1) Remerciements et Introduction, 2) Présentation de l'entreprise et de ses activités, 3) Description technique détaillée de 2 ou 3 activités réellement vécues (avec schémas propres), 4) Bilan personnel des compétences acquises. Relis deux fois contre les fautes et n'oublie pas de remercier sincèrement ton maître de stage."
            )
        ),
        mistakesToAvoid = listOf(
            "Arriver en retard, garder ses écouteurs dans les oreilles ou consulter son téléphone devant les clients ou machines.",
            "Rester les bras croisés dans un coin en attendant qu'on vienne tout nous montrer sans jamais rien demander.",
            "Commencer à rédiger tout son rapport deux jours avant la soutenance sans aucune note prise pendant le stage."
        ),
        conclusion = "Un stage réussi transforme un élève en jeune professionnel confiant. Ton sérieux sur le terrain ouvre souvent les portes de tes premières opportunités de travail après le diplôme.",
        keyTakeaway = "Sois irréprochable sur l'horaire et la curiosité, et écris 5 lignes chaque soir dans ton carnet de stage."
    )
)
