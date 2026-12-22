# Dæmon.Local

**Runs on your device. Answers to no server.**

The display name is **Dæmon.Local**; use `daemon.local` for the repository name. The hostname is a name, not a network endpoint the app connects to.

Dæmon.Local is a native Android app for bringing your own text chat GGUF and running it on the device. It also keeps a private local vault of your TXT and Markdown notes for cited answers. The Android app has no Internet permission, cloud fallback, account, telemetry or bundled model weights. The optional embedding pack is imported explicitly.

## Vault 2.0 — Android 0.7.0 / Web 0.2.0

**Useful without an LLM.** Search your own knowledge, inspect evidence, explicitly remember selected notes, and run deterministic utilities offline. Both clients support collections, text-layer PDF and code/data imports, indexed keyword search, optional local MiniLM hybrid retrieval, and grounded mode. No model weights are bundled. Read [the product guide and test evidence](docs/VAULT_2.md) for setup, safety limits and what still needs physical-device verification.

## 0.6.1 review fixes

- Runtime engine detection uses a successful JNI probe instead of checking for an extracted shared library; baseline ARM64 and x86_64 builds are identified honestly.
- Model import/load/test and context allocation share a fresh-memory safety gate. The counting test only verifies the expected answer.
- CI uses the runner's Android command-line tools directly.
- Light and dark palettes are monochrome; the interactive shark is retained.

## What is in 0.6.0 (Blorple-inspired visual redesign)

- **A calmer visual system.** The app now uses a Blorple-inspired neutral/lavender palette, deep aubergine dark theme, soft tonal surfaces, restrained borders, large rounded cards and sheets, dark pill calls to action, and occasional serif hero text. Layout and final colors are intentionally easy to revisit.
- **Chat rebuilt around breathing room.** A quieter header and model selector, a single-line context meter, rounded composer, serif first-run greeting, tonal user bubbles, plain assistant prose, compact source cards, and understated Copy/Share/Regenerate chips. Markdown headings, lists, quotes, and code blocks follow the same type scale.
- **Every surface restyled.** Vault, sidebar, Models, Notes, Personas, About, Settings, dialogs, and empty states share the same cards, pills, spacing, and sentence-case labels. The sidebar keeps its search, pin, rename, delete/undo, export, and privacy controls.
- **Calmer onboarding and motion.** The five-act intro keeps its short explanations and replaces the old ram sigil with a live ASCII/Bitmap shark school. It uses soft lavender water, serif headlines, pill buttons, progress segments, Skip, and Light/Dark choice cards. Tapping open water leaves a ripple and draws the shark; tapping the shark sends it darting with bubbles and a soft haptic.
- **Interactive shark in chat.** The empty chat is open water: a 1,280-sample shark wanders, banks, and trails glyph ripples over a micro-dot field. Once a conversation begins it settles to a faint 13% ghost and stops taking input, so prose stays calm and legible. Light mode renders Bayer-halftone squares and ASCII edges; Dark mode adds tiered ASCII bloom. The scene pauses for the system animation setting and runs at a restrained 30fps.
- **New-install default.** Fresh installs and reset flows start in the neutral Light theme (`AppTheme.BITMAP` internally); Dark is available from onboarding and the sidebar. Existing saved theme choices are unchanged.
- **Version and checks.** Version `0.6.0` (versionCode 8). All 60 JVM unit tests pass, and the debug APK still requests no `INTERNET` or storage permission. Illustrative previews are in `docs/redesign-v0.6.0/`; see `docs/VERIFICATION.md` for build details and `docs/DEVICE_TEST.md` for on-phone checks.

## Browser sprint (0.1.0)

The sibling [web application](web/README.md) lives in the web directory and runs actual GGUF inference in the browser, using WebAssembly or an available WebGPU adapter. It shares the monochrome shark interaction, local chat, and TXT/Markdown vault philosophy. Browser storage and hardware differ; see the verification limits and remaining parity work in its README.

## What is in 0.5.1 (private vault + cited local retrieval)

