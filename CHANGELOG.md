# Changelog

## 0.4.0 (durability + awareness)

- **Settings sheet.** Screen privacy toggle (Android `FLAG_SECURE`, blocks screenshots and screen recording of the app), **Copy diagnostics** (device readings, engine, plan, model test results, counts — no chats, prompts, or note text), and **Wipe all local data** with confirmation. Version and no-cloud/no-internet statement are shown.
- **Durability.** Per-chat drafts are saved while typing (debounced) and cleared after sending. Chats can be renamed. Deleting a chat offers a 7-second **Undo**. **Export all** writes one Markdown backup named `daemon-local-backup-YYYYMMDD-HHmm.md` containing chats and notes via the system file picker.
- **Share into the app.** Dæmon.Local appears as a `text/plain` share target; shared text opens in a new chat's draft. The activity is `singleTop`, so sharing while the app is open reuses it.
- **Safer import.** Copying an imported GGUF now reports progress (32 MB chunks), refuses duplicate files (same name and size), refuses split GGUF files with a clear explanation, and checks free space before copying. Files are copied into private storage in resumable chunks rather than one large buffer.
- **Generation RAM guard.** While generating, available RAM is sampled every 1.5 s; if Android reports low memory or free RAM falls into the 1–191 MB band, generation stops and the app explains that the phone ran low on memory instead of letting the process be killed silently.
- **Power awareness.** `AndroidProbe.power` reads thermal status (API 29+) and battery level/charging. The *This device* card shows a POWER line, and the recommendation adds non-blocking warnings for severe/critical/emergency/shutdown thermal states and low battery (1–14%, not charging).
- **Model library details.** Imported model rows show size, quantization (detected from the filename, e.g. `Q4_K_M`, `Q8_0`, `IQ3_XS`), parameter profile, and fall back to “custom GGUF” for unrecognized names. The Models sheet header summarizes model count and total size.
- **CI.** GitHub Actions workflow runs the pure-Kotlin JVM tests on JDK 17 without building the native engine (native packaging check now runs on the native-lib merge task instead of `preBuild`).
- **Tests.** 36 JVM tests pass: added quantization/split-file detection, thermal/battery warnings, diagnostics content, and backup filename cases to `SetupTest`.

## 0.3.0 (adaptive setup, notes, export)

- Adaptive setup: device readings (ABI, CPU features, cores, RAM, storage, GPU), engine catalog, model catalog, context suggestion, fit checks, local verification test with verdicts, recommendation policy.
- Notes sheet with add/edit/delete/search, sidebar note hits, Markdown export of a chat, notes, or all chats, and graceful degradation without a model.
- Animated onboarding, Ocean Dark / Bitmap Light themes, personas, multi-chat, Markdown rendering, sampler controls (top-k 40, top-p 0.90, min-p 0.05).

## 0.2.0

Onboarding, two themes, personas, multiple chats, Markdown rendering, starter model cards, and sampler defaults.

## 0.1.1

Initial Android baseline: local GGUF import, native llama.cpp bridge, streaming chat, context meter, Stop, and on-device inference without network permissions.
