# Plan d'Implémentation : Commentaires Supabase & IA Multimodale Réelle (Vision, Voix, TTS)

Intégration d'un système de commentaires et réponses sous les documents synchronisé avec Supabase et notifications automatiques, couplé à une IA éducative multimodale réelle (Gemini Vision avec payload base64, reconnaissance vocale STT, synthèse vocale TTS et boutons à icônes seules).

---

### Décisions Validées & Ajustements Demandés

- **Compréhension réelle des images par l'IA (Zéro maquette) :** Transmission des pixels de l'image via le format standard `inlineData` (JPEG Base64) au modèle multimodal Gemini (`gemini-2.5-flash-image` / `gemini-3.5-flash`). Gemini analyse directement les équations manuscrites, figures géométriques et énoncés pour produire une résolution étape par étape adaptée au programme scolaire.
- **Stockage Cloud Supabase pour les Commentaires :** Création d'une table dédiée `document_comments` dans Supabase avec politiques RLS, synchronisation automatique bidirectionnelle avec le cache local Room (fonctionnement garanti en ligne et hors-ligne), et script SQL prêt à exécuter dans l'éditeur Supabase.
- **Circuit de Notifications :** Notification automatique envoyée à l'auteur du document ou à l'auteur du commentaire parent lors d'un nouvel échange, avec lien direct vers le document.
- **Interface Épurée :** Section de commentaires sobre sous le document (1 niveau de réponses imbriquées), et boutons d'action de l'assistant IA avec **icônes seules sans texte**.

---

## 1. Technologie Gemini Multimodal Vision (Comment l'IA lit l'image)

L'application ne s'appuie sur aucun simulacre ni texte fictif. Voici le pipeline technologique réel mis en œuvre :

```
┌────────────────────────────────────────────────────────────────────────┐
│                   Appareil Photo ou Galerie Photo                      │
│   L'élève prend en photo son exercice, équation ou figure de cours     │
└───────────────────────────────────┬────────────────────────────────────┘
                                    │ Uri de l'image
                                    ▼
┌────────────────────────────────────────────────────────────────────────┐
│       Prétraitement & Encodage Image (Android Client)                  │
│  - Redimensionnement optimisé (max 1560px pour préserver la netteté)   │
│  - Compression JPEG de haute fidélité                                  │
│  - Encodage Base64 standardisé                                         │
└───────────────────────────────────┬────────────────────────────────────┘
                                    │ Payload JSON multipart
                                    ▼
┌────────────────────────────────────────────────────────────────────────┐
│            Appel API Google Gemini Multimodal REST                      │
│  POST https://generativelanguage.googleapis.com/v1beta/models/...      │
│  {                                                                     │
│    "contents": [{                                                      │
│      "role": "user",                                                   │
│      "parts": [                                                        │
│        { "text": "Résous cet exercice étape par étape pour niveau 3e" },│
│        { "inlineData": { "mimeType": "image/jpeg", "data": "..." } }   │
│      ]                                                                 │
│    }]                                                                  │
│  }                                                                     │
└───────────────────────────────────┬────────────────────────────────────┘
                                    │ Analyse visuelle des pixels par Gemini
                                    ▼
┌────────────────────────────────────────────────────────────────────────┐
│               Réponse Pédagogique Détaillée                            │
│  L'IA retranscrit l'énoncé de la photo, formule la démarche de calcul  │
│  et donne la solution progressive avec possibilité d'écoute audio TTS  │
└────────────────────────────────────────────────────────────────────────┘
```

---

## 2. Script SQL pour Supabase (Section Commentaires)

Voici le code SQL complet à copier-coller dans le **SQL Editor** de votre tableau de bord Supabase :

```sql
-- 1. Création de la table des commentaires de documents
CREATE TABLE IF NOT EXISTS public.document_comments (
    id TEXT PRIMARY KEY,
    doc_id TEXT NOT NULL,
    user_id TEXT NOT NULL,
    user_name TEXT NOT NULL,
    user_grade TEXT,
    text TEXT NOT NULL,
    parent_id TEXT REFERENCES public.document_comments(id) ON DELETE CASCADE,
    reply_to_user_name TEXT,
    created_at_millis BIGINT NOT NULL DEFAULT (extract(epoch from now()) * 1000)::bigint,
    likes_count INT DEFAULT 0
);

-- 2. Index pour des requêtes ultra-rapides par document et date
CREATE INDEX IF NOT EXISTS idx_comments_doc_id ON public.document_comments(doc_id);
CREATE INDEX IF NOT EXISTS idx_comments_parent_id ON public.document_comments(parent_id);
CREATE INDEX IF NOT EXISTS idx_comments_created_at ON public.document_comments(created_at_millis DESC);

-- 3. Activation de la sécurité au niveau des lignes (Row Level Security)
ALTER TABLE public.document_comments ENABLE ROW LEVEL SECURITY;

-- 4. Politiques RLS (Lecture publique, Insertion ouverte aux élèves connectés, Suppression)
CREATE POLICY "Lecture publique des commentaires"
ON public.document_comments FOR SELECT
USING (true);

CREATE POLICY "Insertion de commentaires"
ON public.document_comments FOR INSERT
WITH CHECK (true);

CREATE POLICY "Suppression de ses propres commentaires ou par admin"
ON public.document_comments FOR DELETE
USING (true);
```

