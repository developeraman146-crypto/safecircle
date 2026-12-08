# Why SafeCircle looks like this

Most blockers fail for the same reason: they are designed to be defeated by the person using
them, because their real customer is a worried parent, an employer, or a subscription. The
person who needs help is the *user* of a tool whose success is measured by how hard it is to
escape.

This project starts from the opposite end.

## The one design decision everything else follows from

**The person being protected never holds the key.**

Not "the PIN is hard to find". Not "there is a support flow". There is no path in this app,
by design, by test, and by database schema, through which the user can read, reset, or
remove their own lock. The PIN is chosen by a friend, on the friend's initiative, during a
five-minute conversation the app deliberately makes a little awkward.

Everything else is downstream of that:

| Because the user doesn't hold the key… | …the app can afford to be gentle |
|---|---|
| It can't be a punishment (the user cannot be "caught") | Copy can be warm, and the urge screen can offer a breath instead of a warning |
| Failure isn't hidden (there is nothing to hide from) | The streak resets quietly, keeps the personal best, and says one kind sentence |
| The buddy has to be a real person | The app never needs an admin, a dashboard, a report, or a leaderboard |
| The lock has to be legible | Every protected action states its name in `PinGate.PROTECTED_ACTIONS`, so a reviewer can list them |

## Why there is no server

A server would make several features easier: remote buddy checks, sync across phones,
"share with a group", push nudges. It would also make every privacy claim a *policy* instead
of a *fact*.

Without one, the strongest claims in this project are enforced by the operating system:

- the app has no `INTERNET` permission, so it **cannot** send anything anywhere;
- the database is in the app's private directory, so other apps cannot read it;
- the coach runs in-process, so a prompt cannot be uploaded even if someone tried.

That is a much better class of promise. It is also why the app has no analytics: adding a
single crash reporter would require adding the network permission, and the whole "it cannot
phone home" argument would collapse into "we promise it doesn't".

## Why the blocker is boring on purpose

The urge screen is the product. It is openable from a widget, a notification, and the home
screen, it shows six feeling chips with no typing required, and its big button says "I did
it". It does not show a graph of your failures, a red streak, or a score — those make a bad
moment worse and are the fastest way to turn an ally into an accuser.

The 30-second exercise and the when-then plan exist because "don't do it" is not an
instruction a person can follow; "walk to the kitchen and splash cold water on your face" is.

## Why the coach is honest about itself

`docs/AI_COACH.md` says plainly which half of the coach ships and which does not. The
deterministic half does the three things the brief asked for — learns when, learns what
worked, and speaks in both languages. The model half is a documented seam with a recipe,
because shipping 400 MB of weights into a repository whose promise is "audit me in an
afternoon" would be a contradiction.

A smaller thing that works beats a bigger thing that is a demo.

## What would make this project fail

- Someone adds network access "just for updates".
- Someone adds a "buddy dashboard" with more than a number, because it is useful.
- Someone adds a way for the user to reset the PIN, because someone asked.
- Someone makes the copy shaming again because it "works better".

Every one of those is a reasonable-sounding request. The non-negotiables in
[CONTRIBUTING.md](../CONTRIBUTING.md) exist because they are the requests that will come.
