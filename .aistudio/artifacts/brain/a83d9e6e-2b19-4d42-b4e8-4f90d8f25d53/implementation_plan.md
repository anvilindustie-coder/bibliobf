# Plan d'Implémentation : Suggestions 2x2, Requête de Documents & Administration

Refonte complète des suggestions d'accueil en grille 2 colonnes avec filtrage affinitaire, suppression de la carte de révision phare, système de requête pour documents introuvables dans la recherche et tableau de bord administrateur sécurisé avec alertes dédiées et statistiques des requêtes.

---

### Décisions Validées avec l'Utilisateur

- **Libellé du bouton de document introuvable :** « Demander ce document ».
- **Message de confirmation au clic :** « Le document demandé sera disponible bientôt. » (message sobre, élégant et rassurant).
- **Alerte Administrateur :** Notification dédiée et badge d'alerte exclusifs dans l'espace admin (strictement invisibles pour les élèves normaux).
- **Disposition des suggestions :** Grille à 2 colonnes avec cartes compactes élégantes pour maximiser le contenu visible sans encombrer la vue.
- **Section phare :** Suppression intégrale du bloc « SUGGESTION PHARE RÉVISION » (*twain le capitaine tempete*).

---

## 1. Vue d'Ensemble & Concept

Cette mise à jour élève la pertinence pédagogique de BiblioBF à deux niveaux majeurs :
1. **Accueil et Découverte Affinitaire :** Retrait de la section phare encombrante au profit d'une grille à 2 colonnes. Le moteur d'affinité ne propose plus aveuglément tous les romans, mais analyse le profil réel (matières d'intérêt, classe, série, historique de recherche et lectures effectives).
2. **Circuit Fermé de Demande de Documents :** Lorsqu'un document recherché n'existe pas encore dans la bibliothèque, l'élève peut déclencher une demande en un clic. L'administrateur est alerté confidentiellement dans son tableau de bord, visualise les titres demandés et le Top des recherches récurrentes pour prioriser les ajouts.

---

## 2. Expérience Utilisateur & Design Visuel

### A. Accueil Épuré & Grille de Suggestions 2x2
- **Suppression du bloc phare :** La carte volumineuse avec bouton vert « Consulter et réviser ce document » est retirée pour libérer l'espace visuel dès l'arrivée.
- **Grille 2 par 2 :** Présentation sous forme de cartes compactes à deux colonnes (`GridCells.Fixed(2)` ou paires coordonnées). Chaque carte affiche la couverture stylisée, le titre, la matière, la classe et l'action de consultation.
- **Filtrage affinitaire :** 
  - Élimination des romans hors de propos pour les élèves non intéressés par la littérature.
  - Priorisation des documents correspondant aux matières favorites déclarées et aux thèmes déjà consultés ou recherchés.

### B. Recherche & Demande de Document Introuvable
- Quand l'élève tape une recherche sans résultat :
  - Un conteneur d'état vide attrayant apparaît avec le texte saisi.
  - Un bouton proéminent **« Demander ce document »**.
  - Au clic : apparition d'un message snackbar / toast discret et convivial :
    > *« Le document demandé sera disponible bientôt. »*
  - Le bouton passe à l'état « Demande envoyée » avec confirmation visuelle pour éviter les doublons accidentels.

### C. Espace Administrateur Sécurisé
- **Section « Demandes de documents » :**
  - Badge avec le nombre de demandes en attente.
  - Liste chronologique : Titre exact recherché, date de la requête, nom/classe de l'élève.
  - Bouton d'action pour marquer comme « Disponible » ou ajouter directement le document.
- **Top des recherches et demandes :**
  - Classement statistique des 5 documents ou sujets les plus fréquemment demandés par les élèves.
- **Notification exclusive Admin :** L'alerte est réservée au compte administrateur identifié, préservant la stricte confidentialité des données.

---

## 3. Décisions Clés & Architecture Technique

```
┌────────────────────────────────────────────────────────┐
│               Interface Élève (SearchScreen)           │
│   Recherche sans résultat -> Bouton "Demander ce doc"   │
└──────────────────────────┬─────────────────────────────┘
                           │ Enregistrement requête
                           ▼
┌────────────────────────────────────────────────────────┐
│             BibliobfRepository & Local Room            │
│       DocumentRequestEntity (query, userId, date)      │
└──────────────────────────┬─────────────────────────────┘
                           │ Alerte confidentielle
                           ▼
┌────────────────────────────────────────────────────────┐
│           Espace Administrateur (AdminDashboard)       │
│  - Badge d'alerte et notifications exclusives admin    │
│  - Liste détaillée des demandes (titre, élève, date)   │
│  - Top des documents les plus recherchés               │
└────────────────────────────────────────────────────────┘
```

### Entité de Persistance : `DocumentRequestEntity`
- `id`: String (UUID)
- `queryTitle`: String (terme ou titre recherché par l'élève)
- `studentId`: String
- `studentName`: String
- `studentGrade`: String
- `requestedAt`: Long (timestamp)
- `status`: String ("PENDING", "FULFILLED")

### Requêtes et Statistiques dans `DocumentRequestDao`
- Insertion de la demande d'un élève.
- Flux en temps réel des requêtes pour le dashboard admin.
- Agrégation SQL des termes les plus recherchés (`COUNT(*) GROUP BY queryTitle ORDER BY count DESC LIMIT 5`).

---

## 4. Plan d'Exécution par Étape

1. **Modèle de données & DAO :**
   - Création de `DocumentRequestEntity` et intégration dans `BibliobfDatabase`.
   - Ajout des méthodes dans `BibliobfRepository` (`requestMissingDocument`, `getDocumentRequestsFlow`, `getTopRequestedQueries`).
2. **Accueil (`HomeScreen.kt`) :**
   - Suppression du bloc `FeaturedSuggestionCard` / « SUGGESTION PHARE RÉVISION ».
   - Implémentation de la grille 2 colonnes (`GridCells.Fixed(2)`) pour les suggestions personnalisées.
   - Algorithme de tri affinitaire (pondération par historique de consultation, niveau et séries).
3. **Recherche (`SearchScreen.kt`) :**
   - Ajout du bouton « Demander ce document » sur l'état vide.
   - Déclenchement de la confirmation « Le document demandé sera disponible bientôt. ».
4. **Dashboard Admin (`AdminDashboardScreen.kt`) :**
   - Ajout de la section des requêtes reçues avec badge et liste chronologique.
   - Ajout du Top 5 des documents les plus demandés.
   - Système de notification confidentielle réservé au rôle administrateur.
5. **Compilation & Vérification :**
   - Exécution de `compile_applet` et vérification sans erreur.
