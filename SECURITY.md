# Security policy

SafeCircle's privacy claims are only worth what its security is worth. Thank you for checking.

## Reporting a vulnerability

**Please do not open a public issue for a security problem.**

Use GitHub's private reporting:

1. Go to the repository's **Security** tab → **Report a vulnerability**.
2. Describe the issue, the affected version or commit, and how to reproduce it.
3. Include a proof of concept if you have one, and say whether you plan to publish it.

You can expect:

| Time | What happens |
|---|---|
| within 72 hours | acknowledgement that the report arrived |
| within 7 days | an initial assessment: is it a vulnerability, what is the severity, what is the plan |
| within 30 days | a fix, a mitigation, or a public explanation of why it is not fixable in a normal app |

Credit is given in the release notes unless you prefer to stay anonymous. There is no bounty; this
is a free project with no revenue, and it would be dishonest to imply otherwise.

## What counts as a vulnerability

Anything that breaks one of the promises on the [README's "one rule"](README.md#the-one-rule) or
[`docs/PRIVACY.md`](docs/PRIVACY.md):

- Reading or recovering the buddy PIN from stored data.
- Performing a lock-sensitive action without a fresh buddy unlock.
- Resetting the failure counter or the cooldown to get unlimited attempts.
- Getting private data (urge log, notes, plan, "why") into a buddy-visible field or off the device.
- Making the app perform any network request.
- The accessibility service observing anything beyond the four allowlisted packages, or reading text.
- Extracting the PIN from a pairing QR or a circle export.

## What is *not* a vulnerability (but we still want to know)

These are documented limitations of a normal Android app, described in
[`docs/PRIVACY.md` §7](docs/PRIVACY.md#7-what-the-pin-cannot-protect-against):

- Safe mode bypassing Device Admin until reboot.
- Clearing app data via Settings removing the PIN.
- Root access, custom ROMs, or flashing the device.
- A second, unprotected device.
- Someone with the buddy's PIN doing buddy-authorised things.
- DNS filtering not covering an app that hard-codes its resolver.

If you find a *reliable* way to exploit one of those without device access, that is interesting and
we will document it more loudly.

## Secrets in the repository

There should be none. There are no API keys, no signing keystores, no model weights, no service
credentials, and no `.env` files. If you find one, report it privately rather than opening an issue;
if it is a real credential, rotate-then-report is the correct order.

## Supported versions

Only the latest release receives security fixes. This is a small project: there are no backports,
and the honest answer is "upgrade".
