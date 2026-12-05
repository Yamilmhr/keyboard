# HeliBoard AI

[![Build AI APKs](https://github.com/Yamilmhr/keyboard/actions/workflows/build-ai-apks.yml/badge.svg)](https://github.com/Yamilmhr/keyboard/actions/workflows/build-ai-apks.yml)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

**HeliBoard AI** is a privacy-focused, highly customizable open-source Android keyboard forked from [HeliBoard](https://github.com/HeliBorg/HeliBoard) (based on AOSP / OpenBoard).

It preserves HeliBoard's lightweight typing engine and deep layout customization while integrating an inline **CleverType-style AI toolbar**, an optional **100% offline companion translator plugin**, encrypted **Bring-Your-Own-Key (BYOK)** AI provider support, **ultra-fast Whisper voice dictation**, **dynamic text snippets & Solar Hijri support**, **1-tap autocorrect undo**, **curated designer themes with visual swatches**, and modernized **Material 3 / Material You** defaults.

---

## Table of Contents
- [Key Enhancements](#key-enhancements)
- [Core Keyboard Features](#core-keyboard-features)
- [Architecture](#architecture)
- [Installation & Setup](#installation--setup)
- [Privacy & Security](#privacy--security)
- [Building from Source](#building-from-source)
- [Contributing](#contributing)
- [License & Credits](#license--credits)

---

## Key Enhancements

* **Inline AI Toolbar & Live Streaming Panel:** Access **Scan**, **Translate**, **Grammar**, **Tone**, **AI Assist**, **Voice**, and **Snippets** directly from the keyboard toolbar with real-time SSE token streaming (`Connecting…` → `Generating…`).
* **Smart Screen Scan (Circle to AI, Android 10+):** Capture and resize any screen region—inside any app even when the keyboard is closed (via Floating Edge Bubble, Digital Assistant Home hold, or Quick Settings Tile)—to extract Persian/English text (OCR), translate, ask AI questions, or run Google Lens / AI Web Search.
* **Curated Modern Themes & Visual Palette Preview:** 9 beautifully balanced themes (Catppuccin Mocha, Catppuccin Latte, Tokyo Night, Nord, Dracula, Solarized Dark, Solarized Light, Soft Light, Soft Dark) with multi-dot palette swatch preview cards in the theme picker dialog.
* **Ultra-Fast Whisper Voice Dictation:** High-precision speech-to-text powered by Groq Whisper Large-v3-Turbo or local OpenAI-compatible endpoints with full Persian (فارسی) and multilingual voice dictation.
* **Smart Text Snippets & Solar Hijri Support:** Dynamic text expansion with custom shortcuts and automatic placeholder tags: `{date}`, `{time}`, `{shamsi}` (accurate Gregorian to Solar Hijri calendar converter), and `{clipboard}`.
* **One-Tap Autocorrect Undo Chip:** When auto-correct modifies a word, an unobtrusive `↩ Undo "<orig>"` chip appears in the suggestion strip, letting you revert to your exact keystrokes in 1 tap without backspacing.
* **Terminal & Code Editor Safe Mode:** Automatically suppresses auto-correct inside terminal emulators (Termux, ConnectBot, JuiceSSH, etc.) so shell commands (`ls`, `cd`, `grep`) are never mangled.
* **Precision Text Navigation D-Pad:** 100% width balanced editing pad with cursor navigation, word jumps, selection modifier (`shift`), start/end of page, copy/cut/paste, and undo/redo.
* **Word & Character Grammar Diff:** Preview corrections with red strikethrough deletions, bold green underlined additions, and edit counts — plus a one-tap `↩ Undo AI` strip chip.
* **Smart Selection Quick-Actions & Process Text:** Highlight text anywhere to reveal contextual strip pills (**Translate**, **Grammar**, **Formal**, **Explain**, **Copy**), or use HeliBoard AI right from Android's system text-selection menu (`ACTION_PROCESS_TEXT`).
* **Tone, Empty-Field Generation & Prompt Isolation:** Generate text even in empty fields, use *Clarify / Continue / Expand / Polite Reply / Explain / Bullets* presets, toggle automatic Markdown cleanup (`Plain ✓`), and keep untrusted editor text safely isolated inside `<INPUT_TEXT>`.
* **Offline-First Translator Plugin (`:translator-plugin`):** A separate companion APK (`org.heliboard.plugin.translator`) powered by on-device ML Kit models (Persian, English, German, Arabic, etc.) communicating over Android `Messenger` IPC — works completely offline once language packs are downloaded, with an optional fallback switch to Cloud AI.
* **Bring Your Own Key (BYOK):** Connect directly to **Gemini**, **Groq**, or local **Ollama / OpenAI-compatible** servers (`127.0.0.1` / `localhost`). Includes an in-app **Test** connection button inside **Settings → AI & Translation**.

---

## Core Keyboard Features

* Add custom dictionaries for suggestions and spell check ([aosp-dictionaries](https://codeberg.org/Helium314/aosp-dictionaries#dictionaries)).
* Customize keyboard themes (style, colors, dynamic Android 12+ colors, day/night switching, and background images).
* Inline and separate emoji search (with an emoji dictionary).
* Customizable main and special layouts (symbols, numbers, functional keys — see [layouts.md](layouts.md)).
* Multilingual typing and optional glide typing (via user-provided `swypelibs`).
* Clipboard history, one-handed mode, split keyboard, number pad, and settings/dictionary backup & restore.

---

## Architecture

This repository builds two independent Android APKs so the main keyboard remains fast and free of heavy ML binaries:

| Module | Application ID | Purpose |
| :--- | :--- | :--- |
| `:app` | `helium314.keyboard` | Core keyboard, inline AI panel (`latin/ai/`), encrypted BYOK keystore, Whisper voice, snippets, and Material 3 settings (`AiSettingsScreen.kt`). |
| `:translator-plugin` | `org.heliboard.plugin.translator` | Optional companion app hosting `LocalTranslateService` and ML Kit offline language-pack manager. |

---

## Installation & Setup

1. Download the latest build artifacts from [**GitHub Actions**](https://github.com/Yamilmhr/keyboard/actions/workflows/build-ai-apks.yml) (or Releases):
   * `HeliBoard-AI-debug.apk` — Main keyboard
   * `HeliBoard-Translator-Plugin-debug.apk` — Optional offline translator plugin
2. Install **HeliBoard AI** and enable it in Android system keyboard settings.
3. *(Optional — Offline Translation)* Install **HeliBoard Offline Translator**, open it once, and download your desired language packs (e.g., Persian + English).
4. *(Optional — Cloud / Local AI & Whisper Voice)* Open **Settings → AI & Translation**, choose **Gemini**, **Groq**, or **Ollama / Custom**, enter your API key / endpoint, tap **Test**, and tap **Save**.

---

## Privacy & Security

* **No Telemetry, No Backend:** This project ships with zero analytics, tracking SDKs, or intermediary servers. All cloud AI requests go directly from your device to your configured provider using your own key.
* **On-Device Encrypted Keys:** API keys are stored via Android Jetpack `EncryptedSharedPreferences` (`AES256_GCM` `MasterKey`).
* **Incognito Guard:** When keyboard Incognito mode is active, cloud AI calls are automatically blocked (local `127.0.0.1` / `localhost` Ollama endpoints remain allowed).
* **Scoped Cleartext Policy:** `network_security_config.xml` blocks cleartext HTTP globally and permits it strictly for `127.0.0.1` and `localhost` so local Ollama instances work safely.

---

## Building from Source

Requires **JDK 17** and an Android SDK environment.

```bash
git clone https://github.com/Yamilmhr/keyboard.git
cd keyboard
./gradlew :app:assembleDebugNoMinify :translator-plugin:assembleDebug
```

Generated APKs are placed under:
* `app/build/outputs/apk/debugNoMinify/`
* `translator-plugin/build/outputs/apk/debug/`

---

## Contributing

Contributions, bug reports, and feature ideas are welcome!

* **Issues & Bug Reports:** Open an issue in [Yamilmhr/keyboard Issues](https://github.com/Yamilmhr/keyboard/issues) using the appropriate template.
* **Pull Requests & Code Guide:** Read [CONTRIBUTING.md](CONTRIBUTING.md) and [AI_USAGE.md](AI_USAGE.md) before submitting changes.
* **Layout Customization:** See [layouts.md](layouts.md).

---

## License & Credits

HeliBoard AI is a fork of [HeliBoard](https://github.com/HeliBorg/HeliBoard) (itself a fork of OpenBoard) and is licensed under the **GNU General Public License v3.0**.

> Permissions of this strong copyleft license are conditioned on making available complete source code of licensed works and modifications, which include larger works using a licensed work, under the same license. Copyright and license notices must be preserved. Contributors provide an express grant of patent rights.

* [GPL v3.0 License](LICENSE)
* [Apache 2.0 License](LICENSE-Apache-2.0) (upstream AOSP Keyboard base)
* [CC BY-SA 4.0 License](LICENSE-CC-BY-SA-4.0) (icon)

### Upstream Credits

* [HeliBoard](https://github.com/HeliBorg/HeliBoard) (`Helium314` and contributors)
* Icon by [Fabian OvrWrt](https://github.com/FabianOvrWrt) with contributions from [The Eclectic Dyslexic](https://github.com/the-eclectic-dyslexic)
* [OpenBoard](https://github.com/openboard-team/openboard)
* [AOSP Keyboard](https://android.googlesource.com/platform/packages/inputmethods/LatinIME/)
* [LineageOS LatinIME](https://review.lineageos.org/admin/repos/LineageOS/android_packages_inputmethods_LatinIME)
* [Simple Keyboard](https://github.com/rkkr/simple-keyboard)
* [Indic Keyboard](https://gitlab.com/indicproject/indic-keyboard)
* [FlorisBoard](https://github.com/florisboard/florisboard/)
* [WM Keyboard](https://github.com/wasi-master/wmkeyboard) (theme palette references, MIT)
