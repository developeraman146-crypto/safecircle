# Buddy setup guide

This is the two-minute version of the most important part of SafeCircle.
Print it, or read it out loud to someone — it is written to be spoken.

---

## The idea in one paragraph

You and a friend form a **circle**. Your friend picks a 4–8 digit **PIN** and types it into *your*
phone themselves. From then on, turning protection off, changing the DNS, removing uninstall
protection, or changing the PIN all require that PIN. You do not know it. That is the entire
mechanism, and it is the only reason this app works: it moves the decision out of the moment you
are least able to make it.

---

## Before you start

- Two Android phones, Android 8.0 or newer.
- SafeCircle installed on both.
- Both of you in the same room for five minutes. **This matters** — the PIN step is deliberate.
- Agree on one thing out loud: *"If you ask me for the PIN tonight, I will say no."* That sentence
  is more useful than any setting in this app.

---

## Step by step

### 1. You start the circle

Open SafeCircle → **Start a new circle**.

- Your name in the circle (e.g. *Aman*).
- Circle name (e.g. *Our circle*).

Tap Continue. A QR code appears. **It contains only your name, the circle name, and random ids.**
There is no phone number, no email, no account.

### 2. Your buddy scans it

On your buddy's phone: **Join with a QR code** → point the camera at your screen.

If the camera is broken, the same screen has a paste box — copy the `safecircle://pair/…` text and
paste it. Both phones now believe they are in the same circle.

> If the two of you are not in the same room, do this over a video call. It works, but the next
> step is much better in person.

### 3. Your buddy sets the PIN

**Hand your phone to your buddy.** The app shows a screen that says *"Your buddy sets the PIN."*

Your buddy types a PIN twice. Rules for them:

- **4 to 8 digits.** No letters, no symbols. Easy to type at 2am.
- **They must not tell you what it is.**
- **They must not write it in a note on your phone.**
- They *may* write it in their own password manager. That is the safest place for it.
- Avoid obvious choices (birthdays, `1234`, `0000`) — you will guess those.

The app stores only a scrambled fingerprint (PBKDF2-HMAC-SHA256, 210 000 iterations, random salt).
Even with the phone unlocked and the database copied out, the PIN cannot be read back.

You will see a confirmation, *"PIN saved by your buddy. You can hand the phone back now."* Take
your phone back.

### 4. Turn on protection

One tap on **Turn on protection** points Private DNS at Cloudflare for Families (or CleanBrowsing
Family — pick one, either is fine).

If Android refuses the programmatic change on your device, the app opens the exact Settings screen
and shows the resolver name to paste. This is normal on some phones and does not mean anything is
broken.

### 5. Optional, but the difference between "annoying" and "real"

| Thing | Why | How long |
|---|---|---|
| **Device Admin** | Stops uninstall without the buddy | 20 seconds |
| **Notification permission** | So "protection is off" cannot pass silently | 5 seconds |
| **Accessibility pause** | Calms the Reels/Shorts reflex | 30 seconds, reads no text |
| **Overlay permission** | Lets the pause appear over the feed | 10 seconds |
| **Battery optimisation exemption** | Stops your OEM from killing the guardian | 15 seconds |

### 6. Test it, on purpose, right now

Do all four of these **while your buddy is still with you**:

1. Open **Protect** → tap **Stop guardian**. → It must ask for the PIN. You do not have it.
2. Try to change Private DNS in Android Settings manually. → The guardian notification appears
   within a minute. (Android does not let apps block System Settings; SafeCircle makes the change
   *visible*, not impossible — see the honesty note below.)
3. Try **Settings → Apps → SafeCircle → Uninstall**. → Android shows the Device Admin warning
   first. Your buddy's PIN is what stands between you and removing it.
4. Open Instagram Reels. → The pause overlay should appear.

If any of these behaves differently, that is a bug worth reporting — see docs/TESTING.md.

---

## What your buddy can and cannot see

**Can see:**

- Your streak number — *only if you turn sharing on*.

**Cannot see, at any time, under any setting:**

- Your feelings or urge log.
- Your notes.
- Your when-then plan or your "why" text.
- Which apps or rules you changed.
- Any site, search, or browsing activity.
- When you were nudged by the coach.

The buddy screen has one number per person. The data type that crosses the phone boundary
(`BuddyLink`) genuinely has no other field — the build fails if anyone adds one.

You can also turn sharing **off** entirely, and the buddy screen will read *"streak not shared"*.
Turning it off does not weaken protection; it only stops the number moving.

---

## The honest part: what this cannot stop

Read this out loud too, because a false sense of security is worse than none.

- **Safe mode** bypasses the app until the phone restarts. The guardian re-arms on boot, and a
  router-level DNS (docs/ROUTER_SETUP.md) still covers that Wi-Fi.
- **Clearing app data** in Settings removes the PIN, because the PIN lives in that data. Android
  does not let a non-device-owner app prevent it. The app cannot lie about this, so it doesn't.
- **A second phone** is not protected. The router guide exists for exactly that reason.

What this app does is put **time, visibility and a person** between the impulse and the action.
For most people, most of the time, those three are enough. When they are not, the streak's silence
is itself information your circle can act on.

---

## Encouragement messages

In **Buddy**, both people can send a one-line message. It is stored on the receiving phone and
nowhere else. Suggested messages, because writing one is hardest when it matters:

- "Thinking of you. No need to reply."
- "Proud of you. Go to sleep."
- "Your 7-day number made my week."
- "Rough day for me too. We're both still here."

Never: "again?", "I told you", "how many times". The app will not stop you typing those, but your
buddy will remember them.

---

## If the PIN is lost

The app cannot recover it. That is not an oversight; a recoverable PIN is a PIN the user can
recover, which would break the entire rule.

The documented way back:

1. Both of you, in person, open SafeCircle.
2. **More → Export circle settings**, with **Include the lock** *unchecked*. This carries the
   blocklist and quiet hours forward.
3. Uninstall SafeCircle (Device Admin must be deactivated, which requires the buddy to be present
   and to confirm on the phone).
4. Reinstall, **Import** the settings QR, and set a **new PIN** — again typed by the buddy.

The cost is a reinstall. The benefit is that no path exists where a user can talk themselves out
of the lock at 1am.

---

## If you need to leave the circle

You are never trapped in a circle. Leaving is available in **Buddy → (**long-press the circle
name**)** in this version, or by erasing app data after a Device Admin deactivation. Leaving is
deliberately **loud**: it clears the streak you shared, and the buddy's list shows no streak
afterwards. Pairing again is always possible.

A circle is a promise between two people, not a leash. If it stops being kind, dissolve it.

---

## Choosing a buddy (short version)

- Someone who answers messages at 1am, more than someone who agrees with you most.
- Someone who will say *"no"* and then sit with you afterwards.
- Someone who does not need to know what you looked at to help you.
- If your buddy turns out to be someone who enjoys the power, leave the circle. That is allowed,
  always.

---

## For the buddy: what you signed up for

You are not a therapist, a jailer, or a reporting system. Your job is small and specific:

1. Keep the PIN. Do not give it out on the first ask.
2. Reply when they call, even if the reply is "I'm here, and I'm tired."
3. Watch the streak number and send one kind line when it moves — or when it stops.
4. When they ask for the PIN, ask one question: *"Is this the plan we made, or the moment
   talking?"*

Then decide. That decision is the product.
