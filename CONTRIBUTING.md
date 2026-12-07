# Contributing to MHRBoard

Thank you for your interest in contributing to **MHRBoard** (`Yamilmhr/keyboard`)!

---

## Getting Started

1. Clone the repository:
   ```bash
   git clone https://github.com/Yamilmhr/keyboard.git
   cd keyboard
   ```
2. Open the project in **Android Studio** (or build via CLI with **JDK 17**):
   ```bash
   ./gradlew :app:assembleDebugNoMinify :translator-plugin:assembleDebug
   ```
3. Verify XML resources and Kotlin/Java builds pass cleanly before opening a Pull Request.

---

## Project Architecture

### Core Keyboard (`:app`)
* **Layouts & Key Parsing:** Stored in `app/src/main/assets/layouts`, parsed by `KeyboardParser` and `TextKeyData`.
* **Touch & Gesture Handling:** `PointerTracker`
* **Input Pipeline:** `PointerTracker` → `KeyboardActionListenerImpl` → `LatinIME` → `InputLogic`
* **Suggestions & Dictionaries:** `DictionaryFacilitatorImpl` → `Suggest` → `InputLogic` → `SuggestionStripView`
* **Editor Communication:** `RichInputConnection` (plus `RichInputConnectionTextHelper` for AI selection/sentence snapshots and replacements)
* **Theme & Defaults:** `KeyboardTheme`, `ColorType`, `SettingsValues`, `Settings`, and `Defaults.kt`

### AI & Offline Translator Integration
* **Session & Panel State:**
  * `helium314.keyboard.latin.ai.AiSessionManager` — coordinates toolbar triggers, panel callbacks, and in-panel prompt key capture.
  * `helium314.keyboard.latin.ai.ui.AiInlinePanelController` — manages loading/preview/error `StateFlow`, offline-first translation routing, and Incognito checks.
  * `helium314.keyboard.latin.ai.ui.AiInlinePanelView` + `res/layout/ai_inline_panel.xml` — theme-aware collapsible inline UI.
  * `helium314.keyboard.latin.ai.ui.WordDiffFormatter` — LCS word-level diff rendering for Grammar mode.
* **Networking & Encrypted Storage:**
  * `helium314.keyboard.latin.ai.network.AiTextClient` — direct HTTP client for Gemini, Groq, and OpenAI-compatible/Ollama endpoints.
  * `helium314.keyboard.latin.ai.security.ByokKeyStore` — `EncryptedSharedPreferences` storage backed by Android `MasterKey`.
* **Offline Translator Plugin (`:translator-plugin`):**
  * `helium314.keyboard.latin.ai.translate.PluginLocalTranslationEngine` — binds via `Messenger` IPC to `org.heliboard.plugin.translator.LocalTranslateService`.
  * `translator-plugin/.../MainActivity.kt` & `LocalTranslateService.kt` — standalone ML Kit model manager and offline translation service.
* **Settings & MHRBoard Hub UI:**
  * `helium314.keyboard.settings.screens.AiSettingsScreen.kt` — Jetpack Compose MHRBoard Hub dashboard & configuration screen.

---

## Contribution Guidelines

* **Focused Pull Requests:** Keep each PR scoped to a single feature, UI improvement, or bug fix so changes are easy to review and verify.
* **Protect Typing Latency:** Code in `InputLogic`, `Suggest`, `PointerTracker`, and `RichInputConnection` runs on every keystroke — avoid blocking work on the main thread and test carefully across apps.
* **Respect Privacy & Incognito Mode:** Never add analytics, crash trackers, or third-party proxy backends. All cloud AI features must remain opt-in (BYOK) and strictly respect `Settings.getValues().mIncognitoModeEnabled`.
* **Use Keyboard Theme Tokens:** UI inside the keyboard view should derive colors dynamically from `Settings.getValues().mColors` (`ColorType`) rather than hardcoded light/dark colors.
* **Keep the Main Keyboard Lean:** Heavy ML models or large binary dependencies belong in separate optional plugin modules (like `:translator-plugin`), not inside `:app`.
* **License Compatibility:** All contributions must be compatible with **GNU General Public License v3.0**. If reusing external code, cite the source and confirm license compatibility.
* **Clear Descriptions:** Explain *what* changed, *why* it is needed, and *how* it was tested (device/Android version or CI build).

---

## Layouts & Dictionaries

* **Keyboard Layouts:** See [layouts.md](layouts.md) for layout syntax, popup keys, and adding new language layouts.
* **Dictionaries:** Wordlists and compiled `.dict` resources are maintained externally in [Helium314/aosp-dictionaries](https://codeberg.org/Helium314/aosp-dictionaries).
* **Emoji Keys:** See [tools/make-emoji-keys/README.md](tools/make-emoji-keys/README.md).
