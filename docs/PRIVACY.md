# Privacy design

This document is the complete privacy specification for SafeCircle v5.0.0. It is written so that
you can check every claim against the code in an afternoon. If any sentence here contradicts the
source, the source wins — and that is a bug worth reporting.

> **The one-line version:** nothing leaves the phone except a streak count, and only with consent.
> The app does not hold the `INTERNET` permission, so this is enforced by Android, not by promise.

---

## 1. What data exists, and where it lives

Everything is in one database, `/data/data/com.safecircle/databases/safecircle.db`, inside the
app's private sandbox. On a non-rooted device no other app can read it. It is excluded from cloud
backup and device transfer (`res/xml/data_extraction_rules.xml`).

| Table | What it holds | Human-readable example |
|---|---|---|
| `feeling` | Urge log: timestamp, one of six feelings, action key, outcome, optional note **you typed** | `2025-12-08 01:14 · lonely · cold_water · delayed` |
| `plan` | Your when-then action key and your private "why" text | `cold_water · "my future wife's dignity"` |
| `exercise` | Which daily micro-exercise you completed, per date | `2025-12-08 · a_water` |
| `streak` | Per-member current and best integer | `me · 7 · 12` |
| `circle_member` | Member ids (random hex), display names, circle id | `a3f1… · "Aman"` |
| `buddy_pin` | Salt, iteration count, PBKDF2 **hash**. No PIN. | `pbkdf2-sha256 · 210000 · 9c1f… · 4b0e…` |
| `received_streak` | A buddy's streak as shared by **QR handoff**: member id, integer, day, received-at. No other column exists. | `a3f1… · 7 · 2025-12-08` |
| `blocked_app` | Package name, label, active window | `com.android.chrome · 23:00–06:00` |
| `blocked_domain` | The domains you added | `example.org` |
| `encourage` | Short messages inside your circle | `"proud of you"` |
| `settings` | Language, resolver choice, feature toggles, last-guardian-tick timestamp | `app_language = bn` |
| `coach_event`, `nudge` | Coach bookkeeping: last nudged at, etc. | `last_late_night_day = 2025-12-08` |

That table list is generated from [`DbOpenHelper.onCreate`](../app/src/main/java/com/safecircle/core/DbOpenHelper.kt).
If you add a column, add a row here — the docs reviewer is instructed to reject PRs that don't.

### Not stored anywhere

- Browsing history, visited URLs, page titles, search terms.
- Which apps you opened, beyond a **count** of late-night activity events (see §4).
- Contacts, messages, call logs, photos, location, microphone, or device identifiers.
- Advertising id, install id, or any hardware serial.
- Screen recordings, screenshots, or accessibility text.
- Your buddy's phone number unless *you* typed it (then it is in `settings`, local only).

---

## 2. What leaves the phone

| Data | Direction | Consent | Where in code |
|---|---|---|---|
| Streak **integer** | to your circle's buddy | **Off by default.** Requires you to flip "Share my streak with buddies" | `SettingsKeys.SHARE_STREAKS`, `CircleManager.buddySnapshot` |

Nothing else, ever. Not the urge count, not the feelings, not the times, not the plan, not your
"why", not which rule you disabled, not when you were nudged.

### How the streak is shared without a server

There is no SafeCircle server, and the app cannot reach one. "Sharing" is a one-integer QR handoff:

1. The user turns **Share my streaks** on (off by default).
2. They tap **Share my streak (QR)**. A QR appears containing the circle id, their member id, the
   integer, the day, and a 4-byte tamper check.
3. The buddy scans it on their phone. The receiving app validates the check, the circle, the
   member, and the age — and ignores a share older than 3 days, because a stale number misleads.
4. It writes exactly `(member_id, circle_id, streak, day, received_at)` to `received_streak`.

There is no other path. The payload type (`StreakPayload`) has five fields and a reflection test
asserts they stay those five (`StreakShareTest`). If a circle wants no data of any kind to move,
leave sharing off — the buddy screen then says "streak not shared", and a QR cannot be generated.

**Why a QR instead of syncing:** syncing needs a server, and a server makes every promise on this
page a matter of policy rather than a property of the OS. Showing a code to a friend is the
smallest possible mechanism that still keeps the buddy in the loop. It does mean the number is
only as fresh as the last scan; the UI says so rather than pretending to be live.

### Enforcement, not intention

The Android manifest requests **no** `INTERNET` permission. An Android app without it cannot open
a socket — not TCP, not UDP, not DNS, not QUIC. A future contributor would have to add the
permission, which shows up as a one-line diff in `AndroidManifest.xml` and fails the privacy
review checklist in CONTRIBUTING.md.

```bash
# Verify on any build:
aapt2 dump permissions app/build/outputs/apk/release/app-release.apk
# Expect: no android.permission.INTERNET
```

