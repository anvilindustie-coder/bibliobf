package com.example.data.seed

import com.example.data.model.AstuceEntity

internal fun buildCat1And2Astuces(): List<AstuceEntity> = listOf(
    // =========================================================================
    // CATÉGORIE 1 : RÉVISION ET MÉMORISATION (1 à 6)
    // =========================================================================
    buildRichAstuceEntity(
        id = "astuce_01",
        orderIndex = 1,
        title = "Comment bien réviser ses leçons avant un devoir ?",
        subtitle = "Passer de la relecture passive à une maîtrise sereine et durable avant l'évaluation.",
        category = AstucesCategories.CAT_REVISION,
        gradeLevel = "Primaire • Collège • Lycée • Supérieur",
        readingTimeMinutes = 6,
        difficultyLevel = "Essentiel",
        thumbnailUri = "drawable://astuce_rev_desk_1794846923389",
        heroCaption = "Un espace calme, un calendrier visible et des fiches classées préparent une révision efficace.",
        introduction = "Beaucoup d'élèves relisent simplement leur cahier la veille d'un devoir en espérant tout retenir d'un coup. Résultat : devant la feuille d'examen, les notions se mélangent et le stress fait oublier l'essentiel. Bien réviser ne signifie pas lire dix fois le même paragraphe, mais organiser son effort sur plusieurs jours avec méthode.",
        objectives = listOf(
            "Installer un cadre de travail propice à la concentration dès le début de la séance.",
            "Distinguer les connaissances fondamentales des détails secondaires dans un chapitre.",
            "Planifier ses séances sur plusieurs jours pour mémoriser sans panique.",
            "Vérifier sa maîtrise réelle grâce à des exercices et des questions d'entraînement."
        ),
        chapterSummary = "Réussir un devoir repose sur quatre piliers : un espace de travail rangé, la compréhension préalable du cours, une répartition des révisions sur plusieurs jours et un entraînement actif par questions et exercices avant l'épreuve.",
        keyPoints = listOf(
            "On ne mémorise efficacement que ce que l'on a d'abord compris.",
            "Trois séances de 40 minutes espacées valent mieux qu'une nuit blanche de 3 heures.",
            "Se tester sans cahier révèle immédiatement ce qui reste à consolider."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Préparer un espace de révision clair et complet",
                description = "Avant même d'ouvrir un cahier, rassemble sur ta table tout ce dont tu auras besoin : le cahier de cours, le manuel, une feuille de brouillon, un stylo et de l'eau. Enlève tout objet inutile qui attire le regard. Un bureau ordonné envoie immédiatement à ton cerveau le signal que la séance commence."
            ),
            RichAstuceStep(
                title = "Relire et comprendre le cours avant de mémoriser",
                description = "Lis d'abord la leçon calmement du début à la fin comme une histoire logique. Demande-toi : « Quel est le problème posé par ce chapitre et comment y répond-on ? » Si un passage ou un exemple reste flou, reprends l'explication avec un camarade, un professeur ou l'assistant BiblioBF avant d'essayer d'apprendre par cœur."
            ),
            RichAstuceStep(
                title = "Repérer les notions essentielles et structurer le plan",
                description = "Souligne avec mesure uniquement les définitions officielles, les théorèmes, les formules clés et les dates charnières. Note les grands titres du chapitre sur une feuille à part pour visualiser l'architecture de la leçon. Tu sais ainsi exactement quoi réviser en priorité.",
                imageUri = "diagram://spaced_revision_plan",
                imageCaption = "Répartir les révisions sur plusieurs jours ancre les notions sans surcharge."
            ),
            RichAstuceStep(
                title = "Répartir les révisions sur 4 à 5 jours avant le devoir",
                description = "Dès que la date du devoir est annoncée, découpe le programme en petits blocs quotidiens : J-4 pour la compréhension et le tri, J-3 et J-2 pour l'entraînement sur exercices, et J-1 pour une courte consolidation. Ton cerveau consolide les souvenirs pendant chaque nuit de sommeil."
            ),
            RichAstuceStep(
                title = "S'entraîner activement avec des questions et exercices",
                description = "Ferme ton cahier et essaie de résoudre un exercice type ou de réciter les idées principales à haute voix ou par écrit. C'est au moment où tu fais l'effort de retrouver l'information que ta mémoire se renforce véritablement."
            ),
            RichAstuceStep(
                title = "Faire une dernière vérification rapide la veille",
                description = "La veille au soir, passe seulement 20 à 30 minutes à relire les formules, les erreurs fréquentes que tu as notées et ton plan général, puis range ton sac et couche-toi tôt. Un esprit reposé raisonne deux fois plus vite le matin du devoir."
            )
        ),
        mistakesToAvoid = listOf(
            "Tout réviser au dernier moment tard dans la nuit : la fatigue bloque la réflexion le lendemain.",
            "Lire passivement le cahier sans jamais fermer la page pour se tester.",
            "Surligner presque toutes les lignes du cours au point de ne plus distinguer l'essentiel."
        ),
        conclusion = "Préparer un devoir est une course d'endurance tranquille, pas un sprint de dernière minute. En comprenant d'abord, puis en t'entraînant un peu chaque jour, tu arrives en classe confiant et lucide.",
        keyTakeaway = "Commence toujours 4 jours à l'avance et teste-toi cahier fermé après chaque séance."
    ),

    buildRichAstuceEntity(
        id = "astuce_02",
        orderIndex = 2,
        title = "La méthode Pomodoro : travailler sans se fatiguer",
        subtitle = "Alterner concentration intense et courtes pauses pour doubler son efficacité.",
        category = AstucesCategories.CAT_REVISION,
        gradeLevel = "Primaire • Collège • Lycée • Supérieur",
        readingTimeMinutes = 5,
        difficultyLevel = "Facile",
        thumbnailUri = "drawable://astuce_rev_pomodoro_1794846946580",
        heroCaption = "Un minuteur visible et des cycles courts permettent d'avancer sans épuisement.",
        introduction = "Rester assis trois heures devant un livre finit souvent par faire rêvasser sans rien retenir. L'attention humaine fonctionne par vagues : elle est très vive pendant les vingt à trente premières minutes, puis chute rapidement si l'on ne fait aucune coupure. La méthode Pomodoro règle ce problème grâce à un rythme simple et motivant.",
        objectives = listOf(
            "Comprendre pourquoi les blocs courts protègent la qualité de la concentration.",
            "Appliquer concrètement le cycle classique de 25 minutes de travail et 5 minutes de pause.",
            "Adapter la durée des cycles selon son âge et la difficulté de la matière.",
            "Profiter des pauses pour récupérer vraiment sans se perdre sur les écrans."
        ),
        chapterSummary = "La technique Pomodoro consiste à découper son travail en blocs chronométrés de concentration pure suivis de vraies pauses courtes, puis d'une pause plus longue après quatre cycles. Ce rythme réduit la fatigue mentale et supprime l'envie d'abandonner.",
        keyPoints = listOf(
            "1 cycle standard = 25 minutes de travail concentré + 5 minutes de pause.",
            "Après 4 cycles réussis, accorde-toi une grande pause de 15 à 25 minutes.",
            "Les plus jeunes (primaire) peuvent démarrer avec des cycles de 15 minutes."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Choisir une tâche unique et claire avant de lancer le chrono",
                description = "Ne dis pas « je vais travailler les maths ». Fixe un objectif concret pour le bloc : « Je fais les exercices 2 et 3 sur les équations » ou « J'apprends la carte de géographie ». Plus l'objectif est précis, plus le cerveau démarre vite."
            ),
            RichAstuceStep(
                title = "Travailler 25 minutes sans aucune interruption",
                description = "Lance un minuteur (réveil, montre ou minuteur hors-ligne) pour 25 minutes. Pendant ce temps, tu ne consultes aucun message, tu ne changes pas de matière et tu restes engagé sur ton exercice. Si une pensée te traverse l'esprit, note-la sur un coin de brouillon pour y revenir pendant la pause.",
                imageUri = "diagram://pomodoro_cycle",
                imageCaption = "Cycle complet : 25 min d'effort ciblé, 5 min de respiration, grande pause au 4e cycle."
            ),
            RichAstuceStep(
                title = "Prendre une vraie pause active de 5 minutes",
                description = "Dès que le minuteur sonne, pose ton stylo même si tu as envie de continuer un peu : respecte la pause ! Lève-toi, étire tes épaules, bois un verre d'eau et regarde au loin par la fenêtre pour reposer tes yeux. Évite absolument d'ouvrir les réseaux sociaux durant ces 5 minutes, sinon la pause risque de durer une heure."
            ),
            RichAstuceStep(
                title = "Enchaîner jusqu'à quatre cycles avant la grande pause",
                description = "Coche chaque cycle terminé sur une petite feuille : voir les croix s'accumuler donne un fort sentiment d'accomplissement. Après quatre sessions (environ 2 heures au total), fais une vraie coupure de 20 minutes pour goûter, marcher ou discuter en famille."
            ),
            RichAstuceStep(
                title = "Adapter la durée selon son niveau scolaire",
                description = "En primaire (CP1 à CM2), un bloc de 15 minutes de travail et 5 minutes de jeu calme est idéal. Au collège et en BEP/CAP, le format 25/5 est parfait. Au lycée ou dans le supérieur pour des dissertations ou annales longues, tu peux passer à 40 minutes de travail pour 10 minutes de pause."
            )
        ),
        mistakesToAvoid = listOf(
            "Passer sa pause de 5 minutes sur TikTok ou WhatsApp : le cerveau reste stimulé et ne se repose pas.",
            "Sauter les pauses en pensant gagner du temps : on s'épuise dès le deuxième bloc.",
            "S'interrompre en plein bloc pour chercher un cahier ou regarder une notification."
        ),
        conclusion = "Travailler par cycles réguliers transforme une montagne de devoirs en petites étapes rapides et supportables. On finit sa séance plus vite et avec l'esprit frais.",
        keyTakeaway = "25 minutes d'attention totale suivies de 5 minutes loin des écrans suffisent pour relancer le cerveau."
    ),

    buildRichAstuceEntity(
        id = "astuce_03",
        orderIndex = 3,
        title = "Comment mémoriser rapidement une leçon ?",
        subtitle = "Les leviers de la mémoire active pour retenir durablement sans rabâcher.",
        category = AstucesCategories.CAT_REVISION,
        gradeLevel = "Primaire • Collège • Lycée • Supérieur",
        readingTimeMinutes = 6,
        difficultyLevel = "Essentiel",
        thumbnailUri = "drawable://astuce_memorize_cards_1794846990444",
        heroCaption = "Associer cartes-mots, schémas simples et rappel actif accélère la mémorisation.",
        introduction = "Apprendre une page entière par cœur mot à mot demande un effort épuisant et s'efface au bout de deux jours. Pour mémoriser vite et bien, il faut aider le cerveau à comprendre le sens global, organiser les mots-clés et s'entraîner à retrouver l'information sans regarder le cahier.",
        objectives = listOf(
            "Saisir le sens logique d'une leçon avant d'en retenir les termes précis.",
            "Découper un long texte en unités courtes faciles à assimiler.",
            "Utiliser la reformulation personnelle et le rappel actif à cahier fermé.",
            "Ancrer les connaissances sur le long terme par des rappels espacés."
        ),
        chapterSummary = "La mémoire retient beaucoup plus vite lorsque l'information est comprise, découpée en petits blocs, reformulée avec tes propres mots puis restituée à cahier fermé à intervalles réguliers.",
        keyPoints = listOf(
            "Le cerveau retient mieux les idées structurées que les phrases récitées mécaniquement.",
            "Expliquer la leçon à haute voix révèle immédiatement ce qui est vraiment su.",
            "La répétition espacée (J0, J+1, J+3, J+7) grave la leçon pour tout le trimestre."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Lire une première fois pour comprendre la logique",
                description = "Lis toute la leçon attentivement pour repérer le fil conducteur : la cause, le mécanisme, puis la conséquence. Ne cherche encore rien à mémoriser à cette étape ; cherche seulement à pouvoir résumer en une phrase de quoi parle le cours."
            ),
            RichAstuceStep(
                title = "Découper le cours en 3 ou 4 petits paquets",
                description = "Une grande page effraie la mémoire. Sépare-la en paragraphes numérotés ou par sous-titres courts (par exemple : Définition, Causes, Fonctionnement, Exemple). Travaille un seul bloc à la fois jusqu'à le maîtriser."
            ),
            RichAstuceStep(
                title = "Repérer les mots-clés et tracer un mini-schéma",
                description = "Entoure 3 à 5 mots-clés indispensables par paragraphe. Si le sujet s'y prête (cycle de l'eau, circuit électrique, frise historique, organigramme), dessine rapidement un schéma avec des flèches sur ton brouillon : une image mentale reste deux fois plus longtemps qu'un long texte."
            ),
            RichAstuceStep(
                title = "Expliquer la leçon avec ses propres mots",
                description = "Au lieu de répéter les mots exacts du cahier, imagine que tu expliques cette partie à un petit frère ou à un camarade absent. Utiliser ton propre vocabulaire prouve que l'idée est réellement comprise (tout en gardant les mots scientifiques ou définitions exactes exigés par le professeur)."
            ),
            RichAstuceStep(
                title = "Fermer le cahier et restituer de mémoire",
                description = "Cache ton cahier et écris sur une feuille blanche tout ce que tu sais du bloc travaillé. Ensuite seulement, ouvre le cahier et compare : corrige au stylo vert ce que tu as oublié ou déformé. Recommence immédiatement pour les points manquants.",
                imageUri = "diagram://memory_spacing_curve",
                imageCaption = "Chaque rappel espacé (le soir même, à J+1, J+3 et J+7) remonte la mémoire près de 100 %."
            ),
            RichAstuceStep(
                title = "Revoir à intervalles réguliers",
                description = "Consacre 5 minutes à te re-tester le soir même, le lendemain matin, trois jours plus tard puis la semaine suivante. Chaque rappel devient plus court et ancre la notion jusqu'à l'examen."
            )
        ),
        mistakesToAvoid = listOf(
            "Répéter une phrase dix fois à la suite les yeux fixés sur la page sans jamais la cacher.",
            "Apprendre dans le désordre sans comprendre le lien entre les idées.",
            "Négliger le rappel du lendemain alors que 60 % d'une leçon non revue s'oublie en 24 heures."
        ),
        conclusion = "La vraie rapidité vient de la méthode active : comprendre, résumer, fermer le cahier et tester sa mémoire. Ce qui semble prendre 5 minutes de réflexion au début fait gagner des heures ensuite.",
        keyTakeaway = "Ferme le cahier après chaque paragraphe et essaie de le restituer à l'écrit ou à voix haute."
    ),

    buildRichAstuceEntity(
        id = "astuce_04",
        orderIndex = 4,
        title = "Réviser efficacement avec les fiches de révision",
        subtitle = "Transformer un gros chapitre en une fiche claire, synthétique et rapide à relire.",
        category = AstucesCategories.CAT_REVISION,
        gradeLevel = "Collège • Lycée • BEP • Bac Pro • Supérieur",
        readingTimeMinutes = 6,
        difficultyLevel = "Moyen",
        thumbnailUri = "drawable://astuce_fiche_clean_1794846989504",
        heroCaption = "À gauche un cours dense ; à droite une fiche synthétique aérée et immédiatement exploitable.",
        introduction = "À l'approche du BEPC, du BEP ou du Baccalauréat, relire des centaines de pages de cahiers devient impossible. Pourtant, beaucoup d'élèves rédigent des fiches qui ne servent à rien parce qu'ils recopient presque tout leur cours en tout petit. Une bonne fiche est un outil d'entraînement rapide, pas un deuxième cahier.",
        objectives = listOf(
            "Comprendre le véritable rôle d'une fiche synthétique dans les révisions.",
            "Extraire uniquement l'ossature du cours : définitions, formules, dates et exemples types.",
            "Mettre en page la fiche avec des repères visuels simples et lisibles.",
            "S'en servir régulièrement pour s'auto-évaluer."
        ),
        chapterSummary = "Une fiche de révision efficace condense un chapitre entier sur une seule petite carte ou feuille recto-verso grâce aux titres clairs, aux formules encadrées, aux schémas simples et aux exemples types, sans jamais recopier de longs paragraphes.",
        keyPoints = listOf(
            "Une fiche doit tenir sur un format court (carte bristol ou 1 page A5/A4 maximum par chapitre).",
            "Utilise un code couleur constant (ex. bleu pour définitions, rouge pour formules, vert pour exemples).",
            "Faire la fiche soi-même représente déjà 50 % du travail de mémorisation."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Comprendre à quoi sert vraiment la fiche",
                description = "La fiche n'est pas faite pour remplacer le cours pendant l'année, mais pour déclencher le souvenir instantanément lorsque tu révises avant un devoir ou un examen. Un seul mot-clé sur la fiche doit te permettre de retrouver toute l'explication dans ta tête."
            ),
            RichAstuceStep(
                title = "Sélectionner uniquement définitions, formules et idées directrices",
                description = "Relis ton chapitre crayon à la main et pose-toi la question : « Si j'avais le droit à une petite aide écrite, que faudrait-il absolument y mettre ? » Retiens les définitions exactes, les relations mathématiques (ex. U = R × I ou théorème de Pythagore), les grandes dates et les étapes clés de méthode.",
                imageUri = "diagram://fiche_vs_course",
                imageCaption = "Une bonne fiche élimine le remplissage pour garder uniquement la structure et les formules."
            ),
            RichAstuceStep(
                title = "Structurer avec titres numérotés, tirets et schémas",
                description = "Oublie les phrases longues. Écris en style télégraphique avec des tirets courts, encadre les formules importantes, trace un petit croquis ou un tableau comparatif si deux notions se ressemblent (par exemple mitose vs méiose, ou montage série vs dérivation). Laisse de l'espace blanc entre chaque bloc pour ne pas fatiguer l'œil."
            ),
            RichAstuceStep(
                title = "Ajouter un exemple résolu ou un contre-exemple",
                description = "Une formule nue s'oublie ou s'applique mal le jour du devoir. Ajoute toujours en bas de fiche un court exemple chiffré avec les unités exactes, ou une phrase littéraire illustrant la règle étudiée."
            ),
            RichAstuceStep(
                title = "Utiliser ses fiches régulièrement en mode test",
                description = "Ne range pas tes fiches au fond d'un tiroir jusqu'à l'examen ! Relis-en deux ou trois pendant 10 minutes chaque weekend ou dans les moments calmes : cache le bas de la fiche avec ta main et vérifie si tu connais la suite."
            )
        ),
        mistakesToAvoid = listOf(
            "Recopier tout le cahier mot pour mot en écrivant minuscule pour tout faire rentrer.",
            "Utiliser six couleurs fluorescentes différentes qui rendent la page illisible.",
            "Télécharger les fiches d'un autre sans les adapter : c'est en triant soi-même qu'on retient."
        ),
        conclusion = "La rédaction d'une fiche oblige ton esprit à trier, hiérarchiser et clarifier le cours. Bien rangées par matière, tes fiches deviennent ton meilleur allié pour réussir les examens de fin d'année.",
        keyTakeaway = "Moins de texte, plus de structure : vise une fiche lisible en 3 minutes pour chaque chapitre."
    ),

    buildRichAstuceEntity(
        id = "astuce_05",
        orderIndex = 5,
        title = "Comment réussir ses révisions en groupe ?",
        subtitle = "Travailler à plusieurs pour progresser vite sans transformer la séance en bavardage.",
        category = AstucesCategories.CAT_REVISION,
        gradeLevel = "Collège • Lycée • BEP • Bac Pro • Supérieur",
        readingTimeMinutes = 5,
        difficultyLevel = "Facile",
        thumbnailUri = "drawable://astuce_rev_group_1794846947527",
        heroCaption = "Un petit groupe de 3 à 4 camarades motivés permet d'expliquer, de corriger et de s'interroger mutuellement.",
        introduction = "Réviser à plusieurs peut être extrêmement stimulant lorsque chacun apporte ses idées et corrige les erreurs des autres. Mais sans règles précises, la séance dérive vite en discussions hors sujet, en rires ou en perte de temps sur les téléphones. Voici comment organiser un vrai groupe de réussite.",
        objectives = listOf(
            "Constituer un groupe équilibré de taille idéale (3 à 4 élèves maximum).",
            "Préparer un ordre du jour précis avant de se retrouver.",
            "Utiliser l'explication mutuelle et le questionnement croisé pour progresser.",
            "Préserver la discipline pendant la séance."
        ),
        chapterSummary = "Une séance de révision en groupe réussie réunit 3 ou 4 élèves préparés à l'avance autour d'un objectif précis, où chacun explique une partie à tour de rôle avant de résoudre des exercices et de se poser des questions.",
        keyPoints = listOf(
            "Au-delà de 4 personnes, le bruit augmente et chacun travaille moins.",
            "On ne vient jamais les mains vides : chacun relit le chapitre seul avant la rencontre.",
            "Expliquer une notion à un camarade est le test le plus fiable de ta propre compréhension."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Former un petit groupe sérieux de 3 à 4 camarades",
                description = "Choisis deux ou trois camarades vraiment décidés à progresser — pas forcément uniquement tes meilleurs amis si vous avez tendance à trop discuter ensemble. Un groupe de 3 à 4 permet à tout le monde de parler sans désordre."
            ),
            RichAstuceStep(
                title = "Fixer un objectif précis et un horaire avant de se voir",
                description = "La veille, décidez ensemble : « Demain de 15 h à 17 h à la bibliothèque, on travaille le chapitre sur les fonctions et on résout l'ancien sujet du BEPC 2023. » Chacun arrive alors avec les bons cahiers et déjà familiarisé avec la leçon."
            ),
            RichAstuceStep(
                title = "Répartir les parties et devenir professeur à tour de rôle",
                description = "Découpez le chapitre en 3 ou 4 sous-parties : chaque membre prépare son segment pendant 15 minutes puis l'explique clairement aux autres au brouillon ou au tableau. Si celui qui explique bloque, tout le groupe cherche ensemble dans le cours la solution exacte.",
                imageUri = "diagram://group_study_roles",
                imageCaption = "Chacun prépare un point, l'explique aux autres puis tout le groupe résout un exercice."
            ),
            RichAstuceStep(
                title = "Se poser des questions pièges mutuellement",
                description = "Pendant les 20 dernières minutes, organisez un mini-quiz oral : chacun pose deux questions difficiles tirées du cours ou des devoirs passés. Corriger immédiatement une fausse piste évite de refaire l'erreur le jour de l'examen."
            ),
            RichAstuceStep(
                title = "Mettre les téléphones de côté et respecter les pauses",
                description = "Posez tous les téléphones en mode silencieux au bout de la table (sauf si un élève consulte un sujet sur BiblioBF) et gardez une vraie pause de 10 minutes à mi-séance pour souffler puis repartir concentrés."
            )
        ),
        mistakesToAvoid = listOf(
            "Se retrouver à 7 ou 8 élèves : la moitié écoute sans rien écrire.",
            "Arriver sans avoir relu la leçon : le groupe avance au ralenti.",
            "Laisser un seul bon élève résoudre tous les exercices pendant que les autres recopient."
        ),
        conclusion = "Bien cadré, le travail en groupe brise l'isolement face aux matières difficiles et multiplie la motivation. À deux ou trois, les points bloquants deviennent clairs en quelques minutes.",
        keyTakeaway = "Limitez le groupe à 3–4 élèves avec un objectif horaire clair et un tour de rôle d'explications."
    ),

    buildRichAstuceEntity(
        id = "astuce_06",
        orderIndex = 6,
        title = "Comment se préparer efficacement à un examen ?",
        subtitle = "Stratégie complète sur plusieurs semaines pour arriver calme et prêt au CEP, BEPC, BEP ou BAC.",
        category = AstucesCategories.CAT_REVISION,
        gradeLevel = "CM2 • 3e • BEP • CAP • Terminale • Supérieur",
        readingTimeMinutes = 7,
        difficultyLevel = "Moyen",
        thumbnailUri = "drawable://astuce_exam_prep_1794846991104",
        heroCaption = "Calendrier anticipé, entraînement chronométré sur annales et matériel vérifié assurent la sérénité.",
        introduction = "Un examen officiel (CEP, BEPC, CAP, BEP, Baccalauréat ou partiel) ne ressemble pas à un simple devoir surveillé : il porte sur tout le programme de l'année et demande de gérer son temps et son énergie sur plusieurs épreuves d'affilée. L'improvisation est le principal ennemi de la réussite.",
        objectives = listOf(
            "Planifier ses révisions sur 4 à 6 semaines sans impasse sur le programme.",
            "Donner la juste priorité aux matières à gros coefficient et aux points faibles.",
            "S'entraîner sur d'anciens sujets en conditions réelles chronométrées.",
            "Préparer logistique, matériel et sommeil avant le jour J."
        ),
        chapterSummary = "Réussir un examen demande un rétroplanning démarré plusieurs semaines à l'avance, une priorité donnée aux matières à fort coefficient ou fragiles, un entraînement chronométré sur annales corrigées et une hygiène de vie irréprochable les derniers jours.",
        keyPoints = listOf(
            "Établis ton programme de révision au moins 4 semaines avant la première épreuve.",
            "Travaille les anciens sujets montre en main sans regarder le corrigé avant la fin.",
            "Prépare convocation, pièce d'identité et trousse complète 48 heures avant."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Construire un rétroplanning réaliste plusieurs semaines avant",
                description = "Liste tous les chapitres de chaque matière sur une grande feuille. Répartis-les semaine par semaine en gardant toujours la dernière semaine pour des révisions générales et des sujets blancs. Coche chaque chapitre terminé pour garder le moral."
            ),
            RichAstuceStep(
                title = "Cibler d'abord les matières difficiles et forts coefficients",
                description = "Ne te contente pas de réviser tes matières préférées qui te donnent déjà une bonne note ! Consacre deux fois plus de créneaux aux matières à fort coefficient ou aux chapitres où tu as perdu des points durant l'année."
            ),
            RichAstuceStep(
                title = "Travailler les anciens sujets et annales dans les conditions de l'épreuve",
                description = "Prends un sujet officiel des années précédentes dans BiblioBF, isole-toi sur une table avec uniquement le matériel autorisé (règle, calculatrice non programmable selon la filière, stylo) et lance un minuteur pour la durée réelle de l'épreuve. Compare ensuite ta copie avec le corrigé en notant chaque point perdu.",
                imageUri = "diagram://exam_retroplanning",
                imageCaption = "De J-30 à Jour J : trier les chapitres, simuler des épreuves réelles, puis relire au calme."
            ),
            RichAstuceStep(
                title = "Préparer ses documents administratifs et sa trousse à l'avance",
                description = "Deux jours avant l'examen, rassemble dans une pochette transparente ta convocation, ta carte d'identité ou scolaire, deux stylos bleus ou noirs qui fonctionnent bien, un crayon, une gomme, une règle graduée, un compas, une calculatrice avec piles vérifiées et une montre simple."
            ),
            RichAstuceStep(
                title = "Protéger son sommeil et son calme la veille",
                description = "Stoppe les révisions intenses vers 18 h ou 19 h la veille de l'épreuve. Relis juste 15 minutes tes fiches de formules, mange léger, prépare tes vêtements et dors 8 heures. Le matin, pars tôt pour éviter le stress d'arriver en retard devant le centre d'examen."
            )
        ),
        mistakesToAvoid = listOf(
            "Faire l'impasse sur un chapitre en pariant qu'il « ne tombera pas cette année ».",
            "Lire les corrigés d'annales comme un roman au lieu de rédiger soi-même la solution.",
            "Veiller jusqu'à 2 heures du matin la veille en buvant trop de café ou de boissons excitantes."
        ),
        conclusion = "La sérénité le jour de l'examen n'est pas un hasard : elle naît de semaines de petits progrès réguliers et de simulations concrètes sur de vrais sujets.",
        keyTakeaway = "Fais au moins deux épreuves blanches chronométrées par matière importante avant le jour J."
    ),

    // =========================================================================
    // CATÉGORIE 2 : COMPORTEMENT ET TRAVAIL À LA MAISON (7 à 12)
    // =========================================================================
    buildRichAstuceEntity(
        id = "astuce_07",
        orderIndex = 7,
        title = "Comment créer un bon environnement pour étudier à la maison ?",
        subtitle = "Aménager un coin propre, lumineux et calme qui donne envie de se concentrer.",
        category = AstucesCategories.CAT_MAISON,
        gradeLevel = "Primaire • Collège • Lycée",
        readingTimeMinutes = 5,
        difficultyLevel = "Facile",
        thumbnailUri = "drawable://astuce_desk_compare_1794846990909",
        heroCaption = "Comparaison nette : le désordre disperse l'attention, tandis qu'un coin clair et rangé libère l'esprit.",
        introduction = "Il est très difficile de réussir ses devoirs quand on essaie d'écrire sur un coin de canapé devant la télévision allumée ou sur une table encombrée d'objets et de restes de repas. Même sans avoir une grande chambre individuelle, il est toujours possible d'aménager un espace dédié qui aide le cerveau à se concentrer vite.",
        objectives = listOf(
            "Repérer l'endroit le plus calme et le mieux adapté de la maison pour étudier.",
            "Organiser sa table avec le matériel strictement nécessaire.",
            "Veiller à l'éclairage et à la bonne posture pour éviter la fatigue.",
            "Garder son espace de travail propre chaque jour."
        ),
        chapterSummary = "Un bon coin d'étude n'a pas besoin d'être grand : il doit simplement être calme, bien éclairé, dégagé de toute distraction visuelle et équipé uniquement du matériel nécessaire posé sur une surface propre.",
        keyPoints = listOf(
            "Évite d'étudier allongé sur le lit : le lit associe le cerveau au sommeil.",
            "Un bon éclairage placé du côté opposé à la main qui écrit évite les ombres fatigantes.",
            "Range systématiquement ton bureau 2 minutes après chaque séance."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Choisir l'endroit le plus calme et s'asseoir correctement",
                description = "Installe-toi à une table stable avec une chaise à la bonne hauteur, les deux pieds posés au sol et le dos droit. Si la maison est animée en début de soirée, choisis un coin orienté vers un mur plutôt que face au passage ou à la télévision."
            ),
            RichAstuceStep(
                title = "Désencombrer la table avant d'ouvrir les cahiers",
                description = "Enlève les assiettes, les emballages, les jouets et les cahiers des autres matières. Garde devant toi uniquement le cahier, le livre du moment et ta trousse. Moins il y a d'objets dans ton champ de vision, plus ta mémoire travaille efficacement.",
                imageUri = "diagram://desk_tidy_checklist",
                imageCaption = "Les 5 réflexes d'un coin d'étude performant : lumière, chaise droite, matériel prêt, calme, propreté."
            ),
            RichAstuceStep(
                title = "Assurer un éclairage suffisant et régulier",
                description = "Profite au maximum de la lumière du jour près d'une fenêtre sans éblouissement direct. Le soir, utilise une lampe ou un éclairage clair qui illumine bien toute la page : travailler dans la pénombre provoque maux de tête et baisse rapide de concentration."
            ),
            RichAstuceStep(
                title = "Préparer les fournitures à portée de main",
                description = "Aie toujours un petit pot ou une trousse avec stylo bleu, stylo rouge, crayon bien taillé, gomme et règle. Se lever trois fois pendant un devoir pour chercher une gomme casse complètement la concentration."
            ),
            RichAstuceStep(
                title = "Maintenir la propreté à la fin de chaque séance",
                description = "Quand tu termines tes devoirs, empile tes livres, referme les cahiers, jette les brouillons froissés à la poubelle et essuie la table si besoin. Le lendemain, retrouver un espace net donne immédiatement envie de s'y remettre."
            )
        ),
        mistakesToAvoid = listOf(
            "Faire ses devoirs allongé sur un matelas ou un tapis devant une série télévisée.",
            "Laisser s'accumuler feuilles volantes, emballages et câbles sur sa table.",
            "Travailler le soir sous la seule lumière bleue d'un écran."
        ),
        conclusion = "L'ordre extérieur crée le calme intérieur. En prenant quelques minutes pour préparer un petit coin studieux et propre, chaque heure d'étude devient plus reposante et plus productive.",
        keyTakeaway = "Table dégagée, dos droit, lumière claire et zéro écran inutile devant les yeux."
    ),

    buildRichAstuceEntity(
        id = "astuce_08",
        orderIndex = 8,
        title = "Comment concilier les études et les tâches ménagères ?",
        subtitle = "Participer activement à la vie de famille tout en protégeant son temps de révision.",
        category = AstucesCategories.CAT_MAISON,
        gradeLevel = "Primaire • Collège • Lycée",
        readingTimeMinutes = 5,
        difficultyLevel = "Facile",
        thumbnailUri = "drawable://astuce_home_chores_1794846949103",
        heroCaption = "En accomplissant vite les tâches prioritaires dès l'arrivée ou selon un créneau fixe, le temps d'étude reste protégé.",
        introduction = "Beaucoup de jeunes élèves doivent aider leurs parents à la maison : faire la vaisselle, balayer la cour, puiser l'eau, faire les courses ou veiller sur les plus petits. Parfois, on a l'impression de ne plus avoir le temps ni l'énergie pour étudier. Pourtant, avec une bonne organisation et du dialogue, entraide familiale et réussite scolaire vont très bien ensemble.",
        objectives = listOf(
            "Valoriser son rôle responsable à la maison sans culpabiliser.",
            "Planifier les tâches ménagères et les devoirs dans des créneaux réalistes.",
            "Agir avec rapidité et méthode sur les tâches prioritaires.",
            "Communiquer sereinement avec ses parents lorsque les examens approchent."
        ),
        chapterSummary = "Concilier maison et école consiste à regrouper les tâches ménagères sur des créneaux fixes, à commencer par les plus urgentes sans traîner, puis à protéger un vrai bloc d'étude calme convenu avec ses parents.",
        keyPoints = listOf(
            "Faire une tâche ménagère avec entrain prend deux fois moins de temps qu'en traînant.",
            "Mieux vaut séparer nettement l'heure des tâches et l'heure des cahiers.",
            "Les parents soutiennent volontiers un enfant qui respecte déjà ses responsabilités."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Faire le point sur ses responsabilités quotidiennes",
                description = "Liste calmement les tâches qui te reviennent habituellement : par exemple balayer le matin, laver la vaisselle après le repas ou ranger ta chambre. En connaissant d'avance ce que la famille attend de toi, tu évites les imprévus qui coupent tes révisions."
            ),
            RichAstuceStep(
                title = "Fixer un enchaînement clair entre retour d'école, maison et cahiers",
                description = "En rentrant des cours, accorde-toi 20 minutes pour te rafraîchir et manger, réalise immédiatement les tâches ménagères urgentes avec efficacité, puis installe-toi à tes devoirs. Ne reste pas à procrastiner entre deux tâches : cela fait perdre toute l'après-midi.",
                imageUri = "diagram://chores_time_blocks",
                imageCaption = "Séparer nettement le créneau maison du créneau étude évite la fatigue et les conflits."
            ),
            RichAstuceStep(
                title = "Terminer les tâches prioritaires sans distraction",
                description = "Lorsque tu fais la vaisselle ou le ménage, concentre-toi uniquement dessus pour finir vite et proprement. Tu gagnes parfois 30 à 45 minutes supplémentaires pour tes devoirs ou ton sommeil."
            ),
            RichAstuceStep(
                title = "Dialoguer respectueusement avec ses parents en période de devoirs",
                description = "Si tu as un gros devoir ou un examen à préparer cette semaine, explique-le poliment à tes parents à l'avance : « Papa, Maman, j'ai un devoir de mathématiques important vendredi ; puis-je faire le rangement dès 16 h pour être totalement libre de réviser de 17 h 30 à 19 h ? » La clarté rassure toujours les adultes."
            ),
            RichAstuceStep(
                title = "Anticiper le week-end pour alléger la semaine",
                description = "Profite du samedi matin pour les tâches plus longues (lessive, grand rangement, courses) afin de libérer tes soirées de semaine pour les leçons et exercices."
            )
        ),
        mistakesToAvoid = listOf(
            "Utiliser le téléphone tout en faisant le ménage et mettre deux heures au lieu de vingt minutes.",
            "Attendre 21 heures épuisé pour commencer ses devoirs après avoir repoussé toute la journée.",
            "Râler ou répondre mal aux parents au lieu de proposer une organisation honnête."
        ),
        conclusion = "Aider sa famille développe le sens des responsabilités, l'organisation et l'humilité. En cadrant tes horaires, tu remplis tes devoirs à la maison tout en avançant brillamment à l'école.",
        keyTakeaway = "Exécute tes tâches maison rapidement dans un créneau fixe, puis protège ton bloc de devoirs."
    ),

    buildRichAstuceEntity(
        id = "astuce_09",
        orderIndex = 9,
        title = "Pourquoi faut-il limiter le téléphone pendant les études ?",
        subtitle = "Comprendre le piège des notifications et reprendre le contrôle sur son attention.",
        category = AstucesCategories.CAT_MAISON,
        gradeLevel = "Primaire • Collège • Lycée",
        readingTimeMinutes = 5,
        difficultyLevel = "Essentiel",
        thumbnailUri = "drawable://astuce_home_study_1794846924331",
        heroCaption = "Le téléphone posé hors de portée sur une autre étagère permet une vraie concentration continue.",
        introduction = "Beaucoup d'élèves pensent pouvoir réviser tout en gardant leur téléphone juste à côté de leur cahier « au cas où ». En réalité, même sans sonnerie, la simple présence d'un écran qui s'allume attire l'œil et coupe la réflexion toutes les cinq minutes. Au bout de deux heures, on est fatigué tout en n'ayant presque rien retenu.",
        objectives = listOf(
            "Comprendre comment chaque notification brise la mémoire de travail.",
            "Adopter des règles pratiques pour éloigner le smartphone durant les devoirs.",
            "Distinguer l'usage scolaire utile (BiblioBF, recherche) du divertissement.",
            "Réserver des plages de détente maîtrisées après l'effort."
        ),
        chapterSummary = "Chaque notification interrompt le fil de pensée et demande jusqu'à 10 à 15 minutes au cerveau pour retrouver sa pleine concentration. Limiter et éloigner le téléphone pendant l'étude permet de finir ses devoirs deux fois plus vite.",
        keyPoints = listOf(
            "Le « multitâche » entre messages et leçons est un mythe : la qualité des deux chute.",
            "Couper les notifications ou activer « Ne pas déranger » protège immédiatement ton attention.",
            "Sur BiblioBF, télécharge tes cours avant pour travailler hors-ligne sans tentation."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Comprendre l'effet caché des interruptions numériques",
                description = "À chaque « ding » de message, ton cerveau quitte l'équation ou le texte qu'il analysait pour imaginer qui t'écrit. Même si tu ne regardes l'écran que 15 secondes, il faut ensuite plusieurs minutes pour retrouver exactement le fil de ton raisonnement. Dix interruptions dans la soirée font perdre presque une heure entière."
            ),
            RichAstuceStep(
                title = "Poser le téléphone dans une autre pièce ou hors de vue",
                description = "Pendant tes séances de mémorisation sur cahier papier, mets le téléphone en mode silencieux ou avion et pose-le dans un tiroir, un sac fermé ou sur une étagère éloignée. Loin des yeux, le réflexe automatique de déverrouiller l'écran disparaît en quelques jours.",
                imageUri = "diagram://phone_focus_split",
                imageCaption = "Téléphone à côté = attention morcelée ; téléphone rangé = travail fluide et deux fois plus rapide."
            ),
            RichAstuceStep(
                title = "Désactiver les alertes inutiles et utiliser le mode Ne pas déranger",
                description = "Dans les paramètres de ton téléphone, coupe les notifications des réseaux sociaux, des jeux et des groupes non scolaires pendant tes heures d'étude. Tu choisiras toi-même quand consulter tes messages, au lieu de subir chaque alerte."
            ),
            RichAstuceStep(
                title = "Utiliser le téléphone uniquement comme outil d'apprentissage ciblé",
                description = "Lorsque tu ouvres BiblioBF pour lire un sujet d'examen, revoir une leçon manquée ou interroger l'assistant pédagogique, fixe-toi un but précis (ex. « lire la fiche de SVT puis faire l'exercice sur cahier ») et referme l'écran dès que tu passes à la rédaction."
            ),
            RichAstuceStep(
                title = "Garder un vrai temps de détente après avoir tout fini",
                description = "Plutôt que de grappiller des vidéos entre deux exercices, termine d'abord ton programme de révision du jour, puis accorde-toi 20 ou 30 minutes de détente tranquille en récompense, la conscience légère."
            )
        ),
        mistakesToAvoid = listOf(
            "Réviser avec le téléphone posé juste à côté du cahier « juste pour voir l'heure ».",
            "Passer d'un cours PDF à des messages ou vidéos courtes toutes les trois minutes.",
            "Garder le téléphone sous l'oreiller tard le soir après les révisions."
        ),
        conclusion = "Le téléphone est un outil formidable quand c'est toi qui décides de son usage, et un voleur de temps lorsqu'il capte ton attention à ta place. Reprends le contrôle dès ce soir.",
        keyTakeaway = "Active le mode Ne pas déranger et place ton téléphone hors de vue dès que tu ouvres un cahier."
    ),

    buildRichAstuceEntity(
        id = "astuce_10",
        orderIndex = 10,
        title = "Comment développer de bonnes habitudes de lecture ?",
        subtitle = "Enrichir son vocabulaire, son orthographe et sa compréhension grâce à 15 minutes par jour.",
        category = AstucesCategories.CAT_MAISON,
        gradeLevel = "Primaire • Collège • Lycée",
        readingTimeMinutes = 5,
        difficultyLevel = "Facile",
        thumbnailUri = "drawable://astuce_read_corner_1794846969646",
        heroCaption = "Un coin tranquille, des ouvrages variés et un petit carnet de vocabulaire rendent la lecture agréable.",
        introduction = "Beaucoup d'élèves pensent que la lecture n'est utile qu'en cours de français. Pourtant, lire mal ou trop lentement bloque aussi la compréhension des problèmes de mathématiques, des énoncés de physique ou des documents d'histoire-géographie. Bonne nouvelle : aimer lire s'entraîne facilement sans pression.",
        objectives = listOf(
            "Installer une courte routine quotidienne de lecture sans ennui.",
            "Choisir des textes adaptés à son âge et à ses centres d'intérêt.",
            "Enrichir activement son vocabulaire à l'aide d'un petit carnet personnel.",
            "Mieux mémoriser ce qu'on lit en formulant de courts résumés."
        ),
        chapterSummary = "Lire 15 minutes ou 5 à 10 pages chaque jour, dans des livres variés adaptés à son niveau tout en notant les mots nouveaux dans un carnet, améliore rapidement l'expression écrite, l'orthographe et la réussite dans toutes les matières.",
        keyPoints = listOf(
            "La régularité (15 minutes par jour) transforme plus l'expression que 3 heures une fois par mois.",
            "Un petit carnet de mots nouveaux enrichit directement tes rédactions et dissertations.",
            "Varier romans, contes, documentaires et manuels maintient la curiosité."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Lire un court moment chaque jour au calme",
                description = "Commence doucement par 10 à 15 minutes par jour — par exemple après le goûter ou juste avant de dormir. Lis à ton rythme sans te forcer à avaler cinquante pages d'un coup : l'objectif est que ce moment devienne un rendez-vous agréable."
            ),
            RichAstuceStep(
                title = "Choisir des ouvrages adaptés à ton niveau et tes goûts",
                description = "Si un texte contient dix mots inconnus sur une seule page, il est peut-être encore trop complexe. Choisis d'abord des histoires, romans africains et classiques, biographies ou livres documentaires qui t'intriguent vraiment, puis monte progressivement en difficulté."
            ),
            RichAstuceStep(
                title = "Tenir un petit carnet de vocabulaire et belles expressions",
                description = "Garde un petit cahier ou une note dédiée : à chaque mot inconnu ou phrase bien tournée, note-le rapidement, cherche son sens exact dans le dictionnaire puis invente une phrase simple avec ce mot pour l'adopter pour de bon.",
                imageUri = "diagram://reading_vocab_habit",
                imageCaption = "Routine en 4 gestes : lire 15 min, noter 2 mots nouveaux, chercher leur sens, résumer en 2 phrases."
            ),
            RichAstuceStep(
                title = "Résumer mentalement le passage lu",
                description = "Lorsque tu refermes le livre, prends 30 secondes pour te raconter ce qui vient de se passer : « Qu'ai-je appris aujourd'hui ? Quel est le point de vue du personnage ? » Cette habitude entraîne directement l'esprit de synthèse demandé aux examens."
            ),
            RichAstuceStep(
                title = "Varier les genres de lecture tout au long de l'année",
                description = "Alterne entre romans, pièces de théâtre au programme, documentaires scientifiques, articles éducatifs et livres pratiques de BiblioBF. Chaque genre t'apporte un vocabulaire et une façon de raisonner différente."
            )
        ),
        mistakesToAvoid = listOf(
            "Lire trop vite sans chercher à comprendre un passage flou.",
            "Sauter systématiquement tous les mots inconnus sans jamais vérifier leur sens.",
            "Se limiter aux résumés tout faits sur Internet au lieu de lire les vraies œuvres."
        ),
        conclusion = "Chaque page lue aujourd'hui devient une idée claire pour ta prochaine rédaction et une meilleure compréhension des sujets d'examen demain.",
        keyTakeaway = "Lis 15 minutes chaque soir et note au moins 2 nouveaux mots par semaine dans un carnet."
    ),

    buildRichAstuceEntity(
        id = "astuce_11",
        orderIndex = 11,
        title = "Comment respecter ses parents et ses enseignants tout en étant responsable ?",
        subtitle = "Construire des relations sereines fondées sur l'écoute, la politesse et l'autonomie.",
        category = AstucesCategories.CAT_MAISON,
        gradeLevel = "Primaire • Collège • Lycée",
        readingTimeMinutes = 5,
        difficultyLevel = "Facile",
        thumbnailUri = "drawable://astuce_respect_talk_1794846969529",
        heroCaption = "Savoir écouter, parler calmement et assumer ses actes forge la confiance avec parents et professeurs.",
        introduction = "Les incompréhensions entre jeunes, parents et professeurs naissent souvent d'un ton sec, d'un manque d'écoute ou d'erreurs cachées par peur d'être réprimandé. Pourtant, le respect n'empêche pas de s'exprimer : c'est au contraire la meilleure façon d'être écouté, soutenu et respecté en retour comme un élève mature.",
        objectives = listOf(
            "Adopter une attitude polie, calme et attentive à la maison comme au lycée.",
            "Respecter le règlement de la maison et de l'établissement sans surveillance permanente.",
            "Savoir exprimer un désaccord ou demander de l'aide avec respect.",
            "Reconnaître ses erreurs et gagner progressivement en autonomie."
        ),
        chapterSummary = "Le vrai respect unit politesse, écoute attentive, dialogue calme et sens des responsabilités : un élève qui assume son travail, respecte les règles et reconnaît ses erreurs gagne naturellement la confiance des adultes.",
        keyPoints = listOf(
            "La manière dont on répond compte autant que ce qu'on dit.",
            "Reconnaître une erreur honnêtement évite qu'elle ne s'aggrave et montre sa maturité.",
            "Être responsable, c'est agir correctement même quand personne ne regarde."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Pratiquer la politesse quotidienne et l'écoute réelle",
                description = "Salue franchement tes parents le matin et tes enseignants en entrant en classe, regarde ton interlocuteur quand il te parle et écoute jusqu'au bout avant de répondre. Ces gestes simples créent immédiatement un climat apaisé et respectueux."
            ),
            RichAstuceStep(
                title = "Respecter les règles de la maison et de l'école sans tricher",
                description = "Les règles — arriver à l'heure, porter une tenue correcte, respecter le calme en classe ou rentrer à l'heure convenue — existent pour protéger la vie commune et ta propre réussite. Les suivre volontairement prouve que tu n'as pas besoin d'être surveillé comme un tout-petit."
            ),
            RichAstuceStep(
                title = "Apprendre à communiquer calmement en cas de difficulté",
                description = "Si une punition, une note ou une remarque te semble injuste, ne hausse pas la voix devant tout le monde et ne claque pas la porte. Attends un moment calme et explique ton point de vue poliment : « Monsieur / Maman, puis-je vous expliquer ce qui s'est passé ? » Tu seras bien mieux entendu.",
                imageUri = "diagram://respectful_dialogue",
                imageCaption = "En cas de malentendu : garder son calme, écouter d'abord, puis expliquer avec des faits."
            ),
            RichAstuceStep(
                title = "Reconnaître ses torts et réparer quand c'est nécessaire",
                description = "Si tu n'as pas fait un devoir, si tu as obtenu une mauvaise note ou commis une maladresse, dis la vérité rapidement plutôt que de cacher le cahier ou inventer une excuse. Propose tout de suite comment tu vas corriger la situation (« je vais refaire cet exercice ce soir »)."
            ),
            RichAstuceStep(
                title = "Prendre ses initiatives scolaires de façon autonome",
                description = "Prépare tes affaires, note tes devoirs et révise sans attendre que tes parents te le rappellent dix fois. C'est cette régularité qui te donne peu à peu une vraie liberté et la fierté de réussir par toi-même."
            )
        ),
        mistakesToAvoid = listOf(
            "Lever les yeux au ciel, soupirer fort ou couper la parole à un adulte qui conseille.",
            "Cacher un carnet de notes ou falsifier une signature par crainte d'une réaction.",
            "Suivre un groupe de camarades irrespectueux par peur de se démarquer."
        ),
        conclusion = "La maturité scolaire ne se voit pas seulement aux notes, mais dans le caractère. Un élève respectueux, honnête et responsable ouvre devant lui toutes les portes de la confiance et du soutien.",
        keyTakeaway = "Écoute avec respect, parle avec calme, assume tes erreurs et tiens tes engagements sans rappel."
    ),

    buildRichAstuceEntity(
        id = "astuce_12",
        orderIndex = 12,
        title = "Comment éviter la paresse et retrouver la motivation ?",
        subtitle = "Briser la panne d'envie grâce aux micro-objectifs et à la règle des 5 minutes.",
        category = AstucesCategories.CAT_MAISON,
        gradeLevel = "Primaire • Collège • Lycée",
        readingTimeMinutes = 6,
        difficultyLevel = "Moyen",
        thumbnailUri = "drawable://astuce_motivate_check_1794846992889",
        heroCaption = "Cocher de petits objectifs concrets transforme la fatigue mentale en élan positif.",
        introduction = "Il arrive à tout élève d'avoir des jours sans aucune envie d'ouvrir un cahier : le programme paraît trop lourd, une mauvaise note a découragé ou l'on se sent simplement fatigué. Attendre que « l'envie arrive toute seule » est une erreur : en réalité, la motivation apparaît souvent APRÈS avoir commencé une petite action facile.",
        objectives = listOf(
            "Identifier les véritables causes de son manque d'élan (fatigue, peur de l'échec, tâche trop floue).",
            "Utiliser la règle des 5 minutes pour lancer l'action sans douleur.",
            "Transformer un grand travail en petits objectifs concrets et vérifiables.",
            "Entretenir une routine régulière sans se comparer négativement aux autres."
        ),
        chapterSummary = "On sort de la paresse non pas par de grands discours, mais en comprenant pourquoi on bloque, en s'engageant sur seulement 5 minutes d'une petite tâche très simple et en célébrant chaque petit progrès accompli chaque jour.",
        keyPoints = listOf(
            "L'action crée la motivation bien plus souvent que la motivation ne crée l'action.",
            "Une tâche floue (« réviser la physique ») bloque ; une micro-tâche (« faire 2 exercices ») débloque.",
            "Compare ton niveau d'aujourd'hui à celui d'hier, pas à celui du voisin."
        ),
        steps = listOf(
            RichAstuceStep(
                title = "Identifier la vraie cause du blocage",
                description = "Quand tu repousses un devoir, demande-toi honnêtement : « Est-ce que je manque de sommeil ? Est-ce que je ne comprends pas l'énoncé ? Ou est-ce que la tâche me semble trop énorme ? » Nommer le vrai obstacle permet de le traiter (demander une aide, dormir plus tôt ou découper l'exercice)."
            ),
            RichAstuceStep(
                title = "Appliquer la règle des 5 minutes pour démarrer",
                description = "Dis-toi simplement : « Je m'assois et je travaille sur ce cahier pendant seulement 5 minutes. Si après 5 minutes c'est vraiment trop dur, j'aurai le droit de m'arrêter ou de changer de tâche. » Une fois le cahier ouvert et la première question commencée, l'élan est pris 9 fois sur 10 !",
                imageUri = "diagram://five_min_rule_steps",
                imageCaption = "Découper la montagne en micro-étapes de 5 minutes déclenche l'action puis la motivation."
            ),
            RichAstuceStep(
                title = "Fixer des objectifs réalistes et mesurables",
                description = "Au lieu d'écrire « finir tout le programme ce soir », note trois objectifs réalistes : 1) Relire 2 pages de géographie, 2) Résoudre l'exercice n° 4, 3) Réviser 10 mots d'anglais. Chaque petite case cochée libère de la fierté et de l'énergie."
            ),
            RichAstuceStep(
                title = "Fêter chaque progrès au lieu de se comparer aux autres",
                description = "Passer de 8/20 à 11/20 en mathématiques est une énorme victoire personnelle même si quelqu'un d'autre a 17/20. Félicite-toi de tes efforts réguliers : la comparaison constante tue la confiance et décourage l'effort."
            ),
            RichAstuceStep(
                title = "S'appuyer sur une routine régulière plutôt que sur l'humeur",
                description = "Choisis une heure fixe presque chaque jour (par exemple 17 h 30 après les tâches et le repos) pour t'asseoir au bureau. Quand une action devient une habitude automatique, le cerveau n'a plus besoin de négocier avec la paresse."
            )
        ),
        mistakesToAvoid = listOf(
            "Attendre d'être « d'humeur parfaite » pour ouvrir ses cahiers.",
            "Se fixer un programme irréalisable de 5 heures d'étude dès le premier jour, puis tout abandonner.",
            "Se traiter de « nul » après un échec au lieu d'ajuster sa méthode."
        ),
        conclusion = "Les meilleurs résultats scolaires viennent rarement de coups d'éclat isolés, mais de petites victoires répétées jour après jour. Fais le tout premier petit pas aujourd'hui.",
        keyTakeaway = "Ne cherche pas à tout finir d'un coup : commence simplement la première petite tâche pendant 5 minutes."
    )
)
