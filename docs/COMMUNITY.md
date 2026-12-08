# Community

SafeCircle is meant to be used by circles that have never met each other, and to be readable by
anyone who wants to check it. This page is the front door to both.

---

## How a circle works

A **circle** is one to three people who have agreed to hold each other's back. It is the only unit
in the app:

- **Independent.** Each circle has its own buddies, its own PIN, its own rules. Two circles on the
  same phone do not see each other.
- **Mutual.** Everyone in a circle holds a PIN for someone, and someone holds theirs.
- **Small on purpose.** Two or three people. The app is designed for people who know each other,
  not for communities, teams, or followers.
- **Local.** Circles have no server, no directory, and no discovery. You pair by showing a QR code
  in person. If you cannot be in the same room, use a video call.
- **Endable.** A circle can be dissolved. Nobody is trapped. (See
  [BUDDY_SETUP.md](BUDDY_SETUP.md#if-you-need-to-leave-the-circle).)

### What a circle shares

One number per person: the streak. And only if the person turns sharing on. Everything else — the
urge log, the feelings, the notes, the plan, the "why" — never leaves the phone it was written on.

### What a circle does not have

- No group chat. (Your circle already has one; keep using it.)
- No leaderboard, no ranks, no "who is doing better".
- No admin. Nobody can kick anybody.
- No reporting. You cannot send your buddy a screenshot of someone else's lapse, because there is
  no such feature.

---

## Starting your own circle (checklist)

1. Pick one person who answers at 1am more than one who agrees with you most.
2. Install SafeCircle on both phones (build it — see the README).
3. Follow [docs/BUDDY_SETUP.md](BUDDY_SETUP.md). Hand the phone over for the PIN step.
4. Decide the three settings together, out loud:
   - when sharing is on,
   - what the default when-then action is,
   - what the buddy does when asked for the PIN.
5. Set the router DNS if you share a home ([docs/ROUTER_SETUP.md](ROUTER_SETUP.md)).
6. Test the lock **before** you need it. Try to turn protection off. You shouldn't be able to.
7. Add one encouragement line each, so the inbox isn't empty on day one.

Then let it be boring. Boring is the goal.

---

## Stories (anonymous, opt-in only)

> **Why this section is mostly empty:** these are the only stories that exist — ones people
> deliberately sent in. No story is ever collected automatically, and no usage data, streak, or
> message is ever used to write one. If you want to add yours, see below.

### "The 1am test" — a circle of two, Dhaka

> We set it up on a Friday and tested it that night. He tried to turn the DNS off, got the PIN
> screen, and just sat there looking at it. Then he laughed. "It's actually locked." Two weeks
> later he told me that screen is the only thing that has ever worked, because it isn't a
> rule — it's me standing there.

### "I never used the PIN" — anonymous

> My buddy has the PIN. I've asked for it zero times in four months. Knowing I *could* ask, and
> that he would say "let's talk first", changed what the asking felt like. I don't think the app
> blocked a single thing for me. I think it moved the argument.

### To submit yours

1. Write it in your own words, in Bengali or English, under 200 words.
2. Make sure nobody is identifiable — no names, no cities you wouldn't want known, no
   identifying details about your buddy.
3. Open a pull request adding it under a heading like `### "Your title" — a circle of two` in this
   section.
4. Maintainers will only edit for length and spelling. You can withdraw it at any time by opening
   a PR that removes it, no questions asked.

By submitting you agree the text is published under the repository's MIT licence. Do not include
anything you would regret a future employer reading; anonymity is a courtesy, not a guarantee.

---

## FAQ

**Do I need a Google account?**
No. No account of any kind. There is no server to have an account on.

**Do the two phones need to be online together?**
No. Pairing exchanges a QR code, and the streak sharing happens whenever both phones are in the
same circle and sharing is on. Nothing needs a server.

**Can one phone be in two circles?**
Yes — each circle is independent, with its own buddies, PIN and rules. Most people need one.

**What if my buddy is on iPhone?**
There is no iOS app in v5.0.0. The buddy system needs both people to have SafeCircle. (An iOS
client is a welcome contribution; the pairing payload is plain JSON and documented in
`circle/Pairing.kt`.)

**Can I use this in a language you don't ship?**
Yes — add one file (`values-<code>/strings.xml`) and open a PR. It takes an afternoon and it is
the single most useful thing most people can contribute. See CONTRIBUTING.md.

**Is there a Discord / Matrix / mailing list?**
No, and that is deliberate. A community hub would be a place where a private struggle becomes a
public identity. Use the GitHub issues for the *project*, and your own group chat for your circle.

**Can I use this for a group of 20 friends?**
Technically it would work; socially it would fail. The buddy model depends on everyone knowing
everyone. Two or three is the design.

**Someone forked it to add reporting and remote admin. Is that SafeCircle?**
No. MIT means we cannot stop forks, and the [PRIVACY.md](PRIVACY.md) threat model says plainly what
this project refuses to build. Check what you installed: the manifest, the dependencies, and the
six commands in PRIVACY.md §9.

**How do I uninstall safely?**
Deactivate Device Admin first (buddy present), then uninstall. Or export the circle settings
QR without the lock, so a future reinstall starts with your rules intact.

**I found a security issue.**
Please read [SECURITY.md](../SECURITY.md) and report it privately, not in a public issue.

---

## The one social rule

SafeCircle works because the buddy is a *friend*, not a warden. If your circle ever starts to feel
like surveillance — if someone is checking, demanding, or keeping score — the app is being used
against its own design. Talk to them, or leave the circle. The app will still be here.

The streak is a number. The friendship is the feature.
