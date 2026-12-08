# Translations

SafeCircle ships English and Bengali. Every other language is a contribution waiting to happen, and
it takes one file.

## Status

| Language | Code | Strings | Reviewed by | Since |
|---|---|---|---|---|
| English | `en` | 284/284 | maintainers | 5.0.0 |
| Bengali | `bn` | 284/284 | maintainer (non-native — **native review wanted**) | 5.0.0 |

## How to add one

```bash
mkdir -p app/src/main/res/values-hi
cp app/src/main/res/values/strings.xml app/src/main/res/values-hi/strings.xml
# translate the values, keep the names
./gradlew test assembleDebug      # missing keys fall back to English
```

Then open a PR that adds a row to the table above.

## What needs care

- **The coach script** (`coach/CoachScript.kt`) is prose, not UI labels. It must be *spoken*, short,
  and kind. A native speaker rewriting it in their own words is more valuable than a literal
  translation.
- **The six feeling chips** (`urge_bored` … `urge_sad`) must stay one or two words, or the grid
  breaks.
- **Buttons** ("I did it", "Call my buddy") are part of the core bilingual promise — keep the
  English/Bengali pair visible together where the design calls for it.
- **Right-to-left**: check Home and the urge screen in Arabic/Urdu; icon rotation is handled by
  `supportsRtl`, but the QR screen and the breathing animation need a look.

## Placeholder rules

- `%1$s`, `%1$d` must survive translation, and may be reordered using `%2$s`-style positional
  markers if your grammar needs it.
- Never translate a `name=` attribute.
- Never translate "SafeCircle" (the product name) or DNS hostnames.
