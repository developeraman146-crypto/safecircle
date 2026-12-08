## What user moment does this improve?

<!-- One or two sentences, in user language. "At 2am, the urge screen needs two taps to reach the feeling grid." -->

## What it changes

<!-- Bullet points. Link the issue: Fixes #123 -->

## Privacy surface

<!--
  Answer all three, even if the answer is "none".
  1. Does this add or change any permission, dependency, or stored field?
  2. Does any new field cross the phone boundary (anything reachable from BuddyLink / BuddyRow)?
  3. Did you update docs/PRIVACY.md and the table in core/DbContract.kt if so?
-->

## How did you test it?

- [ ] `./gradlew test` passes (all 48)
- [ ] `./gradlew assembleDebug` passes
- [ ] Tested on a real device (model / Android version): 
- [ ] Relevant lines of `docs/TESTING.md` checklist run: 

## Checklist

- [ ] No network permission or network code added
- [ ] No shaming language in any new string
- [ ] New user-facing strings added to `values/strings.xml` **and** `values-bn/strings.xml`
- [ ] Any new lock-sensitive action is declared in `PinGate.PROTECTED_ACTIONS`
- [ ] A test was added or updated for the behaviour change
- [ ] `CHANGELOG.md` updated