- **Private vault.** Import `.txt`, `.md`, or `.markdown` files from Android's file picker into app-private storage. Limits are 2 MB per file, 32 documents, and 4,000,000 characters total. UTF-8 text only; empty, NUL/binary, oversized, over-limit, and unsupported files are refused. No storage permission is requested.
- **Chunking and ranking.** Markdown splits by heading path with fenced code blocks ignored for headings; TXT is treated as one section. Passages target 1,500 characters with 180-character overlap. Retrieval runs locally with BM25+ (`k1 = 1.2`, `b = 0.75`), Unicode and CJK-bigram tokens, and MMR (`λ = 0.7`) to avoid near-duplicate passages. Up to four passages scoring at least 0.08 are kept.
- **Bounded, cited answers.** Retrieved excerpts are budgeted at 65% of the active context-token count in characters, clamped to 650–5,200 characters, and injected as untrusted reference data in the system prompt. Replies are asked to cite `[Source N]`; each stored reply keeps the filename, section, chunk index, and quoted excerpt. Tap a source chip under a reply to inspect it. Citations survive restarts, Copy, Share, single-chat export, and Export all.
- **Local only, no embeddings.** Retrieval runs on the phone with no embedding model, vector database, download, or new permission. PDF, Office files, images, OCR, and vector search are not supported. Deleting a document removes its future retrieval while old replies retain their stored excerpts; **Wipe all local data** clears the vault too.
- **Tests.** 55 JVM tests pass, including 9 `VaultTest` cases for section chunking and overlap, fenced headings, BM25+ ranking, accents/CJK, MMR diversity, context budgeting, prompt augmentation, citation export, and diagnostics counts. Blorple BM25+/MMR reference attribution is in `THIRD_PARTY_NOTICES.md`.

## What was in 0.5.0 (trusted catalog + header-based fit)

- **Pinned starter catalog.** The Models sheet lists 11 curated GGUF starter links with pinned file sizes, SHA-256 digests, licenses, repositories, quantization, and companion vision-projector metadata. Five featured-first entries show by default; **Show all 11 pinned models** expands the list. The app still cannot download anything: copy a link or open the Hugging Face page in your browser. The two vision entries are listed for reference, but image input is not supported in this build.
- **Import hash check.** While copying a GGUF into private storage, the app computes its SHA-256 and compares it with the pinned digest for that filename. Library and starter rows report **SHA-256 verified**, **SHA-256 mismatch**, **SHA-256 not recorded** (older imports), or **No pinned hash** (custom files). A mismatch is a warning, not a silent rejection; the on-device test is still the proof.
- **GGUF header metadata.** On import, the app reads the leading GGUF v2/v3 header without touching tensor weights: architecture, name, layer count, embedding size, attention/KV head counts, declared context length, sliding window, and vocab count. The library shows the parsed summary; suggested context respects the declared limit; older imports without stored headers use the existing fallback.
- **Runtime memory estimate.** Fit now uses a conservative weights + KV cache + compute-buffer calculation when the header is available, including sliding-window caps and F16/Q8_0/Q4_0 KV element sizes. It reports a RAM verdict (Fits comfortably / Tight fit / High memory risk / Exceeds safe RAM / Unmeasured RAM) and safe budget, blocks on overflow, and keeps the previous filename/size heuristic when no header was recorded.
- **Tests and notices.** 46 JVM tests pass (10 new `GgufTest` cases). Ported Blorple metadata and algorithms are credited in `THIRD_PARTY_NOTICES.md` with the MIT notice and per-model licenses. The APK still declares no `INTERNET` or storage permission and bundles no weights.

## What was in 0.4.0

