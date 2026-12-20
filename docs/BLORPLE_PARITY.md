# Blorple parity map

Reference: `github.com/blorpleapp/blorple` at `main`, v1.0.68 (2026-12-17), MIT, Copyright (c) 2026 Prashant C. Cloned locally for study; not vendored into this repository.

## Reusable pieces

| Blorple source | What it does | Dæmon target | Port type | Priority |
| --- | --- | --- | --- | --- |
| `lib/services/gguf_starter_catalog.dart` (262 lines) | 11 pinned models with size, SHA-256, license, repo, filename, vision companion, featured/lite flags | `PinnedCatalog.kt`; Models sheet Starter Catalog | data | P0, done in 0.5.0 |
| `lib/services/gguf_header_parser.dart` | Reads architecture and context limit from the GGUF header | `Gguf.kt` (`GgufHeaderParser`), `ChatStore` import, `Advisor` context cap | algorithm | P0, done in 0.5.0 |
| `lib/services/memory_estimator.dart` (274 lines) | Weights + KV cache + compute-buffer estimate against device RAM | `Gguf.kt` (`RuntimeMemoryEstimator`), `Advisor.fit` | algorithm | P0, done in 0.5.0 |
| `lib/services/context_fit.dart` (101 lines) | Drops oldest turns in ~25% chunks so the kept prefix stays stable for KV-cache reuse | `ChatRules` | algorithm | P0 |
| `lib/services/bm25_scorer.dart` (47 lines) + `hybrid_retrieval_service.dart` (205 lines) | BM25+ lexical scoring and hybrid retrieval | `Vault.kt` (`VaultRetrieval`) | algorithm | P1, lexical BM25+ and MMR fallback done in 0.5.1; dense/RRF deferred |
| `lib/services/local_memory_service.dart` (359 lines) | Stored memories linked to turns | `ChatStore` | model | P1 |
| `lib/services/chat_branch_service.dart` (71 lines) | Parent/child message tree with versions | `ChatStore` | model | P1 |
| `lib/services/backup_migration_service.dart` (212 lines) | Password-derived AES-256-GCM backup with validation | `ChatStore` | format | P1 |
| `lib/services/network_gateway.dart` (196 lines) + `assets/network_policy.json` | One policy gateway, strict-offline switch, audit log | Connect flavor | design | P2 |
| `docs/DESIGN_SYSTEM.md`, `docs/PERFORMANCE.md` | Design tokens; measured-performance discipline | `docs/` | reference | P2 |

## Do not port initially

Flutter UI/widgets, remote Ollama/LM Studio/vLLM/OpenAI providers, MCP, Termux code mode, image studio, translation, SMS/contacts/calendar tools, Whisper, LiteRT-LM. These are large surfaces and several conflict with the zero-permission build.

## First milestone: v0.5a — implemented in 0.5.0

1. Added `THIRD_PARTY_NOTICES.md` with the Blorple MIT notice, ported-file list, and a per-model license table. No Blorple branding, UI, or weights were copied.
2. Added `PinnedCatalog.kt` from Blorple's catalog: **11** models (4 featured, 4 lite-eligible, 2 text-only entries with vision projectors). Each entry keeps size, SHA-256, license, repo, filename, and companion metadata. The Models sheet shows five featured-first rows by default and an expand control for all 11; vision projectors are marked as image-input unsupported in this build.
3. On import, `ChatStore.copyModel` hashes the copied bytes with a streaming SHA-256 `MessageDigest` and parses the GGUF header from the temp file before the rename. `Weight` persists `sha256` and `header`; library and starter rows show **SHA-256 verified**, **SHA-256 mismatch**, **SHA-256 not recorded**, or **No pinned hash**. A mismatch is shown as a warning, not a silent import failure; the native load/test remains the proof.
4. `GgufHeaderParser` reads GGUF v2/v3 metadata (architecture, name, layers, embedding, head counts, KV heads, context length, sliding window, vocab count, head-dim override) without touching tensor data, bounded to the first 2 MB. `Advisor.suggestContext` caps suggested context at the header's declared `context_length`.
5. `RuntimeMemoryEstimator` follows Blorple's weights + KV cache + compute-buffer math, sliding-window cap, KV cache element sizes (F16/Q8_0/Q4_0), memory tiers, safe budget, and verdict thresholds. `Advisor.fit` uses the header-aware estimate when a header exists: an overflow verdict or peak above available RAM − 64 MB blocks, and the RAM verdict drives the tight flag. Without a readable header the previous file-size heuristic stays as the fallback. Catalog and library cards show the memory verdict; the native engine's load/test still decides what actually runs.
6. Acceptance: 10 new JVM tests in `GgufTest.kt` cover the 11 pinned entries, hash statuses and SHA-256 formatting, parser valid/invalid/truncated/oversized-array cases, estimator geometry/sliding/quantization/fallback/tiers/verdicts, and Advisor fit/context/recommend integration. The flagship APK still declares no `INTERNET` permission and bundles no model weights.

