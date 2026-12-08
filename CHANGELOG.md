# Changelog

All notable changes to SafeCircle are documented here.
The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/).

## [Unreleased]

### Planned
- Conversational AI coach (Phase 3, "coach v2"): free-form, on-device chat grounded in the
  user's own when-then plan. Integration point: `com.safecircle.coach.LlmEngine` +
  `CoachEngine.chat()`. The model (**Qwen2.5-0.5B-Instruct, Q4_K_M GGUF, ~400 MB**) is
  *not* bundled in the APK — users download it themselves and point SafeCircle at the file,
  so the repository stays free of binary blobs and the APK stays under ~10 MB. See
  `docs/AI_COACH.md` for the exact llama.cpp JNI surface a contributor needs to implement.
- Optional spoken coach voice (Phase 3b) using Android `TextToSpeech` (on-device, no network).

## [5.0.0] - 2025-12-08

First public release — V5. Everything below is implemented and runs fully on-device.

### Added — V5 · A: Open-source public project
- `LICENSE` (MIT), `README.md`, `CONTRIBUTING.md`, `CODE_OF_CONDUCT.md`, `SECURITY.md`.
- `docs/` — privacy design, buddy setup, router guide, threat model, AI coach design,
  community page, build-from-source, architecture notes.
- Reproducible build: pinned AGP/Gradle/Kotlin/dependency versions, no dynamic versions,
  no secrets, no API keys, no bundled model weights.
- Semantic versioning `5.0.0`; this changelog.

### Added — V5 · B: On-device AI coach ("Jarvis for recovery")
- `CoachEngine` — pattern learning over the local urge log only: typical urge hour windows,
  trigger→outcome associations, and which interventions actually helped.
- Pre-urge nudge (`CoachNudgeWorker` + `AlarmScheduler`) scheduled *before* the user's usual
  window, driven by the user's own when-then plan and their own stated values.
- In-the-moment coaching script (`CoachScript`) that walks the user through their plan
  step-by-step in simple **Bengali + English**, calm and non-judgmental.
- Post-urge learning: "I did it" / "It passed" / "I slipped" feedback updates the model.
- `LlmEngine` abstraction with `HeuristicCoach` (default, zero-dependency, always on) and
  `LlmCoachStub` (documented integration point for llama.cpp + Qwen2.5-0.5B-Instruct).
  The app is fully functional without any model file; `docs/AI_COACH.md` specifies the
  exact next step.

### Added — V5 · C: Community (multi-circle)
- Multiple independent friendship circles per device, each with its own buddies, PINs and rules.
- Language packs: English + Bengali (`values/`, `values-bn/`), structured so new
  languages can be contributed by adding one `values-xx/strings.xml`.
- Circle settings export/import via QR (and a compact base64 paste fallback).
- `docs/COMMUNITY.md` — how circles work, anonymous opt-in stories, FAQ.

### Added — V1–V4 base features (complete)
- **Buddy PIN lock (core rule).** The user can never set, read or reset their own unlock PIN.
  The PIN is chosen by the buddy during setup and only a salted, slow hash (PBKDF2-HMAC-SHA256,
  210 000 iterations) is stored. Every lock-sensitive action goes through `PinGate`.
- **DNS filtering** via Android Private DNS (Cloudflare for Families `family.cloudflare-dns.com`
  or CleanBrowsing Family), with strict-hostname hostname verification and change monitoring.
- **SafeSearch + YouTube Restricted Mode** enforcement by rewriting the Private DNS hostname
  to `restrict.youtube.com` (forces Restricted Mode on every YouTube client) and by blocking
  `strict.bing.com`-free mirrors; Google/DuckDuckGo SafeSearch are handled at resolver level
  plus the SafeSearch app-block list.
- **Device Admin uninstall protection** with an uninstall-blocked explanation screen and a
  buddy-PIN-protected deactivation path.
- **App blocker** with per-app time windows (e.g. browsers 23:00–06:00).
- **Website blocker** — custom domain list, matched in-app and via DNS.
- **Reels/Shorts blocker** Accessibility Service (Instagram Reels, Facebook Reels,
  YouTube Shorts) with a friendly "Pause. Breathe." overlay.
- **VPN/Tor/proxy blocker** — foreground monitor that detects and surfaces VPN, Tor and proxy
  apps that would bypass Private DNS, plus `detectVpnService` reporting.
- **Urge log** — one tap, six feelings, on-device SQLite, never leaves the phone.
- **When-then plan** — default "Splash cold water on my face", "I did it" button,
  consecutive-delay streak counter.
- **Daily micro-exercise** — one 30-second exercise per day, deterministic rotation.
- **Buddy circle** — QR pairing; buddies see **only** streak counts, never private details.
- **"Call my buddy"** button in the urge moment + encouragement messages between buddies.
- **Smart nudges** — on-device late-night spike and long-idle detection, gentle reminders.
- **Router guide** — optional setup to cover TV, laptop and console on the home Wi-Fi.

### Security
- Urge-log, exercise, coach and values data are stored only in app-private storage.
- The privacy-critical code paths (`security/`, `circle/`, `data/`) are commented for auditors.
- No analytics SDK, no crash reporter, no ads, no account, no tracking permission.

[Unreleased]: https://github.com/developeraman146-crypto/safecircle/compare/v5.0.0...HEAD
[5.0.0]: https://github.com/developeraman146-crypto/safecircle/releases/tag/v5.0.0
