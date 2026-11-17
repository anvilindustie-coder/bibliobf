package com.example.data.seed

import com.example.data.model.AstuceEntity

internal fun buildCat3And4Astuces(): List<AstuceEntity> = listOf(
    // =========================================================================
    // CATÉGORIE 3 : SUIVI DES COURS ET RÉUSSITE EN CLASSE (13 à 18)
    // =========================================================================
    buildRichAstuceEntity(
        id = "astuce_13",
        orderIndex = 13,
        title = "Comment prendre de bonnes notes pendant le cours ?",
        subtitle = "Capturer l'essentiel du professeur sans perdre le fil de l'explication.",
        category = AstucesCategories.CAT_CLASSE,
        gradeLevel = "Collège • Lycée • BEP • Bac Pro • Supérieur",
        readingTimeMinutes = 6,
        difficultyLevel = "Essentiel",
        thumbnailUri = "drawable://astuce_note_closeup_1794846993371",
        heroCaption = "Titres visibles, puces alignées, couleurs simples et encadrés rendent le cahier facile à réviser.",
        introduction = "En voulant tout noter mot à mot comme un dictaphone, beaucoup d'élèves se retrouvent vite dépassés, écrivent mal, n'écoutent plus ce que le professeur explique à l'oral et finissent avec un cahier rempli de ratures illisibles. Bien prendre des notes consiste au contraire à écouter d'abord, puis à noter de façon claire et structurée.",
        objectives = listOf(
            "Comprendre comment écouter activement tout en sélectionnant les idées clés.",
            "Mettre en page son cahier avec hiérarchie (titres, sous-titres, exemples, schémas).",
            "Utiliser des abréviations rapides et constantes sans rendre la page indéchiffrable.",
            "Compléter et vérifier ses notes le soir même pendant que le cours est frais."
        ),
        chapterSummary = "Une bonne prise de notes privilégie l'écoute active, une présentation hiérarchisée (date, titres, alinéas), des abréviations simples, les exemples du tableau et une rapide relecture le jour même pour combler les blancs.",
        keyPoints = listOf(
            "Écoute la phrase complète du professeur pour en saisir le sens avant d'écrire.",
            "Laisse de l'air : saute une ligne entre deux idées et réserve la marge aux mots-clés.",
            "Note toujours la date, le titre du chapitre et les exemples expliqués au tableau."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Écouter attentivement avant de poser le stylo",
                description = "Quand le professeur présente une nouvelle notion, ne baisse pas immédiatement la tête vers ton cahier. Regarde le tableau, suis son geste et écoute la phrase entière : tu comprendras l'idée générale et tu n'auras besoin de noter que les mots porteurs de sens."
            ),
            RichAstuceStep(
                title = "Mettre en valeur la structure avec titres et alinéas",
                description = "Écris toujours la date du jour et le titre exact de la séance. Utilise la même hiérarchie toute l'année : grand I souligné pour les parties, 1) pour les sous-parties, et tirets décalés vers la droite pour les explications. Ce plan clair permet de retrouver n'importe quel passage en 5 secondes.",
                imageUri = "diagram://note_taking_layout",
                imageCaption = "Une page claire sépare titres, idées essentielles, exemples encadrés et marge de mots-clés."
            ),
            RichAstuceStep(
                title = "Utiliser des abréviations simples et régulières",
                description = "Gagne du temps grâce à des abréviations connues : « ex. » (exemple), « c-à-d » (c'est-à-dire), « bcp » (beaucoup), « p/r » (par rapport), « ⇒ » (implique / entraîne), « ↗ » (augmente), « ↘ » (diminue). Garde toujours les mêmes codes pour te relire facilement trois mois plus tard."
            ),
            RichAstuceStep(
                title = "Noter fidèlement définitions, formules et exemples du tableau",
                description = "Les mots-clés précis, les schémas tracés par l'enseignant et les exemples chiffrés expliqués en direct sont souvent ceux qui reviennent en devoir. Copie-les avec soin et sans faute de signe ni d'unité."
            ),
            RichAstuceStep(
                title = "Compléter et éclaircir ses notes juste après le cours",
                description = "Si un passage a été noté trop vite et laisse un blanc, demande vite l'information à un camarade à la récréation ou au professeur en fin d'heure, puis souligne les notions centrales le soir même."
            )
        ),
        mistakesToAvoid = listOf(
            "Écrire tout en bloc serré sans paragraphes ni sauts de ligne.",
            "Inventer sur le moment des abréviations bizarres qu'on n'arrive plus à relire la semaine suivante.",
            "Bavarder pendant l'explication orale en pensant simplement recopier le cahier du voisin après."
        ),
        conclusion = "Un cahier clair, aéré et fidèle est ton meilleur manuel personnel. Chaque minute investie à structurer tes notes en classe t'économise une heure de recherche lors des révisions.",
        keyTakeaway = "Écoute l'idée complète, structure par titres et tirets, abrège avec cohérence et relis le soir même."
    ),

    buildRichAstuceEntity(
        id = "astuce_14",
        orderIndex = 14,
        title = "Comment mieux comprendre un cours difficile ?",
        subtitle = "Débloquer une notion complexe étape par étape sans jamais se décourager.",
        category = AstucesCategories.CAT_CLASSE,
        gradeLevel = "Collège • Lycée • Technique • Pro • Supérieur",
        readingTimeMinutes = 6,
        difficultyLevel = "Moyen",
        thumbnailUri = "drawable://astuce_tutor_board_1794846992047",
        heroCaption = "Poser une question ciblée au professeur devant le tableau éclaire immédiatement un point précis.",
        introduction = "Tout élève rencontre un jour une leçon qui lui paraît « incompréhensible » — une notion d'algèbre, un mécanisme de physique, une règle de grammaire ou un schéma technique. La pire erreur consiste à se résigner en disant « je ne suis pas fait pour cette matière ». Un cours difficile n'est presque jamais impossible : il cache simplement un chaînon manquant à retrouver.",
        objectives = listOf(
            "Localiser avec précision le mot, la règle ou l'étape où le blocage commence.",
            "Revenir aux bases (prérequis) qui soutiennent la nouvelle leçon.",
            "Chercher des exemples concrets et des analogies simples.",
            "Solliciter efficacement son professeur, un camarade ou BiblioBF, puis pratiquer progressivement."
        ),
        chapterSummary = "Pour débloquer un cours difficile, il faut isoler l'étape précise qui pose problème, vérifier les bases du chapitre précédent, passer par un exemple concret, poser une question ciblée et résoudre des exercices de difficulté croissante.",
        keyPoints = listOf(
            "Ne dis jamais « je ne comprends rien » : cherche la toute première ligne où tu décroches.",
            "9 blocages sur 10 viennent d'un prérequis oublié de la classe ou du chapitre d'avant.",
            "Commence toujours par l'exercice le plus simple du cours corrigé avant d'attaquer les sujets d'examen."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Repérer exactement où la compréhension bloque",
                description = "Reprends le cours depuis la première ligne et pose ton doigt dès qu'un mot, une formule ou un passage cesse d'être clair : « Ici, comment passe-t-on de la ligne 2 à la ligne 3 ? » En isolant la question précise, le problème devient tout petit et facile à résoudre."
            ),
            RichAstuceStep(
                title = "Vérifier les prérequis indispensables",
                description = "Souvent, une règle actuelle s'appuie sur une ancienne base (par exemple : difficile de résoudre les équations si le calcul avec les fractions ou les signes négatifs hésite encore). Revois vite le chapitre précédent pendant 15 minutes : le nouveau cours devient soudain beaucoup plus logique."
            ),
            RichAstuceStep(
                title = "Chercher un exemple concret ou une représentation visuelle",
                description = "Demande-toi à quoi correspond cette notion dans la vie courante (un courant électrique comme de l'eau dans un tuyau, une fraction comme des parts de gâteau, une fonction comme une machine qui transforme un nombre). Dessine la situation au brouillon ou demande une explication imagée à l'assistant BiblioBF.",
                imageUri = "diagram://unlock_hard_topic",
                imageCaption = "Méthode de déblocage : isoler la ligne floue → revoir la base → tester un exemple simple → progresser."
            ),
            RichAstuceStep(
                title = "Poser une question ciblée au professeur ou travailler avec un camarade",
                description = "Lève la main en classe ou approche l'enseignant à la fin du cours avec ta question précise écrite sur ton cahier. Tu peux aussi demander à un camarade qui maîtrise ce chapitre de te montrer comment il raisonne étape par étape."
            ),
            RichAstuceStep(
                title = "Progresser par exercices gradués du plus simple au plus complet",
                description = "Refais d'abord l'exercice d'application directe du cours en cachant la correction, puis passe à un exercice de niveau moyen avant d'essayer un problème de synthèse. Chaque petite réussite répare la confiance."
            )
        ),
        mistakesToAvoid = listOf(
            "Refermer le cahier dès la première difficulté en se déclarant « nul dans cette matière ».",
            "Apprendre la correction d'un exercice par cœur sans comprendre pourquoi on emploie telle formule.",
            "Attendre la veille du devoir pour avouer qu'on n'avait rien compris depuis trois semaines."
        ),
        conclusion = "Les notions les plus complexes au début deviennent simples dès qu'on retrouve la marche d'escalier manquante. Avec curiosité et méthode progressive, tu peux débloquer n'importe quelle matière.",
        keyTakeaway = "Trouve la première ligne précise où tu décroches et éclaire-la avant d'avancer plus loin."
    ),

    buildRichAstuceEntity(
        id = "astuce_15",
        orderIndex = 15,
        title = "Pourquoi faut-il réviser le cours le jour même ?",
        subtitle = "15 minutes le soir du cours suffisent pour éviter des heures de galère avant le devoir.",
        category = AstucesCategories.CAT_CLASSE,
        gradeLevel = "Collège • Lycée • Technique • Pro • Supérieur",
        readingTimeMinutes = 5,
        difficultyLevel = "Facile",
        thumbnailUri = "drawable://astuce_same_day_1794846993901",
        heroCaption = "Relire à chaud le jour même en surlignant l'essentiel fixe 80 % de la leçon sans effort.",
        introduction = "Quand on attend deux semaines après un cours pour rouvrir le cahier, on a souvent l'impression de lire une langue étrangère : la mémoire fraîche de ce que le professeur a dit a déjà disparu ! À l'inverse, consacrer un tout petit quart d'heure le jour même du cours multiplie la mémorisation avec un minimum d'effort.",
        objectives = listOf(
            "Comprendre le phénomène d'oubli rapide après un cours et comment l'inverser.",
            "Mettre en place un rituel court de relecture de 10 à 15 minutes le soir même.",
            "Corriger à chaud les passages incomplets ou mal compris.",
            "Valider la compréhension grâce à un mini-exercice immédiat."
        ),
        chapterSummary = "Relire et résumer ses notes le jour même pendant 10 à 15 minutes profite du souvenir frais de la classe, corrige tout flou avant qu'il ne s'installe et divise par deux le temps de révision avant les devoirs.",
        keyPoints = listOf(
            "Le jour même, tu te souviens encore de la voix, des gestes et des exemples du professeur.",
            "10 à 15 minutes par soir suffisent pour stabiliser toutes les leçons de la journée.",
            "Enchaîner relecture rapide + 1 exercice d'application ancre immédiatement la règle."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Comprendre l'avantage décisif de la révision à chaud",
                description = "Les recherches sur la mémoire montrent que la plus grande chute d'oubli se produit dès les premières 24 heures suivant une leçon. En revoyant le cours le soir même, tu coupes cette perte nette alors que le souvenir auditif et visuel de la classe est encore vivant."
            ),
            RichAstuceStep(
                title = "Relire calmement ses notes de la journée en fin d'après-midi",
                description = "En rentrant de l'école, ouvre chaque cahier du jour pendant 5 minutes. Vérifie que toutes les phrases ont du sens, mets en valeur les définitions et encadre les formules importantes pendant que tu te rappelles encore le contexte.",
                imageUri = "diagram://same_day_recall",
                imageCaption = "Sans révision le jour même la mémoire chute ; 10 min à chaud maintiennent les notions claires."
            ),
            RichAstuceStep(
                title = "Repérer et noter tout point encore flou",
                description = "Si un exemple te paraît déjà douteux deux heures après le cours, mets un petit point d'interrogation au crayon dans la marge. Tu pourras ainsi poser la question au professeur dès le cours suivant au lieu de rester bloqué des semaines."
            ),
            RichAstuceStep(
                title = "Résumer en 3 lignes ce qu'il faut absolument retenir",
                description = "À la fin du cours du jour (ou dans ta tête avant de fermer le cahier), formule en deux ou trois phrases courtes l'idée centrale de la séance. Si tu sais l'expliquer simplement, la leçon est déjà presque acquise."
            ),
            RichAstuceStep(
                title = "Faire un petit exercice d'application immédiat",
                description = "Même si le professeur n'a pas donné de devoir maison, fais au moins un court exercice tiré du manuel ou de BiblioBF sur la notion du jour : appliquer une règle une fois à chaud vaut mieux que la relire cinq fois deux semaines plus tard."
            )
        ),
        mistakesToAvoid = listOf(
            "Ne jamais rouvrir les cahiers les soirs où il n'y a « pas de devoir donné ».",
            "Attendre le dimanche soir pour découvrir ce qu'on a écrit lundi matin.",
            "Vouloir tout apprendre par cœur chaque soir au lieu de viser une relecture active et courte."
        ),
        conclusion = "La révision du jour même est la technique au meilleur rendement : très peu de temps demandé chaque soir, et des veilles de contrôles incroyablement paisibles.",
        keyTakeaway = "Consacre 15 minutes chaque soir à relire à chaud les cours du jour et fais un court exercice."
    ),

    buildRichAstuceEntity(
        id = "astuce_16",
        orderIndex = 16,
        title = "Comment participer intelligemment en classe ?",
        subtitle = "Oser intervenir avec pertinence pour comprendre plus vite et valoriser ses progrès.",
        category = AstucesCategories.CAT_CLASSE,
        gradeLevel = "Collège • Lycée • Technique • Pro",
        readingTimeMinutes = 5,
        difficultyLevel = "Facile",
        thumbnailUri = "drawable://astuce_class_note_1794846923763",
        heroCaption = "Écouter attentivement, lever la main calmement et poser une question utile font progresser toute la classe.",
        introduction = "En classe, certains élèves n'osent jamais parler par peur de se tromper devant leurs camarades, tandis que d'autres crient la réponse sans attendre la parole. Pourtant, participer activement et calmement est l'un des meilleurs moyens d'apprendre en direct : le cerveau engagé retient bien mieux qu'un élève simplement spectateur.",
        objectives = listOf(
            "Écouter pleinement la question ou l'intervention en cours avant de réagir.",
            "Demander la parole poliment en levant la main et attendre son tour.",
            "Poser des questions précises qui aident à comprendre le fond du sujet.",
            "Accueillir les corrections comme une aide précieuse et respecter ses camarades."
        ),
        chapterSummary = "Participer intelligemment signifie écouter d'abord, lever la main, s'exprimer clairement pour proposer une piste ou poser une question utile, accepter la correction avec maturité et respecter la parole de chaque camarade.",
        keyPoints = listOf(
            "Se tromper en classe est une chance : on corrige son erreur avant le jour du devoir !",
            "Poser une question intelligente montre que tu réfléchis et aide souvent dix autres élèves qui n'osaient pas demander.",
            "Ne coupe jamais la parole et ne te moque jamais d'une réponse maladroite."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Écouter entièrement la question avant de répondre",
                description = "Quand le professeur pose une question, prends deux secondes pour bien comprendre ce qu'il demande exactement. Trop d'élèves se précipitent et répondent à côté alors qu'ils connaissaient la bonne notion."
            ),
            RichAstuceStep(
                title = "Lever la main calmement et attendre l'autorisation de parler",
                description = "Lève la main nettement sans l'agiter dans tous les sens ni souffler « Monsieur ! Moi ! » à voix haute. Parler lorsque la parole t'est donnée garantit que toute la classe t'écoute dans le calme.",
                imageUri = "diagram://class_participation_steps",
                imageCaption = "Cycle d'une intervention réussie : écouter → réfléchir 2 s → lever la main → formuler → retenir."
            ),
            RichAstuceStep(
                title = "Formuler des questions précises et utiles",
                description = "Lorsque tu demandes une explication, montre que tu as suivi : « Madame, j'ai compris le premier calcul, mais pourquoi change-t-on de signe à la deuxième étape ? » Ce type de question permet à l'enseignant d'aller droit au cœur du blocage."
            ),
            RichAstuceStep(
                title = "Accepter la correction sans gêne ni mauvaise humeur",
                description = "Personne n'apprend sans faire d'erreurs. Si le professeur rectifie ta réponse, hoche la tête, note l'explication juste dans ton cahier et remercie-le. Tu ne feras plus jamais cette faute en examen."
            ),
            RichAstuceStep(
                title = "Respecter les interventions de tous les camarades",
                description = "Écoute les réponses des autres élèves : elles te montrent d'autres manières de raisonner ou des pièges à éviter. Ne ris jamais lorsqu'un camarade hésite ou se trompe ; encourage plutôt un climat bienveillant en classe."
            )
        ),
        mistakesToAvoid = listOf(
            "Rester complètement passif toute l'année par timidité alors qu'on a des doutes sur la leçon.",
            "Crier la réponse sans lever la main pour « montrer qu'on sait ».",
            "Se moquer d'un camarade qui tente une réponse au tableau."
        ),
        conclusion = "L'élève qui participe respectueusement transforme chaque heure de classe en véritable séance de révision interactive. Tu comprends sur place et tu gardes ton attention éveillée.",
        keyTakeaway = "Ose lever la main même pour poser une question : mieux vaut corriger un doute en classe qu'en devoir."
    ),

    buildRichAstuceEntity(
        id = "astuce_17",
        orderIndex = 17,
        title = "Comment rattraper un cours après une absence ?",
        subtitle = "Reconstituer vite et proprement les leçons manquées pour ne pas accumuler de retard.",
        category = AstucesCategories.CAT_CLASSE,
        gradeLevel = "Collège • Lycée • Technique • Pro",
        readingTimeMinutes = 5,
        difficultyLevel = "Facile",
        thumbnailUri = "drawable://astuce_catchup_app_1794846970120",
        heroCaption = "Combiner le cahier propre d'un camarade et les ressources numériques BiblioBF permet un rattrapage complet.",
        introduction = "Une maladie, un déplacement familial ou un empêchement peut faire manquer un ou plusieurs jours d'école. Si l'on revient simplement s'asseoir en classe sans rattraper ce qui a été fait, les cours suivants deviennent vite incompréhensibles parce que chaque chapitre s'appuie sur le précédent. Un rattrapage méthodique règle cela en une ou deux soirées.",
        objectives = listOf(
            "Dresser dès le retour la liste exacte des chapitres, devoirs et annonces manqués.",
            "Récupérer des notes fiables auprès d'un camarade organisé et sur BiblioBF.",
            "Comprendre réellement le cours recopié sans copier aveuglément.",
            "Vérifier son rattrapage avec les exercices associés."
        ),
        chapterSummary = "Rattraper une absence se fait dès le premier jour de retour : lister les matières manquées, récupérer le cours sur un cahier soigné et dans BiblioBF, relire pour comprendre les passages difficiles puis faire les exercices d'application.",
        keyPoints = listOf(
            "Plus on attend pour rattraper une absence, plus le retard grossit.",
            "Recopier sans lire ne sert à rien : pose au moins deux questions sur ce qui reste flou.",
            "BiblioBF permet d'accéder immédiatement aux supports de cours et exercices du programme."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Faire l'inventaire des matières et devoirs manqués dès le retour",
                description = "Le jour même de ton retour (ou déjà la veille par message à un camarade), regarde ton emploi du temps et note chaque matière où il y a eu cours, devoir annoncé ou exercice donné pendant ton absence."
            ),
            RichAstuceStep(
                title = "Emprunter un cahier fiable et consulter BiblioBF",
                description = "Demande gentiment à un camarade connu pour ses notes propres et complètes de te prêter son cahier pendant la pause ou le soir pour recopier ou photographier les pages manquées. En parallèle, ouvre BiblioBF pour consulter la fiche ou le chapitre correspondant à ta classe.",
                imageUri = "diagram://catchup_notes_flow",
                imageCaption = "Rattrapage en 4 temps : lister les cours manqués → copier/consulter → questionner → s'exercer."
            ),
            RichAstuceStep(
                title = "Reconstituer le cours en le comprenant au fur et à mesure",
                description = "Ne te contente pas de recopier mécaniquement lettre après lettre en pensant à autre chose. Lis chaque paragraphe avant de l'écrire, reproduis proprement les schémas et laisse deux lignes blanches si une formule te semble obscure."
            ),
            RichAstuceStep(
                title = "Demander des explications rapides sur les points bloquants",
                description = "Une fois le cours recopié, demande à ton camarade de t'expliquer en 3 minutes l'exemple du tableau, ou demande à l'enseignant à la fin de l'heure s'il y a un détail important à connaître pour la suite."
            ),
            RichAstuceStep(
                title = "Résoudre au moins les exercices faits pendant l'absence",
                description = "Traite les exercices d'application donnés durant les jours manqués et compare avec la correction : c'est la preuve définitive que tu es de nouveau parfaitement à jour avec la classe."
            )
        ),
        mistakesToAvoid = listOf(
            "Laisser trois pages blanches dans son cahier en se disant « je copierai plus tard ».",
            "Oublier de demander si un devoir surveillé ou un exposé a été fixé pendant l'absence.",
            "Se contenter de garder des photos du cahier dans le téléphone sans jamais les lire ni les copier."
        ),
        conclusion = "Savoir rattraper vite une absence protège ta moyenne et ton moral tout au long de l'année. Dès le premier soir de retour, tu peux remettre tes cahiers au propre.",
        keyTakeaway = "Ne laisse jamais passer plus de 48 heures après une absence pour récupérer, comprendre et copier le cours."
    ),

    buildRichAstuceEntity(
        id = "astuce_18",
        orderIndex = 18,
        title = "Comment bien préparer son sac et ses affaires scolaires ?",
        subtitle = "Éviter les oublis stressants et les cartables trop lourds grâce au rituel du soir.",
        category = AstucesCategories.CAT_CLASSE,
        gradeLevel = "Primaire • Collège • Lycée • Technique • Pro",
        readingTimeMinutes = 4,
        difficultyLevel = "Facile",
        thumbnailUri = "drawable://astuce_bag_ready_1794846969697",
        heroCaption = "Vérifier son emploi du temps la veille permet de n'emporter que le nécessaire bien rangé.",
        introduction = "Courir dans toute la maison le matin en cherchant son cahier de mathématiques, arriver en classe sans règle pour le cours de géométrie ou porter tous les jours un sac rempli de livres inutiles fatigue inutilement le dos et crée du stress dès la première heure. Un simple rituel de 3 minutes la veille au soir supprime définitivement ces oublis.",
        objectives = listOf(
            "Préparer son sac systématiquement la veille au soir selon l'emploi du temps.",
            "Contrôler les instruments spécifiques (géométrie, calculatrice, tenue de sport ou EPI).",
            "Alléger son dos en retirant ce qui ne sert pas le lendemain.",
            "Garder ses cahiers et livres protégés et en bon état."
        ),
        chapterSummary = "Préparer son sac la veille au soir en lisant l'emploi du temps du lendemain permet de vérifier cahiers, manuels, instruments de précision et matériel spécialisé tout en retirant les affaires inutiles.",
        keyPoints = listOf(
            "Toujours préparer le sac le soir après les devoirs, jamais le matin dans l'urgence.",
            "Vérifie les accessoires particuliers : règle, équerre, compas, blouse de labo ou tenue EPS.",
            "Un sac ordonné protège les couvertures et évite les cahiers cornés."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Consulter attentivement l'emploi du temps du lendemain",
                description = "Avant de ranger ton bureau le soir, regarde les cours prévus demain heure par heure (en faisant attention aux changements de semaine ou aux séances de TP / EPS). Ne te fie jamais uniquement à ta mémoire."
            ),
            RichAstuceStep(
                title = "Vider puis sélectionner uniquement les cahiers et manuels utiles",
                description = "Sors d'abord du sac les livres des matières qui n'ont pas cours demain : ton dos te remerciera ! Place les grands cahiers et manuels plats contre le fond du sac (côté dos) pour bien répartir le poids sans plier les pages.",
                imageUri = "diagram://backpack_checklist",
                imageCaption = "Checklist rapide du soir : Emploi du temps → Cahiers & manuels → Trousse & instruments → Tenue/EPI."
            ),
            RichAstuceStep(
                title = "Vérifier la trousse et les instruments spéciaux",
                description = "Contrôle qu'il reste au moins deux stylos qui écrivent, un crayon taillé, une gomme, une règle et les instruments demandés le lendemain (compas, rapporteur, équerre, calculatrice, dictionnaire, ou équipement de protection individuelle pour l'atelier)."
            ),
            RichAstuceStep(
                title = "Ranger les papiers importants dans une pochette rigide",
                description = "Ne glisse jamais une copie d'examen, une autorisation parentale ou un polycopié en vrac au fond du sac où il risque d'être déchiré ou taché : utilise une pochette cartonnée ou un porte-vues."
            ),
            RichAstuceStep(
                title = "Poser le sac fermé à un endroit fixe près de la porte",
                description = "Place ton sac prêt et fermé juste à côté de tes chaussures ou de la porte d'entrée. Le matin, tu pars l'esprit tranquille et à l'heure."
            )
        ),
        mistakesToAvoid = listOf(
            "Préparer son sac à moitié endormi cinq minutes avant de partir à l'école.",
            "Laisser traîner d'anciens goûters, miettes ou stylos ouverts qui tachent les cahiers.",
            "Transporter chaque jour les manuels de toute la semaine par pure paresse de trier."
        ),
        conclusion = "Trois minutes d'ordre chaque soir garantissent un départ serein chaque matin et zéro pénalité pour matériel oublié en classe.",
        keyTakeaway = "Vérifie ton emploi du temps chaque soir à 20 h et ferme ton sac avant d'aller dormir."
    ),

    // =========================================================================
    // CATÉGORIE 4 : ORGANISATION, TEMPS ET DISCIPLINE (19 à 24)
    // =========================================================================
    buildRichAstuceEntity(
        id = "astuce_19",
        orderIndex = 19,
        title = "Comment construire un emploi du temps personnel efficace ?",
        subtitle = "Équilibrer cours, devoirs, repos et vie personnelle sans calendrier impossible à tenir.",
        category = AstucesCategories.CAT_ORGANISATION,
        gradeLevel = "Collège • Lycée • BEP • CAP • Supérieur",
        readingTimeMinutes = 6,
        difficultyLevel = "Moyen",
        thumbnailUri = "drawable://astuce_weekly_grid_1794847013466",
        heroCaption = "Un planning visuel coloré distingue clairement heures de cours, blocs d'étude, pauses et repos.",
        introduction = "Beaucoup d'élèves fabriquent en début de trimestre un emploi du temps très ambitieux qui prévoit quatre heures d'étude tous les soirs jusqu'à minuit... et l'abandonnent dès le troisième jour ! Un véritable planning personnel doit être réaliste, souple et respectueux de ton rythme de vie.",
        objectives = listOf(
            "Cartographier d'abord ses heures fixes (école, trajets, repas, tâches maison).",
            "Placer des plages d'étude réalistes adaptées à sa vraie énergie quotidienne.",
            "Réserver consciemment des moments de pause, de sport et de sommeil régulier.",
            "Ajuster son planning chaque week-end selon l'expérience de la semaine."
        ),
        chapterSummary = "Un emploi du temps personnel efficace part des obligations fixes, ajoute des blocs d'étude ciblés de 45 à 90 minutes, préserve des pauses, le sommeil et les loisirs, puis s'ajuste chaque dimanche selon le vécu réel.",
        keyPoints = listOf(
            "Un planning trop chargé échoue toujours : garde 20 % de marge pour les imprévus.",
            "Précise quel travail faire dans chaque créneau (ex. « Maths + Anglais ») au lieu d'écrire juste « Révisions ».",
            "Le sommeil fixe est le premier pilier de tout bon emploi du temps."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Noter d'abord toutes les heures fixes de la semaine",
                description = "Trace une grille du lundi au dimanche. Inscris en premier les heures de classe, les temps de trajet, les repas, les tâches familiales régulières et ton heure fixe de coucher (par exemple 21 h 30 ou 22 h). Tu vois ainsi exactement quelles heures sont réellement libres."
            ),
            RichAstuceStep(
                title = "Répartir les devoirs et révisions sur des blocs réalistes",
                description = "Dans les créneaux disponibles (par exemple 16 h 30–18 h ou 19 h 30–20 h 30), place tes séances de travail scolaire. Alterne les matières : associe une matière scientifique qui demande du calcul avec une matière littéraire ou de langue pour éviter la saturation.",
                imageUri = "diagram://weekly_planner_grid",
                imageCaption = "Planning équilibré : blocs d'étude réalistes + plages libres + sommeil protégé."
            ),
            RichAstuceStep(
                title = "Garder une zone tampon pour les imprévus et le rattrapage",
                description = "Ne remplis jamais chaque minute libre ! Laisse au moins un créneau libre le mercredi ou le samedi après-midi pour terminer un devoir plus long que prévu ou rattraper une leçon manquée."
            ),
            RichAstuceStep(
                title = "Inscrire aussi les pauses, le sport et les loisirs",
                description = "Un emploi du temps n'est pas une punition : écris explicitement tes moments de détente, d'activité sportive ou de sortie en famille. Savoir exactement quand tu as le droit de jouer aide à rester sérieux pendant l'heure d'étude."
            ),
            RichAstuceStep(
                title = "Réévaluer et ajuster son planning chaque dimanche",
                description = "Chaque dimanche soir pendant 5 minutes, regarde ce qui a bien fonctionné et ce qui a coincé cette semaine. Si un créneau était trop tard le soir parce que tu avais faim ou sommeil, déplace-le simplement. Ton planning travaille pour toi."
            )
        ),
        mistakesToAvoid = listOf(
            "Copier l'emploi du temps d'un camarade qui n'a ni les mêmes trajets ni les mêmes horaires.",
            "Prévoir des journées de 100 % travail sans aucune pause ni répit.",
            "Jeter tout le planning à la poubelle simplement parce qu'on a raté un créneau mardi."
        ),
        conclusion = "Un emploi du temps bien pensé supprime les hésitations du soir (« qu'est-ce que je fais maintenant ? ») et libère du temps libre de qualité sans culpabilité.",
        keyTakeaway = "Place d'abord sommeil et obligations fixes, puis ajoute des blocs d'étude réalistes et révisables chaque dimanche."
    ),

    buildRichAstuceEntity(
        id = "astuce_20",
        orderIndex = 20,
        title = "Comment arrêter de remettre son travail à demain ?",
        subtitle = "Vaincre la procrastination grâce au découpage immédiat et aux micro-délais.",
        category = AstucesCategories.CAT_ORGANISATION,
        gradeLevel = "Collège • Lycée • BEP • CAP • Supérieur",
        readingTimeMinutes = 6,
        difficultyLevel = "Moyen",
        thumbnailUri = "drawable://astuce_break_tasks_1794847013516",
        heroCaption = "Diviser un grand dossier intimidant en trois petites étapes faciles enlève immédiatement la peur de démarrer.",
        introduction = "« Je le ferai tout à l'heure... », « Il me reste encore cinq jours... », et finalement la veille à 22 heures la panique s'installe. Remettre au lendemain (procrastiner) ne vient pas forcément d'un manque d'intelligence : c'est souvent une réaction de fuite face à un travail qui paraît trop grand, ennuyeux ou stressant.",
        objectives = listOf(
            "Reconnaître les phrases pièges de la procrastination dès qu'elles apparaissent.",
            "Fractionner un grand devoir ou un projet en sous-tâches de 15 minutes.",
            "Utiliser des échéances intermédiaires personnelles avant la date officielle.",
            "Supprimer les freins de démarrage et suivre visiblement ses avances."
        ),
        chapterSummary = "On bat la procrastination en remplaçant les tâches géantes par de toutes petites actions immédiates, en se fixant une mini-échéance personnelle deux jours avant le rendu officiel et en éliminant ce qui tente sur le bureau.",
        keyPoints = listOf(
            "Plus un travail semble flou et massif, plus on le remet à demain.",
            "La première étape doit être si simple qu'elle ne fasse pas peur (ex. « écrire le titre et lire la consigne »).",
            "Fini le « tout faire la veille » : vise J-2 comme date limite personnelle."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Repérer le réflexe d'évitement dès qu'il apparaît",
                description = "Quand tu sens l'envie d'aller ranger quelque chose, regarder ton téléphone ou reporter « à demain matin », reconnais le piège : tu cherches juste à fuir un léger inconfort de démarrage. Nomme-le calmement : « Je suis en train de remettre à plus tard. »"
            ),
            RichAstuceStep(
                title = "Découper le grand travail en étapes minuscules",
                description = "Un exposé, un rapport de stage ou 20 exercices de physique paralysent si on regarde la montagne entière. Découpe en 5 morceaux indépendants : 1) Lire le sujet et faire le plan ; 2) Rédiger l'introduction ; 3) Faire la partie A ; 4) Faire la partie B ; 5) Relire et corriger.",
                imageUri = "diagram://chunk_tasks_progress",
                imageCaption = "Remplacer « Tout le devoir » par 4 mini-étapes datées élimine la panne de démarrage."
            ),
            RichAstuceStep(
                title = "Commencer tout de suite par l'action la plus facile",
                description = "Pour casser l'inertie, fais le tout premier geste dans les 2 minutes qui suivent ta décision : ouvre le document, recopie l'énoncé, prépare la feuille. Une fois la page commencée, le cerveau veut naturellement continuer."
            ),
            RichAstuceStep(
                title = "Se fixer une fausse date limite deux jours plus tôt",
                description = "Si un devoir maison ou un projet doit être rendu vendredi, note dans ton agenda « Finir pour mercredi soir ». Ce coussin de 48 heures te protège contre les pannes d'inspiration ou imprévus familiaux."
            ),
            RichAstuceStep(
                title = "Supprimer les tentations et cocher chaque morceau terminé",
                description = "Éloigne les distractions visuelles pendant ta session et barre proprement chaque sous-tâche terminée sur ton carnet. Voir la liste se vider renforce la confiance en toi."
            )
        ),
        mistakesToAvoid = listOf(
            "Croire qu'on « travaille mieux sous la pression de la dernière minute » — on fait surtout plus d'erreurs d'inattention.",
            "Tout vouloir parfaire dès le premier brouillon au lieu d'avancer étape par étape.",
            "Culpabiliser pendant deux heures au lieu de faire 10 minutes d'action concrète."
        ),
        conclusion = "N'attends pas demain pour devenir organisé : accomplis juste la petite étape d'aujourd'hui maintenant. Demain te remerciera.",
        keyTakeaway = "Transforme chaque gros devoir en 4 mini-tâches simples et attaque la première tout de suite."
    ),

    buildRichAstuceEntity(
        id = "astuce_21",
        orderIndex = 21,
        title = "Comment fixer des objectifs scolaires et les atteindre ?",
        subtitle = "Transformer de grands souhaits de réussite en plan d'action chiffré et mesurable.",
        category = AstucesCategories.CAT_ORGANISATION,
        gradeLevel = "Collège • Lycée • BEP • CAP • Supérieur",
        readingTimeMinutes = 5,
        difficultyLevel = "Moyen",
        thumbnailUri = "drawable://astuce_goals_board_1794847014332",
        heroCaption = "Suivre visuellement ses progrès étape par étape permet de mesurer chaque avancée vers le but.",
        introduction = "Dire en début d'année « Je veux réussir mon examen » ou « Je veux avoir de bonnes notes » est un beau souhait, mais cela reste trop vague pour guider tes efforts du mardi soir. Pour progresser réellement, il faut traduire ses ambitions en objectifs précis, datés et accompagnés d'actions concrètes.",
        objectives = listOf(
            "Formuler des objectifs précis, chiffrés et adaptés à sa situation actuelle.",
            "Relier chaque objectif à des actions hebdomadaires concrètes.",
            "Suivre régulièrement ses notes et ses progrès sans se décourager.",
            "Ajuster ses habitudes quand un objectif tarde à être atteint."
        ),
        chapterSummary = "Un objectif scolaire efficace est précis, limité dans le temps, relié à deux ou trois actions concrètes chaque semaine et suivi par un bilan régulier permettant d'ajuster rapidement sa méthode de travail.",
        keyPoints = listOf(
            "Remplace « progresser en anglais » par « gagner 3 points au prochain devoir grâce à 15 mots appris par semaine ».",
            "Garde 2 ou 3 objectifs prioritaires par trimestre, pas dix en même temps.",
            "Chaque mauvaise note est une donnée utile pour corriger une habitude précise."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Définir un objectif clair, réaliste et chiffré",
                description = "Regarde ton niveau actuel avec honnêteté : si tu as 8/20 en mathématiques, vise d'abord 11/20 au prochain trimestre avant de viser 16/20. Un objectif réaliste motive vraiment parce que tu sais qu'il est atteignable par ton effort."
            ),
            RichAstuceStep(
                title = "Fixer un délai précis",
                description = "Associe toujours une date à ton objectif : « D'ici la fin du mois », « Avant la composition du 2e trimestre » ou « Dans 3 semaines ». Une date claire empêche de repousser l'effort."
            ),
            RichAstuceStep(
                title = "Lister les 2 ou 3 actions concrètes qui mènent au but",
                description = "Un objectif ne s'atteint pas par miracle : écris ce que tu vas faire concrètement chaque semaine. Exemple pour monter en physique : « 1) Relire le cours le soir même, 2) Refaire 3 exercices corrigés par semaine sans regarder la solution, 3) Poser une question dès qu'une formule bloque. »",
                imageUri = "diagram://goal_action_ladder",
                imageCaption = "De l'objectif chiffré aux actions hebdomadaires et au bilan du dimanche."
            ),
            RichAstuceStep(
                title = "Suivre ses résultats dans un petit tableau de bord",
                description = "Note tes notes et tes quiz BiblioBF au fur et à mesure dans un petit carnet. Observe la courbe de progression sur le mois plutôt que de paniquer pour une seule note isolée."
            ),
            RichAstuceStep(
                title = "Analyser calmement les écarts et corriger sa méthode",
                description = "Si un devoir n'a pas atteint l'objectif visé, demande-toi : « Ai-je manqué de temps ? Ai-je mal lu les consignes ? Ai-je appris sans pratiquer assez d'exercices ? » Ajuste une seule habitude dès la semaine suivante."
            )
        ),
        mistakesToAvoid = listOf(
            "Se fixer dix objectifs énormes à la fois en début de trimestre puis tout oublier.",
            "Viser une moyenne sans changer aucune habitude quotidienne de révision.",
            "Abandonner son objectif après un seul devoir moins réussi."
        ),
        conclusion = "Les grands résultats scolaires sont toujours construits marche par marche. Avec des objectifs précis et des bilans honnêtes, tu deviens pleinement acteur de ta progression.",
        keyTakeaway = "Écris 2 objectifs précis pour ce mois avec les 2 gestes hebdomadaires qui permettent de les atteindre."
    ),

    buildRichAstuceEntity(
        id = "astuce_22",
        orderIndex = 22,
        title = "Comment organiser plusieurs matières sans se mélanger ?",
        subtitle = "Mettre fin aux feuilles perdues grâce au classement par couleurs et chapitres.",
        category = AstucesCategories.CAT_ORGANISATION,
        gradeLevel = "Collège • Lycée • BEP • CAP • Supérieur",
        readingTimeMinutes = 5,
        difficultyLevel = "Facile",
        thumbnailUri = "drawable://astuce_org_plan_1794846922889",
        heroCaption = "Chaque matière possède son propre classeur ou cahier coloré muni d'intercalaires par chapitres.",
        introduction = "Entre le français, les mathématiques, l'histoire-géographie, les sciences et les matières professionnelles, beaucoup d'élèves utilisent un seul cahier de brouillon pour tout noter ou empilent des polycopiés froissés dans le fond du sac. Résultat : au moment de réviser, la moitié du chapitre reste introuvable.",
        objectives = listOf(
            "Attribuer un support propre et distinct à chaque discipline scolaire.",
            "Classer les polycopiés, exercices et devoirs corrigés dans l'ordre du cours.",
            "Retrouver n'importe quel chapitre ou formule en quelques secondes.",
            "Faire un tri léger et régulier chaque fin de semaine."
        ),
        chapterSummary = "Séparer chaque matière par un code couleur clair, ranger les feuilles avec des intercalaires par chapitres et classer les devoirs corrigés juste après la leçon évite toute perte de documents avant les examens.",
        keyPoints = listOf(
            "Une règle d'or : une matière = un cahier ou une section dédiée, jamais de cahier fourre-tout.",
            "Numérote et date toujours chaque feuille volante avant de la ranger.",
            "Garde un trieur souple pour la journée et transfère les fiches dans tes classeurs à la maison."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Attribuer un cahier ou une couleur précise à chaque matière",
                description = "Utilise des cahiers de couleurs différentes ou colle une grande étiquette lisible sur la couverture (ex. Bleu = Mathématiques, Vert = SVT, Rouge = Français, Jaune = Anglais, Orange = Matières techniques). Dès que tu ouvres ton sac, tu attrapes le bon cahier sans hésiter."
            ),
            RichAstuceStep(
                title = "Utiliser des intercalaires pour séparer cours, exercices et devoirs",
                description = "Si tu utilises un classeur ou un porte-vues, crée trois onglets clairs par matière : 1) Cours & Résumés, 2) Exercices & TD, 3) Devoirs surveillés corrigés. Ou utilise l'avant du cahier pour le cours et les dernières pages à l'envers pour les fiches-méthodes.",
                imageUri = "diagram://subject_binders_system",
                imageCaption = "Code couleur par matière + 3 sections claires (Cours, Exercices, Devoirs) = zéro feuille perdue."
            ),
            RichAstuceStep(
                title = "Dater et titrer toutes les feuilles distribuées",
                description = "Quand le professeur distribue un polycopié ou rend un devoir corrigé, écris tout de suite la date et le numéro du chapitre en haut à droite, puis glisse-le dans ta pochette dédiée au lieu de le plier dans une poche."
            ),
            RichAstuceStep(
                title = "Conserver précieusement ses devoirs et corrigés",
                description = "Les devoirs rendus corrigés sont une mine d'or : les professeurs réutilisent souvent des questions très proches aux compositions et examens ! Classe-les avec le corrigé juste après le chapitre correspondant."
            ),
            RichAstuceStep(
                title = "Faire un rapide rangement de 5 minutes chaque samedi",
                description = "Une fois par semaine, vide les brouillons usés de ta pochette journalière, colle ou classe les feuilles distribuées de la semaine et vérifie qu'aucun chapitre ne manque."
            )
        ),
        mistakesToAvoid = listOf(
            "Écrire le cours d'histoire à la suite des exercices de mathématiques dans le même cahier.",
            "Plier les sujets d'examen et devoirs rendus en quatre dans la poche du pantalon.",
            "Jeter les feuilles d'exercices une fois la note rendue avant la fin de l'année."
        ),
        conclusion = "Un classement simple te fait gagner un temps précieux toute l'année et t'assure d'avoir toujours un cours complet le jour où commencent les révisions du trimestre.",
        keyTakeaway = "Date chaque feuille reçue, sépare chaque matière et range tes devoirs corrigés avec le chapitre."
    ),

    buildRichAstuceEntity(
        id = "astuce_23",
        orderIndex = 23,
        title = "Pourquoi le sommeil est-il important pour réussir à l'école ?",
        subtitle = "Comprendre comment la nuit consolide la mémoire et protège la concentration.",
        category = AstucesCategories.CAT_ORGANISATION,
        gradeLevel = "Primaire • Collège • Lycée • Technique • Supérieur",
        readingTimeMinutes = 5,
        difficultyLevel = "Essentiel",
        thumbnailUri = "drawable://astuce_sleep_rest_1794846949480",
        heroCaption = "Dormir suffisamment à heure régulière avec les affaires prêtes consolide ce qui a été appris dans la journée.",
        introduction = "Beaucoup d'élèves pensent que dormir moins pour veiller tard à réviser montre qu'on est sérieux. C'est tout le contraire ! Lorsque l'on manque de sommeil, on peine à suivre le professeur en classe, on fait des erreurs d'étourderie en calcul et on oublie deux fois plus vite ce qu'on a lu la veille.",
        objectives = listOf(
            "Comprendre le rôle biologique indispensable du sommeil dans la mémorisation.",
            "Déterminer sa durée de sommeil idéale et garder des horaires stables.",
            "Éviter les écrans et la lumière bleue avant d'aller dormir.",
            "Supprimer les veillées nocturnes grâce à une meilleure organisation en journée."
        ),
        chapterSummary = "C'est pendant le sommeil profond et paradoxal que le cerveau trie, classe et grave durablement les leçons de la journée. Adopter une heure de coucher régulière sans écran est l'un des meilleurs secrets des premiers de classe.",
        keyPoints = listOf(
            "Un élève de primaire a besoin de 9 à 10 h de sommeil ; un collégien/lycéen de 8 à 9 h.",
            "Dormir après avoir révisé une leçon grave mieux les souvenirs que veiller deux heures de plus.",
            "Couper les écrans 30 minutes avant le lit permet de s'endormir rapidement."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Comprendre ce que fait le cerveau pendant la nuit",
                description = "Pendant la journée, tes cahiers et cours remplissent une mémoire temporaire fragile. La nuit, pendant que tu dors profondément, le cerveau rejoue ces informations, supprime l'inutile et transfère l'essentiel vers la mémoire durable. Réviser sans dormir, c'est construire un mur sans laisser le ciment sécher."
            ),
            RichAstuceStep(
                title = "Adopter des heures de coucher et de réveil régulières",
                description = "Essaie de te coucher et de te lever presque à la même heure toute la semaine, y compris le week-end (avec au maximum 1 heure d'écart). Une horloge interne stable donne plus d'énergie dès le réveil sans somnolence au premier cours.",
                imageUri = "diagram://sleep_memory_cycle",
                imageCaption = "Cycle sain : dîner léger + sac prêt + 30 min sans écran → sommeil profond = mémoire consolidée."
            ),
            RichAstuceStep(
                title = "Éteindre les écrans au moins 30 minutes avant de dormir",
                description = "La lumière vive du téléphone et l'excitation des vidéos ou messages retardent l'endormissement et fragmentent le sommeil. Pose ton téléphone hors du lit, fais 10 minutes de lecture papier calme ou prépare tes vêtements, puis éteins la lumière."
            ),
            RichAstuceStep(
                title = "Éviter les nuits blanches et révisions tardives systématiques",
                description = "Si à 21 h 30 ou 22 h tes yeux piquent et que tu relis trois fois la même ligne sans la comprendre, ferme le cahier et dors ! Tu comprendras cette même page en 10 minutes demain matin à tête reposée."
            ),
            RichAstuceStep(
                title = "Préparer ses affaires avant de dormir pour libérer son esprit",
                description = "Savoir que ton sac est déjà prêt et que ton réveil est réglé enlève l'inquiétude du lendemain matin : tu t'endors plus vite et plus sereinement."
            )
        ),
        mistakesToAvoid = listOf(
            "Regarder des vidéos dans le noir sur son téléphone jusqu'à minuit ou 1 heure du matin.",
            "Croire qu'on peut « rattraper toute une semaine de fatigue » en dormant jusqu'à midi le dimanche.",
            "Boire du café ou des boissons sucrées énergisantes tard le soir pour rester éveillé."
        ),
        conclusion = "Le sommeil n'est pas du temps perdu sur tes études : c'est l'étape invisible pendant laquelle ton cerveau enregistre réellement ce que tu as travaillé.",
        keyTakeaway = "Protège 8 à 9 heures de sommeil régulier et pose le téléphone 30 minutes avant de dormir."
    ),

    buildRichAstuceEntity(
        id = "astuce_24",
        orderIndex = 24,
        title = "Comment équilibrer les études, le sport et les loisirs ?",
        subtitle = "Rester en forme physiquement et moralement pour maintenir un haut niveau toute l'année.",
        category = AstucesCategories.CAT_ORGANISATION,
        gradeLevel = "Collège • Lycée • BEP • CAP • Supérieur",
        readingTimeMinutes = 5,
        difficultyLevel = "Facile",
        thumbnailUri = "drawable://astuce_sport_study_1794847015170",
        heroCaption = "Alterner séances d'étude concentrées et activité sportive régulière oxygène le corps et l'esprit.",
        introduction = "Certains élèves s'interdisent toute activité physique ou tout loisir de peur de perdre du temps sur leurs cours, puis finissent par saturer en plein trimestre. À l'inverse, d'autres passent tout leur temps sur le terrain ou devant les écrans et laissent leurs cahiers de côté. La clé durable se trouve dans l'équilibre.",
        objectives = listOf(
            "Comprendre pourquoi le sport améliore la mémoire, le sommeil et la résistance au stress.",
            "Définir clairement ses priorités selon les périodes de l'année.",
            "Planifier ses séances de sport et de loisirs sans empiéter sur les devoirs.",
            "Respecter les moments de vraie récupération."
        ),
        chapterSummary = "L'équilibre entre études, sport et loisirs repose sur des priorités claires : faire passer les devoirs et le sommeil avant les sorties, intégrer 2 à 3 séances de sport par semaine pour évacuer le stress et préserver de vrais moments de détente en famille ou entre amis.",
        keyPoints = listOf(
            "Bouger régulièrement oxygène le cerveau, améliore l'humeur et aide à mieux dormir.",
            "Les loisirs viennent en récompense après avoir rempli le contrat d'étude prévu.",
            "En période d'examen, on allège les sorties longues mais on garde 20 minutes d'exercice pour décompresser."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Définir l'ordre clair des priorités",
                description = "La réussite scolaire et le repos restent la priorité numéro un. Place d'abord tes cours, tes devoirs et ton sommeil dans ta semaine, puis cale librement ton sport et tes loisirs dans les plages disponibles sans culpabiliser."
            ),
            RichAstuceStep(
                title = "Prévoir 2 à 3 moments de sport chaque semaine",
                description = "Football, course à pied, basketball, vélo, corde à sauter ou gymnastique : 30 à 60 minutes d'effort physique deux ou trois fois par semaine chassent la fatigue nerveuse accumulée en classe et redonnent une concentration neuve pour réviser le soir.",
                imageUri = "diagram://study_sport_balance",
                imageCaption = "Trio gagnant de la semaine : Études ciblées + Activité physique + Loisirs et repos."
            ),
            RichAstuceStep(
                title = "Ne jamais sacrifier systématiquement les révisions pour jouer",
                description = "Si un entraînement ou un match a lieu le samedi, avance tes devoirs importants dès le vendredi soir ou le samedi matin. L'élève organisé peut faire du sport librement parce que ses cahiers sont déjà à jour."
            ),
            RichAstuceStep(
                title = "Choisir des loisirs qui reposent vraiment",
                description = "Dessiner, écouter de la musique calme, jouer en plein air avec des amis ou discuter en famille recharge réellement l'énergie, bien mieux que passer trois heures passif à faire défiler des vidéos."
            ),
            RichAstuceStep(
                title = "Adapter légèrement le rythme à l'approche des examens",
                description = "À deux semaines du BEPC, du BEP ou du BAC, réduis les tournois ou sorties longues mais garde de courtes marches ou étirements quotidiens de 20 minutes pour évacuer le stress."
            )
        ),
        mistakesToAvoid = listOf(
            "S'enfermer des semaines entières sans bouger ni prendre l'air avant les examens.",
            "Partir jouer tout l'après-midi alors que les exercices du lendemain ne sont pas faits.",
            "Se coucher épuisé après un match tardif sans avoir préparé son cartable."
        ),
        conclusion = "Un corps actif et un esprit aéré apprennent plus vite qu'un élève épuisé devant son bureau du matin au soir. Trouve ton propre rythme équilibré et garde-le toute l'année.",
        keyTakeaway = "Finis d'abord tes devoirs prévus, puis profite sans regret de ton sport et de tes loisirs."
    )
)