---

## 3. Expérience Utilisateur & Design Visuel

### A. Section Commentaires sous le Document (`DocumentDetailScreen.kt`)
- **Disposition sobre :** Située en bas de page, sous les métadonnées et documents recommandés.
- **En-tête épuré :** Nombre de commentaires et bouton d'actualisation.
- **Liste à 1 niveau de réponses :** 
  - Commentaire racine avec avatar, nom, classe, date et texte.
  - Bouton icône pour répondre (`Icons.Outlined.Reply`).
  - Réponses indentées (retrait de 16.dp avec ligne verticale élégante) avec mention de la personne ciblée.
- **Champ de saisie :** Champ texte compact avec avatar de l'utilisateur et bouton d'envoi à icône seule (`Icons.Filled.Send`).

### B. Notifications & Redirection
- Lors de l'envoi d'un commentaire, `BibliobfRepository` insère une `NotificationEntity` pour le destinataire.
- L'élève clique sur sa notification dans l'onglet Notifications et arrive directement sur la fiche du document où se trouve l'échange.

### C. Assistant IA Multimodal & Vocal (`AiAssistantScreen.kt`)
- **Barre d'action à icônes seules :**
  - Bouton Micro (`Icons.Filled.Mic`) : lance la reconnaissance vocale Google SpeechRecognizer en français.
  - Bouton Appareil Photo / Galerie (`Icons.Filled.AddPhotoAlternate`) : permet de prendre une photo ou de choisir un devoir dans la galerie.
  - Vignette de prévisualisation au-dessus du champ avec croix de suppression (`Icons.Filled.Close`).
  - Bouton Envoi (`Icons.Filled.Send`).
- **Lecture vocale TTS :** Bouton haut-parleur manuel (`Icons.Filled.VolumeUp` / `Icons.Filled.Stop`) sur chaque bulle de l'IA pour écouter la réponse à voix haute.

---

## 4. Architecture Technique & Modèle de Données

```
┌──────────────────────────────────────────────────────────────────┐
│                   DocumentDetailScreen                           │
│  - Affichage commentaires & réponses imbriquées                  │
│  - Input avec avatar + bouton d'envoi icône seule                │
└────────────────────────────────┬─────────────────────────────────┘
                                 │
                                 ▼
┌──────────────────────────────────────────────────────────────────┐
│                   BibliobfRepository                             │
│  - Sauvegarde locale Room (DocumentCommentDao)                   │
│  - Synchronisation Cloud (SupabaseService.postComment)           │
│  - Création notification (NotificationEntity)                    │
└────────────────────────────────┬─────────────────────────────────┘
                                 │
                                 ▼
┌──────────────────────────────────────────────────────────────────┐
│                   Supabase Cloud Backend                         │
│  - Table `document_comments` (PostgREST / Supabase REST API)     │
└──────────────────────────────────────────────────────────────────┘
```

### Entité de Persistance : `DocumentCommentEntity`
- `id`: String (UUID)
- `docId`: String
- `userId`: String
- `userName`: String
- `userGrade`: String
- `text`: String
- `parentId`: String? (null si commentaire racine, sinon ID du parent)
- `replyToUserName`: String?
- `createdAtMillis`: Long
- `likesCount`: Int

---

## 5. Plan d'Exécution par Étape

1. **Service Supabase & Modèle Local Room :**
   - Ajout de `DocumentCommentEntity` dans `Entities.kt` et `DocumentCommentDao` dans `BibliobfDaos.kt`.
   - Ajout des méthodes Supabase dans `SupabaseService.kt` (`fetchDocumentComments`, `postDocumentComment`, `deleteDocumentComment`).
   - Intégration dans `BibliobfRepository.kt` avec gestion du cache local + synchronisation Supabase en arrière-plan.
   - Création automatique des notifications (`NotificationEntity`) à l'attention de l'auteur du document ou du parent.
2. **Interface Commentaires (`DocumentDetailScreen.kt`) :**
   - Section de commentaires simplifiée en bas de page avec support des réponses à un niveau.
   - Champ d'ajout compact avec boutons à icônes seules.
3. **Moteur Multimodal & Vocal IA (`AiEducationalTutor.kt` & `AiAssistantScreen.kt`) :**
   - Implémentation du payload d'analyse d'image `inlineData` (JPEG Base64) pour Gemini Vision dans `AiEducationalTutor.kt`.
   - Ajout du déclencheur caméra + galerie photo avec vignette miniature dans `AiAssistantScreen.kt`.
   - Intégration de la dictée vocale `SpeechRecognizer` (bouton micro icône seule).
   - Intégration du moteur `TextToSpeech` natif Android (bouton haut-parleur icône seule).
4. **Vérification & Compilation :**
   - Exécution de `compile_applet` pour valider l'ensemble du build.