- **Settings sheet.** Open it from the sidebar. Toggle **Screen privacy** (Android's secure-window flag blocks screenshots and screen recording of the app), **Copy diagnostics** (readings, engine, plan, test results, and counts — no chats, prompts, or note text), and **Wipe all local data** behind a confirmation. The sheet shows the version and the no-cloud statement.
- **Drafts, rename, undo.** Typing is saved as a per-chat draft and restored after leaving or restarting; sending clears it. Chats can be renamed, and deleting one shows a 7-second **Undo**.
- **Backup and sharing.** **Export all** writes a single timestamped Markdown backup of chats and notes (`daemon-local-backup-YYYYMMDD-HHmm.md`). Dæmon.Local is also a system share target for plain text: shared text opens in a new chat's draft.
- **Safer import and generation.** Importing a GGUF copies it in chunks with progress, refuses duplicates and split GGUF files, and checks free space first. During generation, available RAM is sampled; if the phone runs very low on memory the app stops and says so instead of being killed silently.
- **Power awareness.** A POWER line on the *This device* card shows thermal status and battery level/charging, and the setup advisor warns (without blocking) when the phone is thermally throttled or the battery is low.
- **Model library details.** Rows show size, detected quantization (e.g. `Q4_K_M`, `Q8_0`), and parameter profile; unrecognized files are labeled “custom GGUF”.
- **CI.** A GitHub Actions workflow runs the JVM unit tests on JDK 17.

## What was in 0.3.0

- **Adaptive setup.** The app reads the phone's real capabilities — ABI, CPU features from the kernel aux vector, cores, free RAM, free storage, GPU — and picks an engine build, a suggested model, and a context window from those readings, never from the device name. If the packaged engine's features cannot be confirmed, it says so instead of assuming. See [adaptive setup](docs/ADAPTIVE_SETUP.md).
- **Verify on this phone.** Each model gets a short fixed local test in **Models** that measures load time, first-token time, decode tok/s, and memory left, then labels it *Verified*, *Slow*, *Unstable*, or *Failed* with a plain explanation. A 4B model is recommended only after it passes; a slow 2B falls back to SmolLM2 135M. Verification results persist per file.
- **Notes and export.** A local notes sheet (add, edit, delete, search; notes also appear in sidebar search) and Markdown export of a conversation, the notes, or everything via the system file picker. No storage permission is requested.
- **Works without a model.** Chats, notes, search, personas, and export stay usable when no engine or model fits, and the app says so rather than failing silently. There is still no cloud fallback and no internet permission.
- **Animated onboarding.** Five short, swipeable acts introduce on-device inference with generated ASCII and halftone scenes (globe, vault, chip, wave) drawn from code, not images or video. The last act assembles the ram-skull sigil glyph by glyph. Tapping the scene sends ripples through it. Respects Android's “remove animations” setting.
- **Two themes.** *Ocean Dark* and *Bitmap Light*, selectable during onboarding or from the chat sidebar. The live scene, typography, and system bar icons follow the theme.
- **Personas.** Dæmon, Forge, Tutor, Draft, and Spark each set a system prompt and a sampling temperature. Pick one from the persona pill above the composer.
- **Multiple chats.** A sidebar holds every conversation with search, pin, delete, and clear. History from 0.1.x is migrated automatically to the first chat.
- **Richer replies.** Headings, lists, quotes, rules, fenced code blocks, and inline bold/italic/code/links render in place. Reasoning models get a foldable “thinking” panel that streams live and collapses when the answer starts. Every answer can be copied or regenerated.
- **Model catalog.** Suggested, in-place, and browsable GGUF entries for SmolLM2 135M Instruct and Qwen3.5 2B/4B with fit badges, copy-link buttons, and context suggestions. The app still has no internet permission: links open in your browser.
- **Sampling controls.** Top-k 40, top-p 0.90, min-p 0.05, and per-persona temperature clamped to 0–1.5 on the native side.

## What was in 0.2.0

Onboarding, two themes, personas, multiple chats, Markdown rendering, starter model cards, and the 0.2.0 sampler defaults.

## Run it

1. Install the test APK on a 64-bit ARM Android phone (Android 8.0+).
2. Put a text **Instruct** GGUF in Downloads before going offline. On the iQOO Neo 6, start with [Qwen3.5 2B Q4_K_M](https://huggingface.co/unsloth/Qwen3.5-2B-GGUF/tree/main). A smaller [SmolLM2 135M Instruct Q4_K_M](https://huggingface.co/bartowski/SmolLM2-135M-Instruct-GGUF/tree/main) is a low-cost smoke-test model, not a reasoning recommendation. Choose the text GGUF, not an `mmproj` file.
3. Turn on airplane mode. In Dæmon.Local, use **Set up a model → Import GGUF** and select the file. The Models sheet's **Pinned Starter Catalog** lists hashes and licenses for 11 starter files (open the link in a browser before going offline). Leave enough free storage for the original and the private copy.
4. When the model is ready, open **Models** and tap **Run test** to run the short on-device verification; confirm the row's SHA-256 status and parsed GGUF header, then send a prompt. Try **Stop** while text is streaming. Close and reopen the app to check chat history. You can reload your imported models from **Models** without copying them again. Open **Vault** from the sidebar to import a small TXT or Markdown file while offline, then ask a question about it and tap the source chip under the reply. Notes and Markdown export live in the sidebar and work with or without a model.
5. If a model is blocked or fails its test, the Models sheet explains why — start at **1K** context, choose a smaller quantization, or pick SmolLM2 135M. Inference is CPU-only in this version.

## Build from this repository

The first build downloads the pinned llama.cpp source archive if it is not already in `third_party/`, verifies its SHA-256, and caches it for later builds. The Kotlin app and JNI adapter are original to Dæmon.Local. SDK, Gradle and engine downloads are build-time only; the installed app does not use the network.

Requirements: JDK 17+, Android SDK platform 35 and build tools 35.0.0; NDK 28.2.13676358; CMake 3.22+, Ninja, Python 3. On a standard Android SDK installation:

```sh
export ANDROID_HOME=/path/to/Android/sdk
sdkmanager "platforms;android-35" "build-tools;35.0.0" "ndk;28.2.13676358"
./scripts/build-android.sh
```

The script obtains and verifies the pinned engine archive, compiles and strips the engine for ARM64, builds the debug APK, and runs the JVM unit tests. Set `OFFLLM_ABI=x86_64` to build the emulator ABI. Gradle fails packaging if no native engine has been built. APK output: `app/build/outputs/apk/debug/app-debug.apk`. Debug builds are for testing. Use your own release signing key before distribution.

To smoke-test the JNI bridge with real weights on a Linux or macOS development machine (JDK and C++ tools installed):

```sh
./scripts/smoke-host.sh /path/to/model.gguf
```

This invokes the same JNI source and tests both streamed bytes and cooperative cancellation. It does not replace an on-device Android test.

## Scope

- Local pick-and-copy using Android’s file picker; no broad storage permission.
- One active text model, multiple persistent conversations; model changes retain the open conversation. Imported files, chats, and preferences live in app-private storage. Load a model again after restarting.
- CPU inference, 1K/2K/4K context, live text, Stop, Copy, Regenerate, and real last-run prompt token accounting. Experimental 8K/16K modes check available memory and respect the model’s declared limit. The context rail shows how much fit and whether older turns were dropped. A free-memory check is not a guarantee against OS memory pressure.
- Local vault answers are limited to imported TXT/Markdown documents (2 MB each, 32 documents, 4 million characters) and lexical BM25+ retrieval. PDF/Office/image/OCR input, vector embeddings, and automatic memory extraction are out of scope for this build.
- No image input, additional memory, tools, MCP, background inference, or in-app model downloads. Vision projector links in the starter catalog are reference only. Chat-template and architecture support are limited to the bundled engine; loading one GGUF is not a compatibility claim for all GGUFs.
- A real reasoning-model trial on the Neo 6 remains the acceptance test. The 4B target is not advertised as supported without hardware test results. See [test protocol](docs/DEVICE_TEST.md).

## Platform boundaries

- Android runs the pinned native engine with an ABI-specific library. The default build script produces ARM64; set `OFFLLM_ABI=x86_64` for an emulator build. Both can be packaged in the same APK.
- The engine catalog also names baseline-arm64, iOS Metal, and web WebGPU/WebAssembly builds, and the setup policy already accepts those profiles, but the build script supports baseline ARM64 and x86_64 CPU engines. See [adaptive setup](docs/ADAPTIVE_SETUP.md).
- Choosing a CPU library is not the same as choosing a model. Context is capped by both the requested window and the model’s declared limit. The 8K/16K choices are experimental, not promises for a given phone.
- Model links in the catalog open your browser through a normal `VIEW` intent; the app itself holds no `INTERNET` permission and sends nothing.
- iOS and web aren't part of this Android build. A future browser or iOS version needs its own inference backend and a browser/device-specific performance check. The Android APK cannot run in a browser or on iOS.
- Readiness is decided from readings and the local verification test; model names, manufacturer, and price are never inputs to the recommendation.

## Source and licenses

The application and build scripts are separate from the upstream engine archive. The latter keeps its own MIT license, included in `third_party/llama.cpp.LICENSE`. Pinned starter-catalog metadata and the adapted GGUF header parser and memory estimator come from Blorple under the MIT license; see `THIRD_PARTY_NOTICES.md` for that notice and the per-model license table. User-imported model weights and Android/Gradle dependencies keep their respective licenses. The published application source does not yet specify an open-source license. The upstream MIT license applies to llama.cpp, and the Blorple MIT license applies to the adapted portions identified in the notices.
