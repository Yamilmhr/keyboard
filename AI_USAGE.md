# AI Usage Policy

This document covers both **in-app AI features** and **AI-assisted development** for `Yamilmhr/keyboard`.

---

## 1. In-App AI & Privacy Principles

* **User-Controlled (BYOK):** Cloud AI features (`Gemini`, `Groq`, custom OpenAI-compatible endpoints) require the user's own API key or local endpoint (`Ollama`). Keys are encrypted locally with Android `EncryptedSharedPreferences`.
* **Offline-First Translation:** When the companion `:translator-plugin` app is installed and language packs are downloaded, translation runs locally on-device with ML Kit without sending text over the network.
* **Incognito Enforcement:** When Incognito mode is enabled on the keyboard, remote cloud AI requests are blocked automatically; only local `127.0.0.1` / `localhost` endpoints and offline translation remain available.
* **No Telemetry:** The app never logs typed text, prompts, or API credentials to any analytics or telemetry service.

---

## 2. AI-Assisted Contributions

Using AI coding assistants during development is permitted, provided contributors follow these standards:

1. **Full Understanding:** You must understand, review, and be able to explain every line you submit.
2. **Tested Changes:** Verify that both `:app` and `:translator-plugin` compile cleanly and that UI/keyboard behavior has been tested on a real device or emulator.
3. **Concise & Focused PRs:** Avoid bloated, multi-topic diffs or verbose auto-generated PR descriptions. Keep code simple and idiomatic.
4. **GPL-3.0 Compliance:** Ensure any submitted code is compatible with this repository's [GNU General Public License v3.0](LICENSE).
