# HeliBoard AI

[![Build AI APKs](https://github.com/Yamilmhr/keyboard/actions/workflows/build-ai-apks.yml/badge.svg)](https://github.com/Yamilmhr/keyboard/actions/workflows/build-ai-apks.yml)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

**HeliBoard AI** is a privacy-focused, customizable open-source Android keyboard forked from [HeliBoard](https://github.com/HeliBorg/HeliBoard) (based on AOSP / OpenBoard).

It preserves HeliBoard's lightweight typing engine and deep layout customization while adding an inline **CleverType-style AI toolbar**, an optional **100% offline companion translator plugin**, encrypted **Bring-Your-Own-Key (BYOK)** AI provider support, and modernized **Material 3 / Material You** defaults.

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

* **Inline AI Toolbar & Panel:** Access **Translate**, **Grammar**, **Tone**, and **AI Assist** directly from the keyboard toolbar without switching apps.
* **Word-Level Grammar Diff:** Preview spelling and grammar corrections inline with red strikethrough deletions and green bold additions before choosing **Replace**, **Insert**, or **Copy**.
* **Tone & Prompt Presets:** Rewrite selected text or the active sentence as *Formal*, *Casual*, *Friendly*, or *Short*, run *Clarify / Expand / Polite Reply / Bullets* presets, or type custom prompts directly inside the AI panel.
* **Offline-First Translator Plugin (`:translator-plugin`):** A separate companion APK (`org.heliboard.plugin.translator`) powered by on-device ML Kit models (Persian, English, German, Arabic, etc.) communicating over Android `Messenger` IPC — works completely offline once language packs are downloaded, with an optional fallback switch to Cloud AI.
* **Bring Your Own Key (BYOK):** Connect directly to **Gemini**, **Groq**, or local **Ollama / OpenAI-compatible** servers (`127.0.0.1` / `localhost`). Includes an in-app **Test** connection button inside **Settings → AI & Translation**.
* **Modern Material 3 & Rounded Defaults:** Rounded key style with crisp key borders, Dynamic Material You theming on Android 12+ (Light/Darker fallback on older versions), auto-shown toolbar with pinned AI actions, and an `ElevatedCard` Material 3 AI settings screen.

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
| `:app` | `helium314.keyboard` | Core keyboard, inline AI panel (`latin/ai/`), encrypted BYOK keystore, and Material 3 settings (`AiSettingsScreen.kt`). |
| `:translator-plugin` | `org.heliboard.plugin.translator` | Optional companion app hosting `LocalTranslateService` and ML Kit offline language-pack manager. |

---

## Installation & Setup

1. Download the latest build artifacts from [**GitHub Actions**](https://github.com/Yamilmhr/keyboard/actions/workflows/build-ai-apks.yml) (or Releases):
   * `HeliBoard-AI-debug.apk` — Main keyboard
   * `HeliBoard-Translator-Plugin-debug.apk` — Optional offline translator plugin
2. Install **HeliBoard AI** and enable it in Android system keyboard settings.
3. *(Optional — Offline Translation)* Install **HeliBoard Offline Translator**, open it once (or launch it from **Settings → AI & Translation → Open Translator & Manage Offline Packs**), and download your desired language packs (e.g., Persian + English).
4. *(Optional — Cloud / Local AI)* Open **Settings → AI & Translation**, choose **Gemini**, **Groq**, or **Ollama / Custom**, enter your API key / endpoint, tap **Test**, and tap **Save**.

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
