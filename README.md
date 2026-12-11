# Vision Core

**Vision Core** is a Kotlin + Jetpack Compose Android AI assistant app featuring 4 AI brains, voice mode with barge-in interruption, Firebase Spark (Auth & Firestore) online-only sync, and Keystore-backed defense security.

## Key Capabilities

- **Login First**: Continue with Google (Credential Manager) or Continue with Email via Firebase Auth. Logout returns to Login.
- **Claude-Style Home & Plain Document Chat**: Cream `#FAF9F5` light mode and Black `#000000` dark mode (system-follow + manual switch), centered blue eye logo, bottom rounded composer with `+`, model selector pill, mic icon, and black voice button. Plain document answers (no chat bubbles) with 6 action icons (`Copy`, `Like`, `Dislike`, `Regenerate`, `Share`, `More`) and `Vision Core is AI and can make mistakes.` disclaimer.
- **Left Sidebar**: New Chat, Search chats, Chat history, Images, Library, Projects, Explore, Settings.
- **4 Brains**:
  1. **Gemini** (all versions including Pro)
  2. **Claude AI** (all versions including Pro, complex coding)
  3. **Llama via Groq** (all versions, fast unlimited-style chat)
  4. **Custom Brain** (custom HTTPS endpoint URL, model name, API key)
- **Multi-Language & All Coding Languages**: Auto-detects Bangla, English, Hindi, Tamil, and other languages; explains complex coding in Bangla & English across Kotlin, Java, Rust, C/C++, Go, TypeScript, Python, SQL, and more.
- **Voice Assistant**: Voice selection (`Juniper`, `Breeze`, `Ember`, `Sol`, `Cove`), Language (`Auto-detect`, Bangla, English, Hindi, Tamil, etc.), Audio Output (`Speaker`, `Earpiece`, `Bluetooth`), blue circle Voice Mode, and tap-to-interrupt while AI speaks.
- **Security**: Android Keystore AES-256-GCM encryption, `...DKQ` key masking (Fingerprint/PIN required to reveal full key), `FLAG_SECURE` screenshot blocking, 5-step normal security auto-upgrading to 15-step defense with Key Auto Rotate and Attacker Auto Block, Attacker-only 5-level Chain Lock (normal users have NO Fingerprint or Chain Lock on app entry), and typo-safe PIN lockouts (never deletes keys for typos).

## Firebase Spark Setup (Free Plan Only)

1. Create a Firebase project on the **Spark (free)** plan (Auth + Cloud Firestore only — no Cloud Functions or billing required).
2. Enable **Email/Password** and **Google** providers in Firebase Authentication.
3. Download your `google-services.json` and place it at `app/google-services.json` (see `app/google-services.json.template`).
4. **Never commit** `app/google-services.json` or any API keys to git (`.gitignore` excludes them).

## GitHub Actions Debug APK Build

Push to `main` / `master` or trigger **Vision Core Android CI** (`.github/workflows/android.yml`) manually via `workflow_dispatch` to run unit tests and download the `vision-core-debug-apk` artifact.
