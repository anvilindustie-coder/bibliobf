# GUIDE D'IMPORTATION DE CONTENUS - BIBLIOBF
## Instructions pour la génération par IA & Modèles JSON

Ce document regroupe toutes les instructions et les formats JSON exacts requis pour générer du contenu (Astuces, Flashcards, Quiz) pour l'application **BiblioBF**.

---

### INSTRUCTIONS POUR L'INTELLIGENCE ARTIFICIELLE (PROMPT)

Copiez le texte ci-dessous et donnez-le à n'importe quelle IA (ChatGPT, Gemini, Claude) pour lui demander de générer du contenu compatible :

> "Tu es un expert pédagogique. Génère du contenu pour l'application éducative BiblioBF. Respecte STRICTEMENT le format JSON demandé ci-dessous sans ajouter de texte autour du JSON."

---

### 1. FORMAT JSON POUR LES FLASHCARDS

Utilisez ce modèle pour créer un paquet (Deck) de cartes de mémorisation.

```json
{
  "title": "Vocabulaire et Rédaction en Français",
  "gradeLevel": "BEPC (3ème)",
  "subject": "Français",
  "cards": [
    {
      "question": "Qu'est-ce qu'une métaphore ?",
      "answer": "Une figure de style qui compare deux éléments sans outil de comparaison (ex: 'Cet homme est un lion')."
    },
    {
      "question": "Quelle est la différence entre une comparaison et une métaphore ?",
      "answer": "La comparaison utilise un mot outil (comme, tel que, pareil à), alors que la métaphore l'omet."
    },
    {
      "question": "Qu'est-ce qu'un oxymore ?",
      "answer": "L'association de deux mots de sens opposés dans un même groupe de mots (ex: 'Une obscure clarté')."
    }
  ]
}
```

---

### 2. FORMAT JSON POUR LES QUIZ

Utilisez ce modèle pour créer un Quiz interactif avec choix multiples (QCM).
- `correctOptionIndex` : 0 = Option A, 1 = Option B, 2 = Option C, 3 = Option D.

```json
{
  "title": "Quiz - Physique-Chimie : Les Solutions Acides et Basiques",
  "gradeLevel": "3ème",
  "subject": "Physique-Chimie",
  "questions": [
    {
      "questionText": "Quelle est la valeur du pH d'une solution neutre à 25°C ?",
      "optionA": "pH = 0",
      "optionB": "pH = 7",
      "optionC": "pH = 14",
      "optionD": "pH = 5",
      "correctOptionIndex": 1,
      "explanation": "Une solution est neutre lorsque son pH est égal à 7."
    },
    {
      "questionText": "Quel produit utilise-t-on couramment pour mesurer le pH d'une solution ?",
      "optionA": "Le papier pH ou un pH-mètre",
      "optionB": "Un thermomètre",
      "optionC": "Une éprouvette graduée",
      "optionD": "Un densimètre",
      "correctOptionIndex": 0,
      "explanation": "Le papier pH et le pH-mètre permettent d'évaluer l'acidité ou la basicité d'une solution."
    },
    {
      "questionText": "Que se passe-t-il lorsque l'on dilue un acide avec de l'eau ?",
      "optionA": "Le pH diminue",
      "optionB": "Le pH augmente et se rapproche de 7",
      "optionC": "Le pH reste identique",
      "optionD": "La solution devient explosive",
      "correctOptionIndex": 1,
      "explanation": "En ajoutant de l'eau à un acide, on diminue sa concentration en ions H+, donc le pH augmente vers 7."
    }
  ]
}
```

---

### 3. FORMAT JSON POUR LES ASTUCES & MÉTHODES D'ÉTUDE

Utilisez ce modèle pour créer une fiche d'astuces illustrée.

