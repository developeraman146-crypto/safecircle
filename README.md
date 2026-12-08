# SafeCircle

**A free, open-source Android app that helps a small group of friends keep a promise: no porn, together.**

SafeCircle is a content blocker whose unlock PIN is held by your **buddy**, never by you — plus a
private recovery companion, a bilingual on-device coach, and a data model that physically cannot
leak what you tell it.

It has **no account, no ads, no analytics, no subscription, and no network permission at all.**
The app cannot send anything off your phone — not because it promises not to, but because Android
won't let it.

[![Android CI](https://github.com/developeraman146-crypto/safecircle/actions/workflows/android.yml/badge.svg)](https://github.com/developeraman146-crypto/safecircle/actions/workflows/android.yml)
[![Unit tests](https://img.shields.io/badge/tests-86%20passing-brightgreen)](#how-to-test)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue)](LICENSE)
[![minSdk 26](https://img.shields.io/badge/minSdk-26%20(Android%208.0)-green)](#how-to-build-from-source)

---

## Contents

- [Why it exists](#why-it-exists)
- [The one rule](#the-one-rule)
- [What it does](#what-it-does)
- [How the buddy system works](#how-the-buddy-system-works)
- [Privacy: the complete list](#privacy-the-complete-list)
- [How to install](#how-to-install)
- [How to build from source](#how-to-build-from-source)
- [How to test](#how-to-test)
- [The AI coach](#the-ai-coach)
- [Project layout](#project-layout)
- [Contributing](#contributing)
- [FAQ](#faq)

---

## Why it exists

The idea behind SafeCircle is small and specific: **turn a private struggle into something that
helps other people.**

One friend circle can use it today. Because the code is public and readable, any other circle in
the world can use it too, read the parts that matter, and check every privacy claim without
trusting a marketing page. That is the entire business model — there isn't one.

Who it is for:

- You, if you want to stop but keep losing the argument with yourself at 1am.
- Your friend, who is willing to hold a PIN you cannot guess or reset.
- A circle of two or three people who would rather build friction around each other than pretend
  the problem isn't there.

Who it is **not** for: parents monitoring children, employers, schools, or anyone who wants to
watch someone else. SafeCircle deliberately has no remote admin, no reporting, and no way for a
buddy to see anything except a streak count.

---

## The one rule

> **The user cannot unlock or disable their own protection.**
> The unlock PIN is set by the **buddy**, never by the user. Every lock change, every disable
> action, and every uninstall requires the buddy's PIN.

This is not a setting. It is the architecture:

| Guarantee | How the code makes it true |
|---|---|
| The user cannot set their own PIN | Only the buddy-setup flow writes it ([`CircleManager.setBuddyPin`](app/src/main/java/com/safecircle/circle/CircleManager.kt)). The normal UI has no path that calls it with a user-chosen PIN. |
| The user cannot read the PIN | Only a salted PBKDF2-HMAC-SHA256 hash (`210,000` iterations) is stored, never the PIN. [`PinHasher`](app/src/main/java/com/safecircle/security/PinHasher.kt) has no decrypt path because there is nothing to decrypt. |
| The user cannot brute-force it | Failures are rate-limited with an exponential cooldown that is **persisted**, so force-stopping the app does not reset it ([`PinGate`](app/src/main/java/com/safecircle/security/PinGate.kt)). |
| One unlock ≠ permanent access | Each unlock lasts **3 minutes** and is consumed by the action it authorised. |
| Lock changes must pass one gate | Every sensitive action name is declared in `PinGate.PROTECTED_ACTIONS`; calling an undeclared action throws, so a new feature cannot quietly bypass the gate. |
| The app cannot be removed quietly | Device Admin + a re-arm on boot. The system's deactivate dialog is unavoidable, but it is also **recorded and surfaced** rather than hidden. |

If the buddy forgets the PIN, the app genuinely cannot recover it. The documented way back is to
pair again with the buddy present. That friction is the feature. See
[docs/BUDDY_SETUP.md](docs/BUDDY_SETUP.md).

---

## What it does

### Protection

| Feature | Status | Notes |
|---|---|---|
| **DNS-level filtering** | ✅ | Android Private DNS → Cloudflare for Families (`family.cloudflare-dns.com`) or CleanBrowsing Family (`family-filter-dns.cleanbrowsing.org`). Applies to every browser and app, Wi-Fi and mobile data. |
| **SafeSearch (Google, Bing, DuckDuckGo)** | ✅ | Enforced by the family resolvers, not by a per-app hack. |
| **YouTube Restricted Mode** | ✅ | Family resolvers serve `restrict.youtube.com`; works on every YouTube client. |
| **Buddy PIN lock** | ✅ | See above. |
| **Uninstall protection** | ✅ | Device Admin, minimal policy set, documented in `res/xml/device_admin_receiver.xml`. |
| **App blocker with time windows** | ✅ | e.g. browsers 23:00–06:00. Windows may wrap midnight. Watches resume events only (no content), then shows a calm pause screen. |
| **Custom website blocklist** | ✅ | Domain list, on-device, part of circle export/import. Enforced by the resolver, plus an optional in-app shielded browser ([`WebShield`](app/src/main/java/com/safecircle/security/WebShield.kt)). |
| **Reels / Shorts pause** | ✅ | Accessibility Service restricted by the OS to Instagram, Facebook (incl. Lite) and YouTube. Pauses with a calm overlay; reads **no text**. |
| **VPN / Tor / proxy detection** | ✅ | Known-package list + keyword heuristics + active-VPN interface check. Reporting is honest: a school Wi-Fi VPN is only a warning. |
| **Router guide** | ✅ | Optional, in-app and in [docs/ROUTER_SETUP.md](docs/ROUTER_SETUP.md), so TVs and consoles are covered too. |

### Recovery companion

| Feature | Status | Notes |
|---|---|---|
| **Urge log** | ✅ | One tap. Six feelings: bored, lonely, stressed, tired, angry, sad. No typing required. On-device only. |
| **When-then plan** | ✅ | Default action: *"Splash cold water on my face."* One **"I did it"** button. |
| **Streak counter** | ✅ | Counts consecutive successful delays. Personal best is kept; a slip never shames. |
| **Daily micro-exercise** | ✅ | One 30-second exercise per day, deterministic per date, three kinds (recall / action / plan). |
| **"Call my buddy"** | ✅ | Always visible in the urge moment; dialer opens prefilled, or a neutral one-line SMS. |
| **Encouragement** | ✅ | One short kind line between circle members. |
| **Smart nudges** | ✅ | Late-night spike and long-idle detection from `UsageStats` timestamps only — no app names, no content, all on-device. |
| **Encouraging tone** | ✅ | Every string is written to be read at 2am. No "failed", no "relapsed", no "weak". |

### On-device coach ("Jarvis for recovery")

| Feature | Status | Notes |
|---|---|---|
| **Pattern learning** | ✅ | Learns *when* urges come (minute-of-day windows), *what* triggers them (smoothed per-feeling risk), *what worked* (per-action success). |
| **Pre-urge nudge** | ✅ | Fires ~45 minutes before the learned window with the user's own plan. |
| **Walk-through during the urge** | ✅ | Step-by-step, short sentences, **Bengali + English**, no lectures. |
| **After-care + learning** | ✅ | "I did it" / "It passed" / "I slipped" updates the model; wording stays kind. |
| **LLM (Qwen2.5-0.5B class)** | 🔜 documented seam | No model file ships in the repo or APK. The exact integration is specified in [docs/AI_COACH.md](docs/AI_COACH.md) and the `LlmEngine` interface. The app is fully functional without it. |
| **Spoken coach voice** | 🔜 Phase 3b | Planned via on-device `TextToSpeech`. Text-first today. |

### Community

| Feature | Status | Notes |
|---|---|---|
| **Multiple independent circles** | ✅ | Each circle: its own buddies, PIN, rules. |
| **English + Bengali** | ✅ | `values/` and `values-bn/`, 284/284 strings. Add a language with one file. |
| **QR pairing** | ✅ | Two phones link in under a minute. No server involved. |
| **QR export / import of circle settings** | ✅ | Includes an optional lock **fingerprint** (never the PIN) so a replacement phone keeps the lock. |
| **Streak handoff (QR)** | ✅ | The only thing that crosses between two phones on a normal day: one integer. Consent-gated, signed, stale shares ignored. |
| **Public community page** | ✅ | [docs/COMMUNITY.md](docs/COMMUNITY.md). |

---

## How the buddy system works

```
     YOU                              YOUR BUDDY
   ┌──────┐        scan a QR         ┌──────┐
   │ phone│ ───────────────────────▶ │ phone│
   └──────┘   (names + circle id)    └──────┘
      │                                  │
      │  ◀── buddy types the PIN ─────   │  (on YOUR phone, in front of you)
      │      only a salted hash is stored│
      ▼                                  ▼
  protected by a PIN                 sees your streak number
  you cannot read or reset           and literally nothing else
```

1. **Start a circle** → the app shows a QR containing your name, a circle name, and random ids.
2. **Buddy scans it** → the two phones are linked. No account, no server, no phone number required.
3. **Buddy sets the PIN** → the buddy types a 4–8 digit PIN *themselves*. The app stores a salted
   hash. You never see it.
4. **Payoff** → changing DNS, stopping the guardian, removing the Device Admin, disabling a rule or
   changing the PIN all require that PIN. Uninstalling requires deactivating Device Admin first.
5. **What the buddy sees** → one integer. `BuddyLink` has no other field that could carry anything,
   and [`BuddyVisibilityTest`](app/src/test/java/com/safecircle/BuddyVisibilityTest.kt) fails the
   build if anyone adds one.

Full walkthrough with screenshots described step by step: [docs/BUDDY_SETUP.md](docs/BUDDY_SETUP.md).

---

## Privacy: the complete list

This is the whole truth, not a summary.

### Leaves the phone

| Data | When | To whom |
|---|---|---|
| Streak **count** (an integer) | Only if **you** switch sharing on | Your circle's buddy |

That is the entire list. There is no second item.

### Never leaves the phone

Urge log, feelings, notes, your when-then plan, your "why", exercise history, coach learning,
blocked apps, blocked domains, streak history, encouragement messages, circle names, device
state, PIN hash, DNS history.

### Not collected at all

Browsing history, visited URLs, page content, search queries, contacts, messages, call logs,
photos, location, device identifiers, advertising id, installed-app list beyond the local
VPN/Tor/proxy check (never transmitted), crash reports, usage analytics.

### How you can verify this yourself

1. **No network permission.** `AndroidManifest.xml` does not request `INTERNET`. An app without it
   cannot open a socket. Check the built APK:
   ```bash
   aapt2 dump permissions app/build/outputs/apk/debug/app-debug.apk
   ```
2. **No network SDKs.** `app/build.gradle.kts` has four dependencies: AndroidX core/appcompat,
   Material, kotlinx-coroutines, and ZXing (QR). Nothing else.
3. **No tracking code.** `grep -rn "HttpURLConnection\|OkHttp\|Retrofit\|Firebase\|analytics" app/src`
   returns nothing.
4. **The data model is the policy.** [`DbContract`](app/src/main/java/com/safecircle/core/DbContract.kt)
   lists every column the app stores, in one file, with a paragraph on what is deliberately absent.

Full design document, including the threat model and what the PIN cannot protect against:
[docs/PRIVACY.md](docs/PRIVACY.md).

---

## How to install

### Option A — build it (recommended, and required if you want to verify the code)

See [How to build from source](#how-to-build-from-source). You get an APK you compiled yourself
from the code you can read.

### Option B — download a release APK

Releases are on the [releases page](https://github.com/developeraman146-crypto/safecircle/releases)
as `safecircle-v5.0.0.apk`, with SHA-256 checksums published alongside. Verify before installing:

```bash
sha256sum safecircle-v5.0.0.apk
# compare with the checksum in the release notes
```

> SafeCircle is **not on Google Play**, on purpose. A protection app that can be uninstalled by
> tapping "uninstall" in a store listing, with a buddy PIN that a user never set, would be
> theatre. Sideloading is also what makes the "no Play Services, no analytics" claim honest.

### After installing

1. Open SafeCircle → choose English or বাংলা.
2. Start a circle, then **hand the phone to your buddy** for the PIN step.
3. Turn on Private DNS with one tap (or follow the Settings path the app opens for you).
4. Optional but recommended: Device Admin, Accessibility pause, notification permission.
5. Test it: try to turn protection off. You shouldn't be able to.

Requires Android 8.0 (API 26) or newer. No Google Play Services needed.

---

## How to build from source

You need **JDK 17+** and the **Android SDK** (compileSdk 35, build-tools 35.0.0). Android Studio
works; the command line works too.

```bash
git clone https://github.com/developeraman146-crypto/safecircle.git
cd safecircle
echo "sdk.dir=$HOME/Android/Sdk" > local.properties   # or let Android Studio create it
./gradlew assembleDebug
# → app/build/outputs/apk/debug/app-debug.apk
```

Release build (you need your own keystore; the project ships none, as a repository must never
contain signing keys):

```bash
./gradlew assembleRelease \
  -Pandroid.injected.signing.store.file=/path/to/your.jks \
  -Pandroid.injected.signing.store.password="$STORE_PASS" \
  -Pandroid.injected.signing.key.alias=upload \
  -Pandroid.injected.signing.key.password="$KEY_PASS"
```

Reproducibility notes, exact toolchain versions, and how to diff a release APK against a local
build: [docs/BUILD_FROM_SOURCE.md](docs/BUILD_FROM_SOURCE.md).

---

## How to test

```bash
./gradlew test          # 86 JVM unit tests, no device needed
./gradlew assembleDebug # full app compile → app/build/outputs/apk/debug/app-debug.apk
```

Both commands run on every push in GitHub Actions
([`.github/workflows/android.yml`](.github/workflows/android.yml)), on a clean machine with an
empty Gradle cache. The workflow also **fails the build if the APK ever requests `INTERNET`**,
so the central privacy claim is enforced by CI, not by review alone.

What the tests actually prove:

| Test file | What it pins down |
|---|---|
| `PinHasherTest` | Salts differ per PIN; verification is constant-time; the record never contains the PIN; Bengali digits normalise; weakened parameters are refused. |
| `PinGateTest` | Lockout after 3 tries, **persisted** cooldown, TTL expiry, protected actions refused without a fresh unlock, undeclared actions throw. |
| `DnsPolicyTest` | Only the two audited resolvers are "compliant"; IP literals and custom servers are refused; tampering is detected; `Unknown` is never treated as safe. |
| `CoachModelTest` | Learnable windows, midnight wrap as **one** window, nudge fires before the window, best intervention is the one that worked, and **one bad night cannot brand a feeling**. |
| `BuddyVisibilityTest` | `BuddyLink`/`BuddyRow` may contain only id, name, streak — the privacy rule as a failing build. |
| `PairingTest` | Pairing round-trips, tampered codes are rejected, settings export carries a hash and never a PIN. |
| `DatesAndRulesTest` | Time parsing is strict, app-block windows wrap midnight correctly, daily exercise is deterministic and bilingual. |
| `GateFlowTest` | The core rule as ten executable promises: no PIN, no action; unlock expires exactly at the TTL; **an unlock granted for one action cannot perform another**; single use; cooldown persists; zero or negative edge cases. |
| `WebShieldTest` | Exact hosts and subdomains blocked; **look-alikes (`notexample.com`, `example.com.evil.net`) are not**; SafeSearch parameters forced without duplication. |
| `StreakShareTest` | A share contains only version, circle, member, integer, day; forging the number, the day or the circle invalidates it; stale shares are refused. |
| `JsonTest` | The in-repo JSON reader used for QR payloads: escapes round-trip, and **fifteen** malformed or out-of-format inputs are rejected rather than guessed at. |

Manual test checklist for a real device (including "try to defeat the lock" steps):
[docs/TESTING.md](docs/TESTING.md).

---

## The AI coach

The brief asked for a ~400 MB on-device model (Qwen2.5-0.5B class) running entirely on the phone.
The exact integration recipe — model file, JNI surface, prompt template, guardrails — is in
[docs/AI_COACH.md](docs/AI_COACH.md).
Here is exactly what happened, honestly:

**Shipped in v5.0.0 — a coach that works, without a model.**
[`CoachEngine`](app/src/main/java/com/safecircle/coach/CoachEngine.kt) implements all three
behaviours the brief describes, deterministically and bilingually: a pre-urge nudge, a step-by-step
walk-through grounded in the user's own plan, and learning from what worked. It has no network
code because it has no network to use, and it is testable on a plain JVM.

**Not shipped — the LLM file.** Bundling ~400 MB of weights would break "build from source in one
command", put a binary blob in a repository whose rules forbid it, and blow past every distribution
limit. So the integration point is specified instead of faked:
[`LlmEngine`](app/src/main/java/com/safecircle/coach/LlmCoach.kt) is the seam, and
[docs/AI_COACH.md](docs/AI_COACH.md) gives the exact model name, quantisation, prompt template,
JNI surface, ABIs, and the fallback contract. A contributor can add it without touching any UI.

The app **never blocks on the model**: if it is missing, slow, or wrong, the deterministic coach
answers instead.

---

## Project layout

```
app/src/main/java/com/safecircle/
├── core/        domain models, single SQLite schema, clock, language, widget
├── data/        stores (urge log, plan, streaks, circles, rules) — plain SQL, auditable
├── security/    PIN hashing + gate, DNS policy/enforcer, guardian, VPN, accessibility shield
├── coach/       pattern learning, bilingual script, LLM seam, smart nudges, scheduler
├── circle/      pairing, QR payloads, multi-circle management
└── ui/          one activity shell + 4 fragments, urge moment, lock screen, scanner, onboarding

app/src/main/res/
├── values/      284 strings (English master), colours, themes, dimens, styles
├── values-bn/   284 strings (Bengali)
└── values-night/ dark theme
```

Where to look first if you're auditing:

| Question | File |
|---|---|
| Can the app send data anywhere? | `AndroidManifest.xml`, `app/build.gradle.kts` |
| What is stored? | `core/DbContract.kt`, `core/DbOpenHelper.kt` |
| How is the PIN protected? | `security/PinHasher.kt`, `security/PinGate.kt`, `security/BuddyPinStore.kt` |
| Can the DNS be turned off? | `security/DnsPolicy.kt`, `security/DnsEnforcer.kt` |
| What can a buddy see? | `core/Models.kt` (`BuddyLink`), `circles/CircleManager.kt` |
| What does the accessibility service read? | `security/ShieldAccessibilityService.kt`, `res/xml/accessibility_service_config.xml` |

---

## Contributing

Yes, please. Everything you need is in [CONTRIBUTING.md](CONTRIBUTING.md):

- code style (Kotlin official, no hidden state, comments on anything privacy-critical),
- how to add a language in one file,
- how to run the tests and what a new feature must not break,
- the tone rules for any user-facing string (encouraging, never shaming),
- the non-negotiables (no network permission, no analytics, no shaming copy, no way for the user
  to bypass the PIN).

Good first issues: another language pack, a better Bengali review of the coach script,
Device Admin guidance for OEMs that kill background services, and the llama.cpp engine.

---

## FAQ

**Is this really free?**
Yes. MIT licence, no paid tier, no donations button that unlocks anything. There is no server to
pay for because there is no server.

**Do I need an account?**
No. There are no accounts anywhere in this project.

**What if my buddy moves away or we fall out?**
You can leave or reset a circle, but not alone and not silently: that is the point of the lock.
The documented recovery requires a deliberate, visible action. See
[docs/BUDDY_SETUP.md](docs/BUDDY_SETUP.md#if-the-pin-is-lost).

**Can my buddy see what I look at?**
No. Your buddy can see one integer: your streak. There is no code path that could send anything
else, and the data model has nowhere to put it.

**Does it block everything?**
No, and no phone app can promise that. DNS filtering covers apps that use the system resolver;
a handful of apps use hard-coded DNS. That is why SafeCircle also blocks known bypass apps,
watches for an active VPN, and offers a router guide that covers the whole home network. It is
friction, well placed — not magic.

**Why doesn't it use a VPN to filter?**
An always-on local VPN would drain battery, break other apps, and require a permanent notification
plus a scary system permission. Private DNS gets the same result with none of that, and the
router guide covers everything else.

**Is the AI coach uploading my feelings?**
There is no upload path. The app has no `INTERNET` permission.

**Can I use it for my kids?**
It is explicitly not designed for surveillance, and a buddy who is really a parent changes the
consent picture. If you want family filtering, use the router guide — it covers the whole house
without installing anything on a child's phone.

---

## Licence

[MIT](LICENSE). Do whatever you like with it. If you build something better for your own circle,
that is the best outcome this project can have.

---

*SafeCircle is not a medical device and does not treat addiction. If you are in crisis, please
talk to a professional or someone you trust. The app is a tool for a promise you already want to
keep.*
