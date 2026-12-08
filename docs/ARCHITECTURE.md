# Architecture

A short map, for contributors and auditors. If this file and the code disagree, the code is right —
please fix the file.

---

## Layers

```
┌──────────────────────────────────────────────────────────────┐
│ ui/         Activities + Fragments. No business rules.       │
│             One shell, four tabs, plus the 2am screens.      │
├──────────────────────────────────────────────────────────────┤
│ circle/     Pairing, QR payloads, multi-circle management.   │
│ coach/      Pattern learning, script, LLM seam, scheduling.  │
│ domain/     Micro-exercises.                                 │
├──────────────────────────────────────────────────────────────┤
│ data/       Stores over one SQLite database (no ORM).        │
│ core/       Models, DbContract, clock, settings keys, lang.  │
├──────────────────────────────────────────────────────────────┤
│ security/   PIN hashing + gate, DNS policy/enforcer,         │
│             guardian service, VPN/proxy guard, a11y shield.   │
└──────────────────────────────────────────────────────────────┘
```

Dependencies point **downwards only**. `ui` may import anything; `security` may not import `ui`.

## The two chokepoints

Almost every design rule in this project is enforced at one of two objects. Read them first.

### `security/PinGate`

The only object that can answer "may this lock-sensitive action proceed?".

- Every action name lives in `PROTECTED_ACTIONS`.
- `withBuddyUnlock(name) { ... }` refuses unless there is a fresh (< 3 min) unlock, and throws for
  an undeclared action name, so a new feature cannot bypass the gate by inventing a name.
- The rate limiter persists in the database, so force-stopping does not reset it.
- It depends on `BuddyPinStoreContract`, not on Android, so its behaviour is fully unit-tested.

### `core/DbContract` + `data/*Store`

The only description of what the app knows about a person. If a new field is needed, it appears in
`DbContract`, `DbOpenHelper.onCreate`, and a `Store` method — three places, all greppable.

## Data flow of one urge (the 2am path)

```
widget / notification / home button
        │
        ▼
UrgeMomentActivity  ── feeling tap ──▶  CoachEngine.duringUrgeSteps()
        │                                     │
        │                                CoachScript (bilingual) or LlmEngine
        ▼
  "I did it" / "It passed" / "I slipped"
        │
        ▼
  UrgeMoment.complete()  ──▶  UrgeStore.insert()
        │                 ──▶  StreakStore.increment() / resetCurrent()
        │                 ──▶  CoachSchedulerBridge.reschedule()   (tomorrow's nudge)
        ▼
  CoachScript.afterCare()  ──▶  screen
```

No step in that path touches the network. There is no network layer to touch.

## Data flow of one DNS check (the guardian)

```
GuardianService (every 60 s)
   ├─ DnsEnforcer.read()            → DnsState
   ├─ DnsPolicy.isCompliant(...)    → compliant / tampered / off
   ├─ BypassGuard.status()          → installed bypass apps + active VPN
   ├─ SmartNudges.evaluate(...)     → at most one gentle notification
   └─ GuardianNotifier.showGuardian(...)
```

Each tick is local, cheap, and idempotent. The service holds no state between ticks except what is
in the database.

## Multi-circle

- `settings.active_circle_id` selects the circle the UI speaks for.
- `circle_member` rows carry a `circle_id`; `buddy_pin` is keyed by `circle_id`.
- Streaks are keyed by member, so two circles never share a number.

## Why SQLite by hand, not Room

Room would add an annotation processor, generated classes, and a schema layer that is *not* in the
repository — the opposite of auditable. The whole data layer is ~600 lines of explicit SQL. Any
SQL-literate reader can verify what is stored in ten minutes.

## Why a package-private contract for the PIN store

`BuddyPinStoreContract` exists so `PinGate` can be tested without Android. It also documents the
exact surface the gate is allowed to use: seven methods, none of which can return the PIN.

## Testing strategy

| Layer | Tested by |
|---|---|
| Pure logic (`core`, `domain`, `coach` matcher, `security` policy) | JVM unit tests (`app/src/test`) |
| Data shape / DTO boundaries | Reflection tests (`BuddyVisibilityTest`) |
| Android integration (DNS write, admin, accessibility, camera) | Manual checklist (`docs/TESTING.md`) |
| Whole-app | A circle of two people, one evening, following `BUDDY_SETUP.md` |