---

## 3. The PIN

The single most sensitive value in the app is the buddy's PIN, and the design is built so that the
app is not trusted with it.

- **Never stored.** PBKDF2-HMAC-SHA256, 210 000 iterations, 256-bit output, 16-byte random salt.
  Only `(algorithm, iterations, salt, hash)` is written.
- **Never recoverable.** There is no reset link, no security question, no admin override. A
  forgotten PIN is recovered only by repeating pairing with the buddy present.
- **Never displayed.** The user-facing settings have no "show PIN" control, and there is no code
  path that reads the hash for display.
- **Never transmitted.** Pairing QRs carry names and random ids only. A circle export can carry the
  *hash* (so a replacement phone keeps the same lock), and the export screen says so before it is
  generated. Even then, the hash is useless without the PIN.
- **Rate-limited.** 3 wrong tries → 30 s, then exponential up to 1 hour. The counter and the
  lockout timestamp live in the database, so force-stopping the app does not reset them.
- **Scoped, single use.** An unlock is granted **for one named action** (`PinGate` requires it at
  verify time) and is **consumed** by that action. A PIN entered to stop the guardian cannot be
  reused to disable DNS, even one second later; the tests for this are `GateFlowTest`.

See [PRIVACY.md § "What the PIN cannot protect against"](#7-what-the-pin-cannot-protect-against).

---

## 4. On-device processing that deserves a note

### Usage statistics (smart nudges)

The guardian reads `UsageStatsManager` events from the last 24 hours and keeps only two derived
values in memory:

- `lateNightEvents` — how many activity-resume events happened between 23:00 and 06:00;
- `lastActivityAtMillis` — the timestamp of the most recent event.

No package names, no window titles, no content. The raw events are discarded each tick. The only
persisted value is "the day we last sent a late-night nudge", so the app doesn't nag.

### Accessibility service (Reels/Shorts pause)

This is the most privileged component, so its limits are enforced twice:

1. **By Android.** `res/xml/accessibility_service_config.xml` sets `packageNames` to
   `com.instagram.android, com.facebook.katana, com.facebook.lite, com.google.android.youtube`. The
   OS does not deliver events from any other app to the service — it never sees your bank, your
   messages, or your keyboard.
2. **By code.** `ShieldAccessibilityService.collectViewIds()` reads only
   `AccessibilityNodeInfo.viewIdResourceName` — a compile-time identifier like
   `com.instagram.android:id/reel_viewer`. It never calls `getText()`, never reads editable fields,
   never performs gestures, and never stores anything.

### The coach

All coach learning is arithmetic over the local urge log
([`CoachModel`](../app/src/main/java/com/safecircle/coach/CoachModel.kt)). It has no network
imports because there is nothing for it to call. When the optional LLM is added
([docs/AI_COACH.md](AI_COACH.md)), the prompt is assembled on-device from the same local data and
sent only to a local model file — never to a server, because the app cannot reach one.

---

## 5. Lifecycle and deletion

| Event | What happens |
|---|---|
| **Erase my private data** (More → Erase) | Deletes the urge log, resets the plan to defaults. Streak counters and rules stay (they are the circle's, not yours). |
| Uninstall | The database is destroyed by Android with the app. Nothing was backed up: `dataExtractionRules` excludes everything, and `allowBackup="false"`. |
| Device transfer | Excluded by the same rules. A new phone starts clean and re-pairs. |
| Circle export / import | Carries rules, quiet hours, and optionally the PIN **hash** — never the log or notes. |

There is no "export my data to a file containing feelings" feature in v5.0.0 on purpose: the safest
export of the most sensitive data is the one that does not exist. If it is added later, it will be
local, user-initiated, and documented here first.

---

## 6. What the app asks Android for, and why

| Permission / capability | Why | Could it be abused to read content? |
|---|---|---|
| `ACCESS_NETWORK_STATE` | Noticing when Private DNS is unreachable | No — read-only capability flags |
| `FOREGROUND_SERVICE` (+ `SPECIAL_USE`) | Keeping the guardian alive | No |
| `POST_NOTIFICATIONS` | "Protection is off" and coach reminders | No |
| `RECEIVE_BOOT_COMPLETED` | Re-arm protection after restart | No |
| `QUERY_ALL_PACKAGES` | Detect installed VPN/Tor/proxy apps | Only package names, used locally; never transmitted |
| `SYSTEM_ALERT_WINDOW` | The Reels pause overlay | No |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Stop the OS killing the guardian | No |
| `CAMERA` | QR scanner, only while that screen is open | No — the preview is not recorded. Decoding is local (ZXing). |
| `USE_BIOMETRIC` | Reserved for an optional faster re-unlock; unused in v5.0.0 | No |
| Device Admin | Uninstall protection (2 policies only) | No — see `res/xml/device_admin_receiver.xml` |
| Accessibility Service | Reels/Shorts pause, restricted to 4 packages | See §4 |

Explicitly **not** requested: `INTERNET`, `READ_CONTACTS`, `READ_SMS`, `READ_CALL_LOG`,
`ACCESS_FINE_LOCATION`, `READ_MEDIA_*`, `RECORD_AUDIO`, `PACKAGE_USAGE_STATS`.

> **Why is `PACKAGE_USAGE_STATS` absent?** `UsageStatsManager` returns app-usage data only to apps
> granted that special access. SafeCircle deliberately does **not** ask for it: the smart-nudge
> feature uses the coarse event stream that is available without it. The cost is a less precise
> late-night signal; the benefit is that the app never receives a record of which apps you use.

---

## 7. What the PIN cannot protect against

Honesty matters more than an impressive claim. These are real limitations of a normal Android app;
they are documented because a user deserves to know the boundary of what they installed.

| Attack | What happens | Mitigation |
|---|---|---|
| **Safe mode / recovery reboot** | Device Admin and Private DNS are bypassed until reboot ends | Guardian re-arms on boot; buddy sees the gap if streaks stop; router-level DNS (docs/ROUTER_SETUP.md) still applies on that Wi-Fi |
| **Clearing app data via Settings** | Android removes the app's database, including the PIN hash | Nothing inside the app can prevent this on a non-rooted, non-device-owner phone. The buddy is told when a streak stops moving |
| **Root / custom ROM** | Full bypass, trivially | Out of scope for any app |
| **Second device** | Unprotected | The router guide covers the household |
| **A determined user with the buddy's PIN** | Can change everything | By definition: the PIN is the authorisation. Choose a buddy you can't socially engineer |
| **Buddy is adversarial** | Can see your streak, can refuse to unlock | Circle membership is symmetric and voluntary; leave the circle (see BUDDY_SETUP) |
| **OEM "auto-revoke permissions"** | May silently disable Device Admin | Guardian detects and notifies; documented per-OEM notes in docs/TESTING.md |

**Why can't it be a device owner?** Device Owner mode (which could block data clearing and factory
reset protection) requires provisioning the phone before first setup, and it hands the app
enormous control including remote wipe. For a friendship-scale, non-surveillance tool that is the
wrong trade: SafeCircle asks for the minimum that creates meaningful friction, and says plainly
where the friction ends.

---

## 8. Threat model in one page

**Protected against:** a motivated user, alone, at night, with the phone in their hand, and no
specialist knowledge. That is the actual adversary this app exists for. Blockers must not be
defeatable by a single tap, a notification swipe, or a force-stop.

**Partially protected against:** a technically capable user with time and a computer. The app
creates delay, visibility, and social cost; it does not claim cryptographic impossibility on a
device the user fully controls.

**Not protected against:** a user who can flash the phone, or a buddy who colludes.

**Threat we explicitly refuse to build for:** surveillance of another person. There is no remote
admin console, no web dashboard, no location sharing, no reporting of what a user did. If a fork
adds those, it is not SafeCircle, and MIT licensing means we cannot stop it — which is why this
document exists: so users can check what they actually installed.

---

## 9. Verifying the claims — a 20-minute checklist

```bash
git clone https://github.com/developeraman146-crypto/safecircle.git && cd safecircle

# 1. No network permission, no network SDKs
grep -n "INTERNET" app/src/main/AndroidManifest.xml            # expect: no match
grep -rn "okhttp\|retrofit\|firebase\|volley\|HttpURLConnection" app/build.gradle.kts app/src  # expect: no match

# 2. Dependencies are four
grep -A12 "^dependencies" app/build.gradle.kts

# 3. Every stored column, in one file
sed -n '1,80p' app/src/main/java/com/safecircle/core/DbContract.kt

# 4. Nothing can read the PIN back
grep -rn "readRecord" app/src/main/java                       # only buddy-export + verify paths
grep -rni "getpin\|showpin\|revealpin" app/src/main          # expect: no match

# 5. The gate is the only door
grep -rn "withBuddyUnlock\|PROTECTED_ACTIONS" app/src/main

# 6. Run the tests that encode the promises
./gradlew test
```

Each of those six commands corresponds to a section above. If one fails on `main`, open an issue
titled "privacy claim mismatch".

---

## 10. Change policy

Anything that touches the sections above requires, in the same pull request:

1. an updated table in this document;
2. a new or changed test under `app/src/test/java/com/safecircle/`;
3. a `CHANGELOG.md` entry, flagged **Privacy**.

A PR that adds a network permission, an analytics SDK, or any field to `BuddyLink` beyond the
streak is closed by default. That is the whole enforcement mechanism, and it is public.
