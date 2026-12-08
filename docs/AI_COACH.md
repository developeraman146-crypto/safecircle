# The on-device coach

SafeCircle's coach has two parts, and it is important to be precise about which one ships in
v5.0.0.

| Part | Ships in v5.0.0? | What it is |
|---|---|---|
| **Deterministic coach** (`HeuristicCoach`) | **Yes, fully** | Pattern learning + bilingual guidance, no model file, no native code, unit tested |
| **LLM engine** (`LlmEngine` + llama.cpp + Qwen2.5-0.5B) | **No — documented seam** | The integration point and the exact recipe are below |

The app is complete and useful without the model. If the model is present, it is used; if it is
absent, slow, or returns nonsense, the deterministic coach answers and the user never sees a
spinner at 2am.

---

## 1. What the coach does today, precisely

### Learning (all on-device, all in `CoachModel.kt`)

| Question | Method | Output |
|---|---|---|
| *When* do urges come? | 24-bin minute-of-day histogram → contiguous windows, midnight-aware | `urgentWindows: List<IntRange>`, e.g. `23..1` |
| *When* should the nudge fire? | 45 minutes before the strongest window | `nudgeMinuteOfDay`, e.g. `22:15` |
| *What* triggers them? | Per-feeling slip ratio, Laplace-smoothed (prior = 3) | `triggerRisk: Map<Feeling, Double>` |
| *What* worked? | Per-action success ratio (delayed + passed over total), smoothed | `interventionSuccess`, `bestIntervention` |

Confidence rules, chosen so the coach is quiet rather than wrong:

- It says nothing about a trigger below `TRIGGER_CONFIDENCE = 0.6`.
- It requires at least 5 logged urges before claiming any pattern (`MIN_SAMPLES_FOR_PATTERN`).
- One bad night cannot brand a feeling: a single slip reads `4/7 ≈ 0.57`, below the speaking line.
  This is asserted in `CoachModelTest`.

### Behaviour

| Moment | What the user experiences |
|---|---|
| **Pre-urge** (`CoachNudgeReceiver`) | A quiet notification ~45 min before the learned window: *"Your usual time is coming up around 23:00. Your plan: splash cold water. That's it. One small step."* |
| **During** (`UrgeMomentActivity` → `CoachScript.duringUrgeSteps`) | 4–6 short steps, each 10–30 s, Bengali + English, plus a live 4-in/6-out breathing animation. The **"I did it"** button is available from the first step. |
| **After** (`CoachScript.afterCare`) | One warm line, the streak (only on success), and — if the user wrote one — their own "why", quoted back to them. Never a score. |
| **Home** (`CoachEngine.topPatternLine`) | At most one insight sentence, and only when confidence is high |

### The values question, handled carefully

The brief says the coach should use the user's own values — "safety, future wife's dignity, goals"
— as motivation. In code that is `Plan.values`: a private free-text field the user fills in
themselves, quoted **verbatim** and **only** in after-care, and never shown to a buddy. The coach
does not supply values, does not infer them, and never moralises about them. The prompt template in
`PromptBuilder` repeats those rules for the LLM case.

---

## 2. Why the 400 MB model is not in this repository

Three reasons, all of them things a person building this honestly has to weigh:

1. **Buildability.** "Build the APK from source in one command" is a core promise of Phase 1.
   A 400 MB binary blob makes the repo slow to clone, impossible to review, and impossible to
   rebuild on a modest connection.
2. **The brief's own rule.** No proprietary blobs, no binaries in the repository. Model weights are
   a binary blob by definition, and their licence is worth checking rather than assuming.
3. **Distribution.** APKs above 100 MB hit Play/sideload size ceilings and need split APKs or an
   asset-delivery pipeline. That is a project in itself, and it would be a project built on top of
   a coach that is already complete.

The alternative — ship the seam, document the recipe exactly, and let the circle that wants the
model add it — keeps every promise except "the model is in the APK", and replaces that promise with
a working coach plus a precise, reviewable next step.

---

## 3. Adding the LLM (the exact recipe)

### 3.1 Model file

| Property | Value |
|---|---|
| Model | **Qwen2.5-0.5B-Instruct** (Apache-2.0) |
| Quantisation | **Q4_K_M GGUF**, ~380–400 MB |
| Context | 1024 tokens is plenty: the coach's prompts are under 300 tokens |
| Where it lives | Outside the APK. Either (a) the user copies `qwen2.5-0.5b-instruct-q4_k_m.gguf` into `Android/data/com.safecircle/files/models/`, or (b) a future "download model" screen fetches it — which would be **the only** network use in the app and must be behind an explicit consent screen and documented in `docs/PRIVACY.md` before merge |
| Licence check | Qwen2.5 is Apache-2.0; keep `NOTICE` attribution in the model screen |

Nothing about the model is phone-specific. Do not commit it. Do not put it in `assets/`.

### 3.2 Native layer

