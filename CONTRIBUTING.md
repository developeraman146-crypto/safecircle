# Contributing to SafeCircle

Thank you for even reading this. SafeCircle is a small, deliberately boring project: a protection
app that has to be trustworthy, readable, and gentle. Every contribution is judged against those
three words.

---

## Contents

- [Before you write code](#before-you-write-code)
- [Non-negotiables](#non-negotiables)
- [Getting set up](#getting-set-up)
- [Code style](#code-style)
- [Commenting the privacy-critical parts](#commenting-the-privacy-critical-parts)
- [Tests](#tests)
- [Adding a language](#adding-a-language)
- [Copywriting rules](#copywriting-rules)
- [Pull request process](#pull-request-process)
- [Good first issues](#good-first-issues)
- [Reporting bugs and security issues](#reporting-bugs-and-security-issues)
- [Licence](#licence)

---

## Before you write code

1. **Check the issue tracker** (and closed issues, which often contain "we decided not to").
2. **For anything larger than a bug fix, open an issue first.** Describe the user moment you are
   trying to improve, not the code you want to write. "The urge screen takes too many taps at
   2am" is a great issue. "Add a retro-compatible state machine" is not.
3. **Read [`docs/PRIVACY.md`](docs/PRIVACY.md) and [`docs/BUDDY_SETUP.md`](docs/BUDDY_SETUP.md).**
   Half of the design decisions in this repo only make sense once you have.

If your idea conflicts with a non-negotiable below, it is not a contribution to this project — it
is a fork, and MIT licensing means you are welcome to make one.

---

## Non-negotiables

These are the promises the project is built on. A pull request that breaks one will be closed,
however good the code.

| # | Rule | Why |
|---|---|---|
| 1 | **No network permission, no network code.** | The privacy claim is enforced by Android, not by policy. |
| 2 | **No analytics, crash reporting, ads, or accounts.** | Same. |
| 3 | **The user can never set, read, or reset their own PIN.** | This is the whole app. |
| 4 | **A buddy sees a streak count and nothing else.** | `BuddyLink`/`BuddyRow` shape is a test. |
| 5 | **No shaming language, anywhere.** No "failed", "relapsed", "weak", "dirty", "cheater". | The people using this are already their own harshest critic. |
| 6 | **No required typing in the 2am flow.** Feelings are one tap. Notes are optional. | `UrgeMomentActivity` |
| 7 | **No secrets, keys, keystores, or model weights in the repo.** | `SECURITY.md` |
| 8 | **Every lock-sensitive action goes through `PinGate`.** | Adding an action to `PROTECTED_ACTIONS` is part of the feature, not an afterthought. |
| 9 | **All new user-facing strings go in `values/strings.xml` first**, then `values-bn/`. | The Bengali build must never show a blank. |
| 10 | **No new dependency without a written justification** in the PR (size, licence, network capability, transitive count). | Every dependency is a privacy surface. |

---

## Getting set up

```bash
git clone https://github.com/<your-fork>/safecircle.git
cd safecircle
echo "sdk.dir=$HOME/Android/Sdk" > local.properties
./gradlew test           # 48 tests, should be green before you start
./gradlew assembleDebug  # should build before you start
```

You need **JDK 17+** and **Android SDK** platform 35 with build-tools 35.0.0. Android Studio
Koala or newer is comfortable but not required.

If you cannot run Gradle, you can still contribute documentation, translations, and copy review —
see [Adding a language](#adding-a-language).

### Recommended device for manual testing

Any Android 8.0+ phone. An emulator is fine for UI work, but these need a real device:
Device Admin, Accessibility, Private DNS, smart nudges (UsageStats behaves differently in
emulators). See [`docs/TESTING.md`](docs/TESTING.md) for the manual checklist.

---

## Code style

- **Kotlin official style** (4-space indent, no wildcard imports, explicit types on public APIs,
  trailing commas allowed). `.editorconfig` is checked in.
- **One screen, one problem.** Fragments are small; the domain logic lives in `data/` and `coach/`
  and is unit tested without Android.
- **No god objects, no singleton service locators.** Dependencies are constructor parameters with
  defaults (`CircleRepository(context)`), so tests can inject.
- **No hidden state in activities.** If something must persist, it goes in the database or in
  `SettingsKeys`, and that constant gets a comment.
- **Prefer explicit over clever.** A three-line `when` beats an operator overload. This code will
  be read by people auditing it, often not Kotlin experts.
- **No `!!`.** Use `?: return`, `requireNotNull`, or restructure. Kotlin's null safety is half the
  reason this codebase is safe to audit.
- **`Result`-style, not exceptions, for expected failures.** A wrong PIN is not an error.

### Formatting and static checks

```bash
./gradlew test        # unit tests
./gradlew lint        # Android lint (warnings reviewed, errors fixed)
```

There is no ktlint plugin yet — if you add one, wire it into `./gradlew check` in the same PR.

---

## Commenting the privacy-critical parts

This project asks more of comments than a usual app. In `security/`, `circle/`, and `data/`:

- **Say what the code guarantees**, then why. The comment `// constant-time compare` is worth
  less than `// constant-time compare so a wrong digit does not leak how many were right`.
- **Name the attack or mistake being prevented.**
  `// A plaintext PIN column would defeat the whole app; there is none, and there never will be.`
- **Mark the boundaries.** Anything a future contributor could reasonably undo by accident gets a
  `PRIVACY-CRITICAL` or `SAFETY-CRITICAL` header, like `PinGate.kt` and `DbContract.kt`.
- **Do not document intent that the code does not enforce.** If the comment says "cannot", there
  must be no code path that can.

If you change one of these areas, update the matching section of `docs/PRIVACY.md` **in the same
PR**. Reviewers will ask for it.

---

## Tests

Every PR that changes behaviour needs a test. The existing suite is deliberately made of small,
deterministic, Android-free tests so they are easy to extend:

| Area | Test file | Pattern to copy |
|---|---|---|
| Crypto / PIN | `PinHasherTest` | Construct inputs, assert properties, never assert raw hex |
| Gate logic | `PinGateTest` | `FakeStore` implementing the contract + `FixedClock` |
| Policy rules | `DnsPolicyTest` | Pure functions, table of cases |
| Coach maths | `CoachModelTest` | Synthetic logs built on a fixed UTC date |
| Data shape | `BuddyVisibilityTest` | Reflection over the DTO — copy this for any new DTO that crosses a boundary |
| Payloads | `PairingTest` | Round-trip plus a tampering test for anything signed or checked |
| Time rules | `DatesAndRulesTest` | Boundary values: 00:00, 23:59, midnight wrap |

Rules:

- **No test may depend on the wall clock.** Use `FixedClock` or fixed dates.
- **No test may need a device** unless it is in `app/src/androidTest/`.
- **Tests encode promises.** If a test name contains "cannot" or "never", it is guarding one of
  the non-negotiables. Do not weaken it; change the design.
- Run `./gradlew test` before opening a PR. Green is the entry ticket.

---

## Adding a language

The single best contribution most people can make.

1. Copy `app/src/main/res/values/strings.xml` to `app/src/main/res/values-<code>/strings.xml`
   (e.g. `values-hi/`, `values-ur/`, `values-es/`).
2. Translate the **values** only. Never change a `name` attribute.
3. Keep the tone rules below. A literal translation of "You failed" is still "You failed" — find
   the kind version.
4. Keep `%1$d`, `%1$s` placeholders exactly as they are, and in a sensible order for your
   language's grammar.
5. For right-to-left languages (`ar`, `ur`, `fa`, `he`), also add
   `android:supportsRtl="true"` — already set — and check that the layouts mirror sensibly in the
   emulator.
6. Run `./gradlew test assembleDebug`; the app falls back to English for any missing key, so a
   partial translation builds and works.
7. Add a row to [`docs/TRANSLATIONS.md`](docs/TRANSLATIONS.md) with the language, your name or
   handle (or "anonymous"), and the app version.

Bengali is currently the second complete language; it is also the one that most needs a native
speaker's review of the coach script (`CoachScript.kt`), which is written to be *spoken*, not
translated word for word.

---

## Copywriting rules

Every string in `strings.xml` is reviewed against these:

- **Encouraging, never shaming.** *"That was a hard moment. It says nothing about who you are."*
- **Short enough to read at 2am.** Aim under 90 characters for anything on the urge screen.
- **No clinical framing.** Not "relapse", not "addiction severity", not "symptoms". This is a
  person, not a case.
- **No moralising.** No sin, no purity, no "what would your mother think".
- **No promises the app cannot keep.** "Blocks everything" is false. "Makes one tap not enough"
  is true.
- **Bilingual labels for main actions.** The brief asks for Bengali labels on Urge / I did it /
  Call buddy; keep the `_bn` strings in step if you rename anything.
- **Use sentence case, not Title Case**, except for button labels where Material expects it.

If you are not sure a line is kind, read it as if a friend said it to you at your worst moment.

---

## Pull request process

1. Branch from `main`: `git checkout -b fix/urge-screen-taps`.
2. One concern per PR. Refactors and features are separate PRs.
3. Make sure `./gradlew test assembleDebug` passes.
4. Fill in the PR template. It asks three things: **what user moment does this improve**, **what
   privacy surface does it touch**, and **how did you test it**.
5. If your change touches `security/`, `circle/`, `docs/PRIVACY.md`, or any permission, expect a
   slower review and be ready to defend the boundary. That is not distrust; it is the product.
6. Squash on merge is preferred. Force-pushes to your own PR branch are fine — no one else is
   working on it.

### Review criteria, in order

1. Does it keep the non-negotiables?
2. Is it testable, and is there a test?
3. Would an auditor understand the privacy effect from the diff alone?
4. Does the copy pass the 2am test?
5. Is it simple? If a reviewer needs a diagram, it is probably too clever.

---

## Good first issues

| Task | Difficulty | Where |
|---|---|---|
| Add a language pack | Easy | `res/values-<code>/strings.xml` |
| Native Bengali review of the coach script | Easy, high value | `coach/CoachScript.kt` |
| More micro-exercises (recall / action / plan) | Easy | `domain/MicroExercises.kt` |
| Per-OEM notes for aggressive battery killers | Medium | `docs/TESTING.md` |
| Router brand additions (Mikrotik, Fritz!Box, ISP models) | Easy | `docs/ROUTER_SETUP.md` |
| Screen-reader pass on all screens | Medium | `ui/` — TalkBack labels, focus order |
| Better Device Admin fallback on Android 14+ | Medium | `security/SafeCircleDeviceAdmin.kt` |
| llama.cpp engine for the coach | Hard, rewarding | [`docs/AI_COACH.md`](docs/AI_COACH.md) |
| iOS companion for pairing/streaks | Very hard | Not started; pairing payload is documented |

---

## Reporting bugs and security issues

- **Bugs:** open an issue. Include Android version, phone model, what you expected, what happened.
  Never include your urge log, notes, or PIN — a screenshot of the feelings screen is fine.
- **Security:** do **not** open a public issue. Read [SECURITY.md](SECURITY.md) and use the private
  channel described there.

---

## Licence

By contributing you agree your work is licensed under the repository's [MIT licence](LICENSE).
There is no CLA, no copyright assignment, and no corporate contributor agreement. If it is in a
merged PR, it is MIT, and it stays MIT for everyone.
