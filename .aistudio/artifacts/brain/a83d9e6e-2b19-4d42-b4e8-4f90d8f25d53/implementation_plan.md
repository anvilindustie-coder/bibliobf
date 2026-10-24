# AI Chat Interface Redesign & Speech-to-Text Enhancement

Modernizing the AI Assistant experience in BiblioBF with a floating glassmorphism input bar, waveform audio recording for Speech-to-Text (STT), inline image attachment previews with tap-to-expand, contextual conversation suggestions, and lightweight animated modals.

## Confirmed User Preferences & Decisions

> [!IMPORTANT]
> - **Saisie vocale / STT**: Bouton vocal interactif avec animation d'onde sonore et retranscription automatique en direct dans le champ de texte.
> - **Design de la barre de saisie**: Barre flottante moderne style verre (Glassmorphism) avec coins très arrondis, ombre portée douce et micro-animations.
> - **Affichage des images**: Aperçu propre et arrondi directement dans les bulles de message de la conversation, avec ouverture en grand écran (Light-box / Modal) au clic.
> - **Suggestions dynamiques**: Suggestions d'introduction au début de la conversation, puis suggestions contextuelles personnalisées liées au sujet après le premier message pour relancer la discussion.

---

## 1. Overview & Core Concept

This update elevates the AI Assistant (`AiChatScreen`) into a sleek, conversational tool tailored for Burkinabè students. Key improvements include:
1. **Floating Glass Input Bar**: Modern input bar elevated above screen content with a microphone toggle that switches into an animated waveform recording state.
2. **Speech-to-Text (STT)**: Built-in speech recognition using Android's native `SpeechRecognizer` API, showing real-time waveform pulses and populating transcribed text into the message field for review/editing before sending.
3. **Rich Multimodal Images**: Clean rounded image thumbnails rendered inside user message bubbles, with smooth fullscreen preview on tap.
4. **Contextual Discussion Prompts**: Smart follow-up question chips generated based on the conversation topic (e.g. asking for explanations, exercises, or exam tips on the current subject).
5. **Lightweight Modal Sheets**: Animated bottom sheet for image selection (Camera vs Gallery) with smooth entry/exit transitions.

---

## 2. User Experience & Visual Design

### Visual Identity & Glassmorphism Theme
- **Input Bar**: `FloatingSurface` with `Blur` / `Glass` backdrop (`Color(0xCC1E293B)` in dark mode, `Color(0xDDFFFFFF)` in light mode), subtle 1.dp border (`ElectricBlueGlow.copy(0.3f)`), and rounded corners (`28.dp`).
- **Waveform Animation**: Pulsing multi-bar audio equalizer during active voice recording, driven by Compose `InfiniteTransition` and audio volume levels.
- **Image Bubble**: 12.dp rounded corners with subtle glass border, loading indicator, and tap-to-expand overlay.
- **Suggestion Chips**: FlowRow / LazyRow of compact pill buttons (`20.dp` rounded) with subtle icon prefixes (`Lightbulb`, `HelpOutline`, `Sparkles`).

```
┌─────────────────────────────────────────────────────────────┐
│ ◄  BiblioBF IA — Assistant Éducatif                     ⋮  │
├─────────────────────────────────────────────────────────────┤
│  [IA] Bonjour ! Comment puis-je t'aider aujourd'hui ?       │
│                                                             │
│  [Élève] Explique-moi le théorème de Pythagore en 3e      │
│          ┌───────────────────────────┐                      │
│          │ [📷 Image du devoir .jpg] │                      │
│          └───────────────────────────┘                      │
│                                                             │
│  [IA] En 3e, le théorème de Pythagore énonce que dans un    │
│       triangle rectangle, h² = a² + b²...                   │
│                                                             │
│  Suggestions contextuelles :                                │
│  [💡 Donner un exemple] [📝 Faire un exercice] [🎓 Sujet BEPC]│
│                                                             │
│ ┌─────────────────────────────────────────────────────────┐ │
│ │ 📎  | Tapez votre message ici...     | 🎙️  [  Envoyer  ] │ │
│ └─────────────────────────────────────────────────────────┘ │
└─────────────────────────────────────────────────────────────┘
```

---

## 3. Key Product Decisions & Implementation Strategy

1. **Native Android SpeechRecognizer for STT**:
   - Uses `android.speech.SpeechRecognizer` with `RecognitionListener` for real-time speech transcription into the text field.
   - Includes fallback for typing if voice input is unavailable.

2. **Compose Image Modal (Lightbox)**:
   - Clicking an image in a chat message opens a fullscreen `Dialog` with zoomable/pinchable image viewer and close button.

3. **Dynamic Contextual Suggestions**:
   - Contextual suggestion engine analyzes the last AI message topic (e.g. Maths, Histoire, BEPC, BAC, Français) to offer 3 concise relevant follow-up prompts.

4. **Floating Bar & Animation Polish**:
   - `Scaffold` padding adjusted so the chat list scrolls smoothly behind the floating bar.
   - `AnimatedVisibility` for photo attachment sheet, recording bar, and contextual chips.

---

## 4. Technical Architecture & System Diagram

```
┌──────────────────────────────────────────────────────────────┐
│                        AiChatScreen                          │
│                                                              │
│  ┌────────────────────────────────────────────────────────┐  │
│  │                    LazyColumn Messages                 │  │
│  │  - UserBubble (Text + Rounded Image Thumbnail)         │  │
│  │  - AiBubble (Formatted Text + Markdown/Latex)          │  │
│  │  - ContextualSuggestionRow (Follow-up chips)           │  │
│  └────────────────────────────────────────────────────────┘  │
│                                                              │
│  ┌────────────────────────────────────────────────────────┐  │
│  │               Floating Glass Input Container           │  │
│  │  [📎 Attach Image] [Text Input / Waveform] [🎙️ Mic] [🚀]│  │
│  └────────────────────────────────────────────────────────┘  │
└──────────────────────────────┬───────────────────────────────┘
                               │
                ┌──────────────┴──────────────┐
                ▼                             ▼
   ┌──────────────────────────┐  ┌──────────────────────────┐
   │ SpeechRecognitionManager │  │      GeminiApiService    │
   │ - Android SpeechListener │  │ - Multimodal REST API    │
   │ - Real-time Waveform State│ │ - Base64 Image Support   │
   └──────────────────────────┘  └──────────────────────────┘
```

### Key Components to Modify/Add:
1. `AiChatScreen.kt`: Redesign layout, floating glass bar, waveform recording toggle, dynamic suggestion chips, and image lightbox.
2. `SpeechRecognitionManager.kt`: Helper class managing Android `SpeechRecognizer` and RMS volume stream.
3. `ImageAttachmentSheet.kt`: Minimalist, animated bottom sheet for camera/gallery image picker.
4. `AiChatViewModel.kt`: Updated with contextual follow-up generator based on current discussion domain.