Add `app/src/main/cpp/` with llama.cpp as a git submodule pinned to a release tag, and a single JNI
bridge:

```c
// native-lib.cpp — four functions is the whole surface
JNIEXPORT jlong  JNICALL Java_com_safecircle_coach_NativeLlama_load(JNIEnv*, jobject, jstring path, jint nCtx, jint threads);
JNIEXPORT jstring JNICALL Java_com_safecircle_coach_NativeLlama_generate(JNIEnv*, jobject, jlong ctx, jstring prompt, jint maxTokens, jfloat temp);
JNIEXPORT void    JNICALL Java_com_safecircle_coach_NativeLlama_free(JNIEnv*, jobject, jlong ctx);
```

`generate` runs the standard llama.cpp sampling loop (temperature 0.7, top-p 0.9, repeat penalty
1.1) and stops at `<|im_end|>` or `maxTokens`. Keep the sampling loop in C; return one string.

Kotlin side:

```kotlin
package com.safecircle.coach

internal object NativeLlama {
    init { System.loadLibrary("safecircle_llm") }
    external fun load(path: String, nCtx: Int, threads: Int): Long
    external fun generate(ctx: Long, prompt: String, maxTokens: Int, temp: Float): String
    external fun free(ctx: Long)
}
```

`CMakeLists.txt` builds for `arm64-v8a`, `armeabi-v7a`, `x86_64` (emulator + CI), with
`-DLLAMA_NATIVE=OFF` for reproducible cross-builds.

### 3.3 Kotlin engine

```kotlin
class LlamaCppEngine(private val modelFile: File) : LlmEngine {
    private val ctx = NativeLlama.load(modelFile.absolutePath, nCtx = 1024, threads = 4)
    override val isReady: Boolean get() = ctx != 0L
    override val modelName: String = "Qwen2.5-0.5B-Instruct Q4_K_M"
    override suspend fun complete(prompt: String, maxTokens: Int): String? =
        withContext(Dispatchers.Default) {
            NativeLlama.generate(ctx, prompt, maxTokens, 0.7f).ifBlank { null }
        }
    override fun close() { if (ctx != 0L) NativeLlama.free(ctx) }
}
```

Then wire it in one place — `MainActivity`/`SafeCircleApp` construct `CoachEngine` with
`LlamaCppEngine(...)` when the model file exists:

```kotlin
val engine: LlmEngine = ModelLocator.find(applicationContext)
    ?.let { LlamaCppEngine(it) } ?: HeuristicCoach()
CoachEngine(repo.urges, repo.plan, engine)
```

No UI changes. `CoachEngine.preUrgeNudge()` already tries the engine first and falls back to
`CoachScript` if it returns null.

### 3.4 Prompt template (already implemented in `PromptBuilder`)

```
You are a calm recovery coach inside a private phone app.
Rules:
- Never shame, guilt-trip, or moralise. Never mention sin, weakness, or willpower.
- Use short sentences. A tired person is reading this.
- Reply in both Bengali and English, clearly separated.
- Only use the plan and statistics given to you. Do not invent details about the user.
- Offer one small next step, never a lecture.
- If the user mentions self-harm or crisis, gently suggest contacting local emergency services or a trusted person.

Plan action: <when_then>
User's own reason (private, quote only if helpful): <values>
Usual urge windows (hour ranges): <windows>
Best-working action so far: <best>
Language preference: <en|bn>

Write one gentle reminder, at most 40 words, about the plan.
```

Keep the system prompt in this one constant. Reviewers must be able to diff the coach's personality
in a single file.

### 3.5 Guardrails to implement before shipping the model

- **Crisis detection.** If the user's text (in a future conversational mode) contains self-harm
  language, the coach must stop coaching and show a local crisis card with the region's helplines.
  Bengali and English patterns, in one file, unit tested.
- **Length cap.** `maxTokens` ≤ 160. A lecture at 2am is a failure.
- **Timeout.** 8 seconds, then fall back to the script. The phone may be hot; the user may be in a
  hurry.
- **No persistence of prompts.** Do not log prompts or completions; the urge log already holds what
  matters, in the user's own tap-driven format.
- **Battery honesty.** Show a small note: *"The coach uses the model on this phone. It may use more
  battery while replying."*

### 3.6 Phase 3b — voice

`TextToSpeech` with an English or Bengali voice, on-device, no network. Speak only the *current
step*, once, and never auto-play after the first time. Respect the system's "do not disturb".

---

## 4. What "done" looks like

- [ ] `./gradlew test` still passes with the engine absent (default) and present (fake engine).
- [ ] Toggling the model file off reverts to scripted guidance with no user-visible error.
- [ ] The measurement: on a mid-range phone, first token < 1.5 s and a 40-word answer < 6 s.
- [ ] A privacy review confirms the model path is local and no prompt leaves the process.
- [ ] `docs/PRIVACY.md` §4 updated to describe the model file's location and size.

Until then, the deterministic coach is the coach — and it does the three jobs the brief asked for.
