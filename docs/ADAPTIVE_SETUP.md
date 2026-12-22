# Adaptive setup

Dæmon.Local decides what to suggest a phone can run from **measured device readings and the user's own verification run**, not from the marketing name. No device name is ever used in a recommendation. The same policy code (`app/src/main/java/app/offllm/Setup.kt`) is pure Kotlin: Android feeds it readings through `AndroidProbe.kt`, and an iOS or web build would feed it the same `DeviceProfile` fields.

## 1. Readings (`DeviceProfile`)

| Field | Android source | Used for |
| --- | --- | --- |
| `abis` | `Build.SUPPORTED_ABIS` | choosing an engine build; primary ABI decides packaging |
| `cores` | `Runtime.availableProcessors()` | display only |
| `cpuFeatures` | `NativeEngine.cpuInfo()` (`getauxval(AT_HWCAP/AT_HWCAP2)`: `asimd` 1, `fp16` 9, `asimdhp` 10, `asimddp` 20; `i8mm` 13, `bf16` 14); fallback parse of `/proc/cpuinfo` `Features`/`flags` | checking the packaged engine's required features |
| `totalRamMb` / `availRamMb` / `lowMemory` | `ActivityManager.MemoryInfo` (`totalMem`, `availMem`, `lowMemory`); refreshed only while no model is active | engine/model fit, suggested context, strain detection |
| `totalStorageMb` / `freeStorageMb` | `StatFs` on the app's data directory | storage pre-flight (model + private copy + reserve) |
| `gpuApi`, `webGpu` | `FEATURE_VULKAN_HARDWARE_LEVEL` and `glEsVersion` (display only); explicit flag on web | engine preference (web picks WebGPU when exposed) |
| `thermalStatus` | `PowerManager.currentThermalStatus` (API 29+), mapped to `nominal`/`light`/`moderate`/`severe`/`critical`/`emergency`/`shutdown`/`unknown` | POWER line; non-blocking warnings for severe or worse |
| `batteryPercent`, `charging` | `BatteryManager` capacity percentage and charging flag (`-1` if unavailable) | POWER line; non-blocking low-battery warning |
| `deviceLabel`, `osLabel` | `Build.MANUFACTURER`/`MODEL`, `Build.VERSION.RELEASE` | **display only** |
| `packagedEngines` | successful native CPU probe → packaged baseline arm64 or x86_64; failed probe → empty | whether an engine build can actually run |

If CPU features are unreadable the list is empty and the app **does not assume** the engine is supported.

## 2. Engine catalog (`Engines`)

| id | Platform | Requirements | Packaged in this APK? |
| --- | --- | --- | --- |
| `android-arm64-v8.2` | Android `arm64-v8a` | `asimd`, `asimddp`, `asimdhp` | Not in the default build; requires an explicitly configured variant |
| `android-arm64-baseline` | Android `arm64-v8a` | none (portable armv8-a) | No |
| `android-x86_64` | Android `x86_64` | none | No (default build) |
| `ios-metal` | iOS `arm64` | none declared here (Metal backend) | No (separate app) |
| `web-webgpu` | web `wasm32` | none declared here | No (separate app) |
| `web-wasm-cpu` | web `wasm32` | none declared here | No (separate app) |

Resolution order: by platform, then preference. Android arm64 prefers a packaged v8.2 variant when dot-product + FP16 SIMD are reported, with fallback to a packaged baseline; otherwise it requests `android-arm64-baseline` and explains that an armv8.2 engine needs features this CPU does not report. On web, `web-webgpu` is preferred only when `webGpu` is true; otherwise WebAssembly CPU. An engine is `usable` only when it is both packaged **and** its required features are present. If no engine is usable the plan says so, `canRunModels` is false, and chats, notes, search, and export keep working.

## 3. Model catalog (`ModelCatalog`)

| id | Model | Quant | Params | File | Working overhead | KV / token | Min free RAM | Comfort RAM | Max context |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| `smollm2-135m` | SmolLM2 135M Instruct | Q4_K_M | 0.135B | 105 MB | 96 MB | 23 KB | 256 MB | 512 MB | 4096 |
| `qwen3.5-2b` | Qwen3.5 2B | Q4_K_M | 2B | 1300 MB | 160 MB | 72 KB | 1700 MB | 2200 MB | 4096 |
| `qwen3.5-4b` | Qwen3.5 4B | Q4_K_M | 4B | 2500 MB | 200 MB | 110 KB | 3000 MB | 3600 MB | 4096 |

