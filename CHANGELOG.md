# Changelog

## 0.6.1 (independent review)

- Fix engine probing, compatible fallback, execution memory guards, verification correctness, SDK CI setup, monochrome palettes, and the shark text-drawing startup crash.
- Genuine offline web inference remains a required next milestone; see the roadmap.


## 0.5.1 (private vault + cited local retrieval; milestone v0.5b)

- **Private document vault.** The sidebar and a status pill open a Vault sheet for importing UTF-8 `.txt`, `.md`, and `.markdown` files through the system picker into app-private storage. Limits are 2 MB per file, 32 documents, and 4,000,000 total characters; empty, binary/NUL, oversized, over-limit, and unsupported files are rejected with plain errors. Documents are listed with size, section/chunk counts, and deletion behind confirmation. No storage permission is requested.
- **Section-aware chunking.** `Vault.kt` adds `VaultChunker`: Markdown splits on heading paths (keeping code fences intact so `#` comments inside code are not headings), TXT is one section, passages target 1,500 characters with 180-character overlap, and chunk metadata keeps document id, filename, section, and index.
- **Local BM25+ retrieval and MMR.** `VaultRetrieval` tokenizes Unicode letters/numbers plus CJK bigrams, removes a small English stopword list, scores with BM25+ (`k1 = 1.2`, `b = 0.75`) normalized as `1 - exp(-score)`, drops hits below 0.08, and diversifies the top four with MMR (`λ = 0.7`, Jaccard term similarity). No embedding model, vector database, or download is added.
- **Cited, budgeted prompts.** Retrieved excerpts are capped at 65% of the active context-token count in characters, clamped to 650–5,200 characters, and added to the system prompt as untrusted reference data with source labels. Generation/regeneration runs retrieval before prompt assembly; retrieval failure continues without sources and reports the error.
- **Stored citations and UI.** Assistant entries persist `MessageCitation` records (source index, document, filename, section, chunk index, excerpt, score) in chat JSON; legacy chats load without citations. Source chips under replies open a dialog with the quoted excerpt. Copy/Share uses `ChatExport.answerWithSources`; single-chat and all-chat Markdown exports append source blocks; diagnostics reports vault document/passage counts and retrieval mode without document text. Wipe all local data clears vault files and indexes.
- **Limits called out in UI.** PDF, Office files, images, OCR, vector search, and embeddings are unsupported in this build; deleting a document removes future retrieval while existing replies keep stored excerpts.
- **Tests.** 55 JVM tests pass: added `VaultTest` (9 cases) covering Markdown section chunking/overlap, fenced headings/TXT, BM25+ relevance and no-result queries, accents/CJK bigrams, MMR diversification, context budget/excerpt truncation, prompt augmentation, citation exports without reasoning text, and diagnostics vault counts.
- **Version:** `versionName 0.5.1`, `versionCode 7`. Flagship APK still has no `INTERNET` or storage permission and bundles no weights or embedding model.

## 0.5.0 (trusted catalog + header-based fit; milestone v0.5a)
## 0.5.0 (trusted catalog + header-based fit; milestone v0.5a)

- **Pinned starter catalog.** Ported 11 curated GGUF entries from Blorple's starter catalog with pinned sizes, SHA-256 digests, licenses, repositories, quantization, featured/lite flags, and two vision projector companions. Models sheet adds a **Pinned Starter Catalog** section (five shown first, expandable to all 11) with copy-link/open-page actions and an **IN LIBRARY** marker. Image input is explicitly marked unsupported for the vision entries.
- **Import hashing and GGUF headers.** `copyModel` computes SHA-256 while streaming the copy and parses GGUF v2/v3 metadata from the temporary file before the rename. `Weight` persists `sha256` and the parsed header (version, architecture, name, layers, embedding, attention/KV heads, context, sliding window, vocab, head-dim override). Library and starter rows show hash status, pinned license/repository, parsed header summary, and header-based RAM estimate.
- **Hash status.** Filename-matched imports report **SHA-256 verified**, **SHA-256 mismatch**, **SHA-256 not recorded** (older imports), or **No pinned hash** (custom GGUFs). A mismatch warns with the pinned prefix but does not block the import; native load and the local test remain the proof.
- **Header-aware fit.** Added `RuntimeMemoryEstimator` (weights + KV cache + compute buffer, sliding-window cap, F16/Q8_0/Q4_0 KV element sizes, RAM tiers, safe budget and verdicts). `Advisor.fit` uses it whenever the imported weight has a header, blocks on `OVERFLOW` or peak above free RAM − 64 MB, and keeps the legacy filename/size fallback for headerless/imported-before-0.5 files. Context suggestions respect the declared `context_length`.
- **Licensing.** Added `THIRD_PARTY_NOTICES.md` with the Blorple MIT notice, adapted-file list, and per-model license table; no weights, branding, or Blorple UI are bundled.
- **Tests.** 46 JVM tests pass: added `GgufTest` (10 cases) covering the 11 pinned entries, hash formatting/statuses, parser valid/invalid/truncated/oversized-array paths, estimator geometry/sliding/quantization/fallback/tiers/verdicts, and Advisor fit/context/recommend integration.
- **Version:** `versionName 0.5.0`, `versionCode 6`. Flagship APK still has no `INTERNET` or storage permission.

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