Not automated in this environment: importing a real pinned model through Android's picker, verifying a real SHA-256 against Hugging Face, and seeing the resulting header/memory/verdict lines on a phone. Those remain in `docs/DEVICE_TEST.md`.

## Second milestone: v0.5b — implemented in 0.5.1 (lexical phase)

1. Added `Vault.kt`: `VaultChunker` splits Markdown by heading path (ignoring headings inside fenced code) and treats TXT as one section, producing 1,500-character target passages with 180-character overlap. Limits are 2 MB per file, 32 documents, and 4,000,000 characters.
2. Ported the BM25+ scoring shape from Blorple's `bm25_scorer.dart`/`hybrid_retrieval_service.dart`: `k1 = 1.2`, `b = 0.75`, normalized `1 - exp(-score)`, Unicode `[\p{L}\p{N}]+` tokens with CJK bigrams and a small English stopword list. Added the Jaccard MMR fallback (`λ = 0.7`) over top candidates; no embeddings or RRF are used in this lexical phase.
3. `ChatStore` imports UTF-8 TXT/Markdown into app-private storage, persists per-document chunks as JSON, lazily caches chunks, and deletes/wipes index files. Retrieval runs before prompt assembly; `ChatRules.promptFor` appends a bounded, untrusted-reference excerpt block (65% of context tokens in characters, clamped 650–5,200) and asks for `[Source N]` citations.
4. `Entry` stores source metadata with each assistant reply so citations survive restarts and exports. `VaultUi` adds the sidebar/pill sheet, document list, deletion confirmation, and tappable source chips; Copy/Share and Markdown exports append source blocks; diagnostics reports document/passage counts.
5. Acceptance: 9 new `VaultTest` cases (55 JVM tests total) cover chunking, fences/TXT, BM25+ relevance, no-result/stopword queries, accents/CJK, MMR diversity, budget truncation, prompt augmentation, citation exports, and diagnostics. Device acceptance is listed in `docs/DEVICE_TEST.md`.

Not in this phase: PDF/Office/image/OCR ingestion, embedding models, vector search, RRF hybrid ranking, encrypted vault storage, biometric lock, and automatic memory extraction. Those remain deferred until an embedding/memory runtime is justified.

## Next milestones

- **v0.5b follow-up — dense memory:** PDF text extraction, embeddings + RRF (`k = 60`) when an embedding runtime/model is justified, and a curated memory inspector with source links.
- **v0.5c — vault hardening:** encrypted backup/restore, biometric lock, screen privacy integration.
- **v0.5d — chat parity:** branching, message edit, tags, folders, prompt library, cross-chat search.
- **v0.5e — Connect:** separate flavor with model search/download/resume and the network policy gateway.

## Licensing rules

- Include the Blorple MIT copyright and permission notice for any copied data or algorithm.
- Keep each model's own license visible; do not imply the app license covers model weights.
- Do not copy Blorple branding, logos, screenshots, or model assets.
- Dæmon's own license is still unspecified; MIT would keep reuse and attribution simple.