```json
{
  "title": "5 astuces efficaces pour mieux mémoriser ses leçons",
  "subtitle": "Techniques basées sur la psychologie cognitive",
  "category": "Mémoire",
  "gradeLevel": "Tous",
  "readingTimeMinutes": 4,
  "difficultyLevel": "Facile",
  "thumbnailUri": "https://images.unsplash.com/photo-1434030216411-0b793f4b4173?w=500",
  "contentSummary": "Découvre comment ancrer durablement tes cours dans ta mémoire à long terme.",
  "keyPoints": [
    "Utilise la répétition espacée (J+1, J+3, J+7).",
    "Explique la leçon à quelqu'un d'autre avec tes propres mots.",
    "Privilégie les sessions de travail courtes et régulières."
  ],
  "steps": [
    {
      "stepNumber": 1,
      "title": "La méthode Pomodoro",
      "description": "Travaille pendant 25 minutes sans aucune distraction, puis prends 5 minutes de pause."
    },
    {
      "stepNumber": 2,
      "title": "La reformulation active",
      "description": "Après avoir lu un paragraphe, ferme le livre et réécris l'idée principale de mémoire."
    },
    {
      "stepNumber": 3,
      "title": "Création de fiches synthétiques",
      "description": "Résume tes leçons sous forme de schémas, mots-clés ou cartes mentales (Mind Maps)."
    }
  ],
  "bonusTip": "Dors suffisamment ! Le sommeil est la phase essentielle pendant laquelle le cerveau consolide les révisions de la journée."
}
```

---

### 4. SCRIPT SQL SUPABASE (POUR CRÉER LES TABLES EN BASE DE DONNÉES)

Si vous utilisez Supabase, exécutez ce script dans l'éditeur SQL :

```sql
-- Table des Astuces
CREATE TABLE IF NOT EXISTS public.astuces (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  title TEXT NOT NULL,
  subtitle TEXT DEFAULT '',
  category TEXT DEFAULT 'Révision',
  grade_level TEXT DEFAULT 'Tous',
  reading_time_minutes INT DEFAULT 3,
  difficulty_level TEXT DEFAULT 'Facile',
  thumbnail_uri TEXT,
  pdf_uri TEXT,
  content_summary TEXT DEFAULT '',
  key_points_json JSONB DEFAULT '[]'::jsonb,
  steps_json JSONB DEFAULT '[]'::jsonb,
  bonus_tip TEXT DEFAULT '',
  created_at TIMESTAMPTZ DEFAULT now()
);

-- Table des Decks de Flashcards
CREATE TABLE IF NOT EXISTS public.flashcard_decks (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  source_id TEXT,
  title TEXT NOT NULL,
  grade_level TEXT NOT NULL,
  subject TEXT NOT NULL,
  card_count INT DEFAULT 0,
  created_at TIMESTAMPTZ DEFAULT now()
);

-- Table des Cartes de Flashcards
CREATE TABLE IF NOT EXISTS public.flashcard_items (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  deck_id UUID REFERENCES public.flashcard_decks(id) ON DELETE CASCADE,
  question TEXT NOT NULL,
  answer TEXT NOT NULL,
  created_at TIMESTAMPTZ DEFAULT now()
);

-- Table des Quiz
CREATE TABLE IF NOT EXISTS public.quizzes (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  source_id TEXT,
  title TEXT NOT NULL,
  grade_level TEXT NOT NULL,
  subject TEXT NOT NULL,
  total_questions INT DEFAULT 0,
  created_at TIMESTAMPTZ DEFAULT now()
);

-- Table des Questions de Quiz
CREATE TABLE IF NOT EXISTS public.quiz_questions (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  quiz_id UUID REFERENCES public.quizzes(id) ON DELETE CASCADE,
  question_text TEXT NOT NULL,
  option_a TEXT NOT NULL,
  option_b TEXT NOT NULL,
  option_c TEXT NOT NULL,
  option_d TEXT NOT NULL,
  correct_option_index INT NOT NULL DEFAULT 0,
  explanation TEXT DEFAULT ''
);
```
