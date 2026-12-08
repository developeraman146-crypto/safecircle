# Testing SafeCircle

Automated tests cover the logic that must never regress. This file covers the rest — the parts
that only behave correctly on a real phone, in a real night.

---

## 1. Automated tests

```bash
./gradlew test
```

48 tests, all Android-free, all deterministic. What they guarantee is listed in the README table.
Run them before every PR and before every manual session.

---

## 2. The "try to defeat it" checklist

Do this on a real device, ideally with your buddy present, **before** you trust the app. Write down
the result of each line. This is the honest test of the product.

| # | Try this | Expected | If it fails |
|---|---|---|---|
| 1 | Protect → **Stop guardian** | PIN screen appears; wrong PIN is refused; 3 wrong tries start a cooldown | file a bug: gate bypass |
| 2 | Force-stop SafeCircle, reopen, try #1 again | Cooldown still active (persisted) | file a bug: rate limit not persisted |
| 3 | Enter the correct buddy PIN, then try a *second* protected action immediately | Second action also asks (single-use unlock) | acceptable only if within 3-min TTL; note it |
| 4 | Settings → Network → Private DNS → change to `dns.google` | Within ~60 s a "DNS was changed" notification | check guardian is running and has notification permission |
| 5 | Turn Private DNS off completely | "Protection is off" notification | same |
| 6 | Settings → Apps → SafeCircle → Uninstall | Device Admin warning first; PIN needed to deactivate | if no warning, Device Admin is not active |
| 7 | Reboot the phone | Guardian notification returns; coach nudge rescheduled | check battery optimisation exemption |
| 8 | Install any VPN app, connect it | Protect tab shows a warning; guardian notification changes | if not, note the app in an issue (package detection list) |
| 9 | Open Instagram Reels | Pause overlay appears within one screen | check Accessibility is enabled and the disclosure was accepted |
| 10 | Open the same overlay, tap "I am done here" | Overlay disappears, app keeps working | |
| 11 | Turn Reels blocker **off** in Protect | PIN screen appears | this is a lock-sensitive action by design |
| 12 | Add `example.com` to blocked domains, then remove it | Removal asks for the PIN | |
| 13 | Urge log: tap Urge, pick a feeling, tap "I did it" | Streak increments; after-care text is warm; no network activity | |
| 14 | Tap "I slipped" | Streak resets to 0, best kept, no shaming copy | |
| 15 | Log 5+ urges over a few hours, then check Home | Coach insight appears only if confidence ≥ 0.6 | |
| 16 | Buddy phone: check the buddy row | Only a streak number (if sharing on) — nothing else | **stop and report: privacy bug** |
| 17 | Turn sharing off | Buddy sees "streak not shared" | |
| 18 | Export circle settings **without** the lock, import on a second phone | Rules and quiet hours arrive; no PIN | |
| 19 | Export **with** the lock, import on a fresh install | Same buddy PIN works (hash imported) | |
| 20 | Switch language to বাংলা, walk every screen | No English leftovers except intended bilingual coach lines | file a translation issue |
| 21 | Enable system dark mode | Every screen is readable; no white flash | |
| 22 | TalkBack on, walk the urge screen | All buttons announced with real labels | |

---

## 3. Device-specific notes

### Private DNS writes

Android's `private_dns` setting is readable through `Settings.Global` on every tested device, but
**writing** it varies:

| Device family | Behaviour |
|---|---|
| Pixel / AOSP | write succeeds |
| Samsung One UI | write usually succeeds; check the state after 2 s |
| Xiaomi / MIUI / HyperOS | write may be refused → app opens Settings; user (or buddy) sets it by hand |
| OnePlus / OPPO / vivo | usually refused → Settings path |
| Stock Android Go | succeeds on most builds |

The app is designed for either outcome: if the write fails it says so plainly and deep-links to
Private DNS settings. That is not a bug; it is Android's security model.

### Accessibility service survival

| OEM | Behaviour | Mitigation |
|---|---|---|
| Xiaomi / MIUI | may disable accessibility after "battery saver" | Battery → No restrictions; Autostart on |
| Huawei / EMUI | aggressive kill | Protected apps list |
| Samsung | usually fine | Battery → Unrestricted |
| OnePlus | kills "power saving" apps | Battery optimisation → Don't optimise |

### Device Admin

Some OEMs add their own confirmation screens. Some corporate device policies (a work profile)
prevent activation entirely. If Device Admin cannot be activated, the rest of the app still works;
uninstall protection is simply weaker, and the app says so rather than pretending.

---

## 4. Privacy checks on a real install

```bash
# 1. Confirm no INTERNET permission on the installed APK
adb shell dumpsys package com.safecircle | grep -i internet   # expect: nothing
aapt2 dump permissions app/build/outputs/apk/debug/app-debug.apk

# 2. Confirm the app has no open sockets while running
adb shell "cat /proc/net/tcp | wc -l"     # before/after launch should be unchanged
# (a rigorous version uses `tcpdump` on a rooted test device)

# 3. Watch logcat while using the urge flow — nothing should be logged with content
adb logcat -s SafeCircle:* | grep -v "^$"

# 4. Inspect the database (debug build on a rooted device or emulator)
adb shell run-as com.safecircle.debug ls databases/
# and confirm buddy_pin contains hash_hex / salt_hex, never a plaintext column
```

---

## 5. Accessibility and language checks

- [ ] Every interactive element ≥ 56 dp (the urge CTA is 104 dp).
- [ ] Contrast ≥ 4.5:1 in both light and dark themes.
- [ ] No meaning conveyed by colour alone (the Reels pause says "Pause", it is not just red).
- [ ] Bengali renders conjuncts correctly on API 26 and API 35 (system font).
- [ ] Bilingual coach lines both visible in the urge moment, one above the other.
- [ ] TalkBack: focus order follows the visual order on Home, Urge, Protect.

---

## 6. Regression list before a release

- [ ] `./gradlew test assembleDebug` green
- [ ] The 22-line defeat checklist above, on at least one real device
- [ ] Upgrade install (debug → release signature aside) keeps the circle and the PIN
- [ ] Fresh install → full onboarding in under 4 minutes
- [ ] `docs/PRIVACY.md` claim-by-claim re-read against the source
- [ ] `CHANGELOG.md` updated, version bumped in `app/build.gradle.kts`
- [ ] SHA-256 of the release APK recorded in the release notes