Sizes are estimates for deciding placement, not a downloader. Imported files are matched by parameter count parsed from the filename (`2B`, `135M`, `1.5B`, …); if no parameter count is found, by size within ±20%. `BROWSE_URL` opens Hugging Face's GGUF search in the browser — the app still has no internet access.

### Pinned starter catalog, import hash, and header inspection (0.5.0)

- `PinnedCatalog` (`PinnedCatalog.kt`) carries 11 curated entries from Blorple's catalog: 4 featured, 4 lite-eligible, 2 text-only entries with vision projector companions, and 1 upstream smoke-tested entry. Each entry stores size, SHA-256, license, repository, filename, flags, and optional companion metadata. The Models sheet shows five featured-first rows, an expand control for all 11, and copy-link/open-page actions. Vision entries display a warning that image input is not supported in this build.
- `ChatStore.copyModel` hashes the copied bytes with a streaming SHA-256 `MessageDigest`. Before the temporary file is renamed it calls `GgufHeaderParser.parse(tmp)` (best-effort; any failure yields no header). `Weight` gains `sha256` and `header`, persisted in the `models` JSON; older entries load with an empty hash and no header.
- Hash status (`HashStatus`) comes from `PinnedCatalog.hashStatus(filename, sha256)`: **SHA-256 verified**, **SHA-256 mismatch**, **SHA-256 not recorded** (blank hash), or **No pinned hash** (filename not pinned). Mismatch is displayed with the pinned digest prefix but does not reject the import; the native load and local test remain the authoritative compatibility check.
- `GgufHeaderParser` reads GGUF magic, version (only v2/v3), tensor/KV counts, and interesting metadata keys without touching tensor data, bounded to the first 2 MB. It skips other KV types and arrays safely and captures: architecture, model name, layer count, embedding length, attention heads, KV heads, context length, sliding window, vocab count, and head-dimension override. Header `headDim` prefers the override, then embedding / attention heads.
- The Models sheet library row shows pinned license/repository, hash status, parsed header summary, and a header-based RAM estimate when the file has a header. `ChatStore.effectiveContext` caps generation and verification by `header.contextLength` as well as the native trained limit and the selected context; the context rail's suggested-context line passes the current weight so the declared limit is respected.

### Suggested context

- The candidate's max context is capped by the GGUF header's `context_length` when present.
- 4096 when supported and available RAM ≥ max(min free RAM, estimated peak at 4096 + 1400 MB).
- 2048 when supported and available RAM ≥ max(min free RAM, estimated peak at 2048 + 384 MB).
- Otherwise 1024. With no RAM information the suggestion falls back to 2048 (or the declared limit, if lower).

Legacy estimated peak = `fileMb × 1.06 + overheadMb + kvKbPerToken × context / 1024`. Header-based context suggestion still uses this formula as its sizing heuristic; fit uses the estimator below when a header exists.

### Runtime memory estimator and fit (0.5.0)

`RuntimeMemoryEstimator.estimate` follows llama.cpp allocation math: `weights + KV cache + compute buffer`.

- **Exact header path** (`usedHeaderMetadata = true` when the header has layer count, head dim, and KV heads):
  - KV cache = `layers × effectiveKvCtx × headDim × effectiveKvHeads × (bytesPerElemK + bytesPerElemV)`, where `effectiveKvCtx = min(context, sliding_window)` when a positive sliding window is declared.
  - Compute buffer = `(vocabSize + embeddingLength) × microBatchSize × 4`; defaults are vocab 64000, embedding 2048, micro-batch 512.
  - KV element bytes: F16 2.0, Q8_0 1.0625, Q4_0 0.5625; default is F16 for both K and V.
