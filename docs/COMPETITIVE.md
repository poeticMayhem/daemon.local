# Competitive position and USP

## Positioning

Offline is a **capability**, not the product identity. Dæmon should be judged first on what it can do and how well it does it; the absence of network access is a property users can verify, not the headline.

**USP:** *The self-tuning personal AI workspace — it measures your phone, runs the best model it can, and remembers your documents.*

## Reference check: Blorple (v1.0.68, December 2026)

Blorple (formerly PocketLLM Lite, renamed 2026-12-02) is the closest and strongest reference. It is MIT-licensed, Flutter-based, production-signed, Android 7+, and ships arm64-v8a, x86_64, and remote-only armeabi-v7a builds.

What it already has:

- **Runtimes:** GGUF via llama.cpp (`llamadart`), LiteRT-LM (`.litertlm`), legacy Cactus, and remote Ollama / LM Studio / vLLM / OpenAI-compatible servers.
- **Models:** SHA-256-pinned starter store, Hugging Face search, resumable hash-verified downloads, local `.gguf` import, GGUF-header fit check, context summarization, crash-safe context fallback, memory-pressure unload.
- **Chat:** streaming, reasoning, branching, inline edit, starred messages, tags, search, pin/archive, export, personas, skills (`SKILL.md`), prompt templates, Character Card import, prompt lab, A/B model comparison, share-in, widget/tile/shortcuts, six UI languages.
- **Memory:** PDF/TXT/Markdown/CSV import, hybrid BM25 + vector retrieval with citations, local memories, rolling summaries, encrypted AES-256-GCM `.pllm` backups.
- **Media:** Whisper dictation/transcription, TTS, vision attachments, 59-language translation, on-device Stable Diffusion image studio, background removal.
- **Tools:** calculator, telemetry, notes/reminders, knowledge base, clipboard, calendar, contacts, SMS, timers, maps/dialer, web search/read, MCP servers, fast tool router, per-tool auto/ask/off.
- **Developer:** local OpenAI-compatible server, Termux code agents, network audit log, activity/error logs, benchmark.
- **Trust:** MIT, no account/ads/analytics, Strict Offline app-level switch, encrypted backups, accessibility and privacy regression tests.

It declares `INTERNET`, network state, microphone, camera, calendar, contacts, SMS, alarm, notifications, boot, foreground-service, and install-packages permissions, requested on demand. It is local-first, not network-free; Strict Offline is an application policy, not an OS-level absence of network access.

## What this changes

Blorple invalidates “auditable offline” as a unique USP: it already pairs MIT code, no analytics, and a strict-offline switch with far broader capability. Dæmon cannot win by copying the whole surface; Blorple has a large head start.

Dæmon's remaining structural advantages:

- **No `INTERNET` permission at all** (only AndroidX's internal receiver permission). This is stronger than an app-level switch and can be verified with `aapt`.
- **Native Kotlin/Compose**, a 16 MB APK, and low overhead versus an 82 MB Flutter app.
- **Measured verification** (`Test` in Models) that gates recommendations; Blorple's fit check is heuristic and its benchmark is manual.
- **Calm, opinionated UX** versus Blorple's power-tool density.
- **Durability details**: per-chat drafts, rename, undo delete, wipe-all, screen privacy.

Dæmon is behind on nearly every capability axis: no model store/downloads, no RAG, no voice/vision/translation, no tools/MCP, no remote servers, no branching/tags/prompt library, no LiteRT-LM, no local API, no localization, debug-signed only, no public distribution.

## Viable lanes

1. **Self-tuning performance app.** Own measurement-gated auto-tuning: Device Doctor, per-model profiles, thread/context tuning, thermal-aware scheduling, shareable scores. Offline is a property; speed and fit are the pitch.
2. **Private document vault.** Own encrypted local memory: cited RAG, biometric lock, screen privacy, zero permissions, portable encrypted backups. Blorple has RAG and encrypted backups but a much larger permission surface.
3. **Calm local AI for non-experts.** Own zero-config simplicity: one recommended model, guided setup, no remote/tool complexity. Competes on UX, not breadth.
4. **Full parity.** Match Blorple feature-for-feature. High cost, low differentiation, and likely a permanent follower position.

**Recommendation:** lane 1 + lane 2 — *the self-tuning private vault*. Parity on the core jobs (models, chat, performance, memory), then win on measured tuning plus hardened local memory. Do not chase the full Blorple surface.


## Pillars

1. **Adaptive performance.** Device Doctor benchmark, auto-tuned threads/context/GPU offload, and recommendations gated by measured results rather than model names.
2. **Personal memory.** Offline retrieval over notes, Markdown, and text/PDF imports with citations; an encrypted vault and biometric lock.
3. **Frictionless models.** A Connect build or companion for browsing/downloading/resuming models, with the flagship remaining import-only.
4. **Workspace UX.** Branching/editing, folders and tags, cross-chat search, prompt library, and durable drafts/backups.
5. **Privacy as a feature, not the pitch.** No account, no telemetry, no cloud fallback; screen privacy and a verifiable privacy report, presented alongside capability.

## Parity matrix (targets)

Competitor cells are intentionally marked *verify* until each reference is installed and checked; this table is a target spec, not a claim about other apps.

| Capability | Dæmon 0.4 | v0.5 target | v1.0 target | Reference to verify |
| --- | --- | --- | --- | --- |
| GGUF runtime | llama.cpp CPU, arm64 | broader arch support, flash attention, KV-cache quant | speculative decoding | PocketPal, ChatterUI |
| Acceleration | CPU only | Vulkan GPU offload + CPU fallback | auto-selected backend | MLC Chat, PocketPal |
| Model management | import + private copy | storage manager, resume, quant guidance | in-app download (Connect) | PocketPal, Layla |
| Chat UX | multi-chat, pin, rename, undo | edit/branch, folders/tags, cross-chat search | prompt library, TTS | ChatterUI, Enchanted |
| Memory/RAG | notes only | note search; import text/MD | citations, PDF import, embeddings | Private LLM, Layla |
| Security | screen privacy, wipe | encrypted vault, biometric lock | encrypted backup/restore | Private LLM |
| Multimodal | none | none | vision via `mmproj` | MLC Chat, PocketPal |
| Tools | none | none | on-device tools with visible plans | Enchanted (remote tools) |
| Distribution | debug APK | signed release, F-Droid/IzzyOnDroid | Play Store | — |

## Gap list, ordered by leverage

1. **P0 — credibility:** open-source license, release signing, reproducible build, Privacy Proof screen, F-Droid listing.
2. **P0 — parity:** Vulkan/CPU auto-tune; model download path (Connect); chat branching and folders; prompt library.
3. **P1 — differentiation:** offline RAG with citations; encrypted vault and biometric lock; vision.
4. **P2 — expansion:** local tools, TTS, broader model support.

## Proposed v0.5 scope

- Signed release build, license, F-Droid metadata, Privacy Proof screen.
- Runtime auto-tune (threads/context) with a reproducible Device Doctor score.
- Chat edit/branch, folders/tags, cross-chat search, prompt library.
- Connect flavor spike: model browser/download/resume behind a separate manifest.

Acceptance: parity features work on the iQOO Neo 6; Device Doctor results are reproducible; flagship still declares no `INTERNET` permission; F-Droid build passes.

## Open questions

- Confirm the reference set (default: PocketPal, ChatterUI, Layla).
- Confirm the two-artifact network model (flagship strict, Connect separate).
- Distribution priority: F-Droid first, then Play.