- **Fallback path** (no header or incomplete geometry): approximates layers (`16 + 4 × billions`, clamped 16–48), 4 or 8 KV heads, head dim 128, and embedding from `1024 × sqrt(billions)`; `usedHeaderMetadata = false`.
- **RAM tiers** from total RAM: Constrained `<4 GB` (0.45 total / 0.70 avail share), Entry `4–6 GB` (0.55 / 0.78), Mid-range `6–8 GB` (0.62 / 0.82), Flagship `8–12 GB` (0.68 / 0.85), High-memory `12+ GB` (0.75 / 0.88). Safe budget = min(total × share, available × share), using whichever readings exist; no readings mean `UNKNOWN`.
- **Verdicts** by estimate / safe budget ratio: ≤0.72 **Fits comfortably** (`SAFE`), ≤0.92 **Tight fit**, ≤1.08 **High memory risk**, otherwise **Exceeds safe RAM** (`OVERFLOW`).
- **Advisor integration:** with a header, `Advisor.fit` uses the estimator peak instead of the legacy peak. It blocks when the engine is unusable, storage is below file + 256 MB, free RAM is below the candidate minimum, the verdict is `OVERFLOW`, or peak exceeds free RAM − 64 MB. With no available-RAM reading and total RAM below the candidate minimum it blocks. `tight` follows the RAM verdict (`!= SAFE`) when a budget exists; legacy fit behavior is preserved when no header is recorded.
- Catalog and library cards display the RAM verdict and safe budget; the library row shows the peak at the suggested context. A header-aware block explains the safe budget and suggests a smaller model or context.

### Fit summary

`Fit.Blocked` carries a reason and explanation (engine, storage, memory/overflow). `Fit.Fits` carries context, peak MB, and tight flag. Storage unknown (0) does not block. The native engine still decides whether a model actually loads.

## 4. Local verification (`ChatStore.verify`)

A candidate is never promoted to *verified* from specs alone. **Test on this phone** in the Models sheet:

1. Activates the matching imported model if needed and loads it at the candidate's suggested context.
2. Sends a fixed prompt at temperature 0: *“List the numbers from 1 to 15, separated by commas. Output only the list.”* with system *“You are a concise assistant. Follow the user's format exactly.”* Max 48 tokens.
3. Watches RAM before/after (`availBeforeMb`, `availAfterMb`, `lowMemory`) and samples the system `lowMemory` flag after the run.
4. A 90 s watchdog cancels generation; time to first token and decode tokens/second are measured from the native token callbacks.
5. Records a `VerificationResult` (per weight id, persisted in SharedPreferences as JSON). A `PASS` also applies the tested context to the model if it differs from the current setting.
6. Removing a model deletes its verification and refreshes the device snapshot.

### Verdicts

| Verdict | Rule |
| --- | --- |
| `UNSTABLE` | System `lowMemory` during/after, RAM left in `1..255` MB, or the message reports an allocation/memory error |
| `SLOW` | Not unstable, and the watchdog timed out |
| `FAILED` | Not unstable or timed out, and generation failed, returned no tokens, or the engine reported an error |
| `SLOW` | First token missing or slower than 15 s, or decode rate under 2.0 tok/s |
| `PASS` | Everything above passed |

Messages explain the outcome: measured tok/s, first-token ms and load time on a pass; how far it got and the rate on a slow run; how much RAM was left when memory was tight; or the engine's own error text (chat-template, unsupported architecture, missing file, …) with a suggestion to choose a smaller model or context.

## 5. Recommendation (`Advisor.recommend`)

- A model beyond the small band (`paramsB > 2.5`, i.e. 4B) is recommended **only** when it has a `PASS` verification with an imported file and still fits.
- Otherwise the largest small-band fitting model that is untested or `PASS` is suggested. A small-band model that was tested and got `SLOW`, `UNSTABLE`, or `FAILED` is not suggested; if the 2B fails the 135M takes its place. If nothing suitable remains, no model is recommended and the summary says so.
- Any `SLOW`/`UNSTABLE`/`FAILED` verification or blocked candidate adds a warning line; the plan summary is one of: verified recommendation, suggestion “not yet verified”, “No model fits this phone right now”, or “No compatible engine in this build”.
- Each candidate exposes status `VERIFIED` / `UNTESTED` / `SLOW` / `UNSTABLE` / `FAILED` / `BLOCKED` with its reason.

## 6. Graceful degradation

With no engine, no fitting model, or no model imported: chats, notes, note search, personas, and Markdown export remain fully available (they live in app-private storage and need no native engine). The onboarding hint, Models sheet, and plan warnings all state that chats, notes, search, and export still work. The app never switches to a cloud model and has no internet permission.

## 7. Persistence

| Pref key | Content |
| --- | --- |
| `drafts` | JSON object of chat id → draft text (debounced 500 ms while typing; cleared on send/delete/clear; saved on `onCleared`) |
| `screenPrivacy` | Boolean for the secure-window flag |
| `offllm.notes.v1` | JSON array of `{id, text, updatedAt}` (implementation key: `notes`) |
| `offllm.verifications.v1` | JSON object of weight id → verification result (implementation key: `verifications`) |
| `models` | JSON array of `{id, name, bytes, sha256, header}`; `header` stores parsed GGUF fields when available |
| sample links / chats / prefs | unchanged from 0.2.0 |

## 8. Platform boundary

`Setup.kt` has no Android imports and its tests (`SetupTest.kt`) exercise arm64 v8.2, baseline-needed, unreadable-feature, x86_64, web (WebGPU / CPU / missing), and iOS (Metal / missing) profiles. The Android build script supports a baseline ARM64 or x86_64 engine; iOS and web entries document the same interface rather than claiming support.

## 9. Power awareness

`Advisor.powerSummary` formats `thermal <status> · battery <n>%` (with `· charging` when plugged in, or `unknown` when readings are absent). `Advisor.powerWarnings` appends non-blocking lines to `plan.warnings` when thermal status is `severe`, `critical`, `emergency`, or `shutdown`, or when battery is 1–14% and not charging. Power state never blocks a model on its own; it is context for a slow or hot run. The **POWER** line on *This device* uses the warning color when any power warning is present.

## 10. Durability, sharing, and safer transfer

- **Drafts:** `ChatStore.updateDraft` writes to memory immediately and debounces persistence (500 ms). `draftFor(activeId)` feeds the composer; `send`, `clearChat`, and `deleteChat` clear the corresponding draft.
- **Rename / undo:** `renameChat` trims and collapses whitespace (max 80 chars). `deleteChat` returns the removed chat; the sidebar offers **UNDO** for 7 s and restores it with `restoreChat`, verification records intact.
- **Backup:** **Export all** builds one Markdown document (all chats with messages plus notes) via `ChatExport.allMarkdown` and suggests `ChatExport.backupFileName(now)` → `daemon-local-backup-YYYYMMDD-HHmm.md`.
- **Share target:** `MainActivity` handles `ACTION_SEND` + `text/plain` (including `onNewIntent`, `launchMode=singleTop`). `ChatStore.receiveShared` creates a chat and places the shared text in its draft without auto-sending; it is ignored while generating or busy.
- **Safer import:** `copyModel` streams in chunks with progress, rejects names already present with the same size (duplicates), rejects split GGUF files (`-00001-of-00002` / `_00001-of-00002`), and checks free storage before copying.
- **RAM guard:** `launchGeneration` samples `AndroidProbe.ram` every 1.5 s; if `lowMemory` is set or available RAM is 1–191 MB, generation is cancelled with a message that the phone ran low on memory.

## 11. Settings, diagnostics, privacy, wipe

- **Screen privacy:** `ChatStore.changeScreenPrivacy` persists `screenPrivacy`; `MainActivity` applies `WindowManager.LayoutParams.FLAG_SECURE` while enabled.
- **Diagnostics:** `Diagnostics.report` produces plain text containing version, timestamp, device summary, engine, plan and warnings, model list with verification results, counts (chats, notes, models), screen-privacy state, and an explicit "no internet permission" statement. It contains no chat text, prompts, or notes; Settings copies it to the clipboard.
- **Wipe all local data:** `ChatStore.wipeAll` closes the engine, clears generation state, removes the private models directory, clears all SharedPreferences (chats, notes, drafts, verifications, models, theme, persona, onboarding, privacy), and resets state. Original GGUF files in Downloads are not touched. It is behind a confirmation dialog.
