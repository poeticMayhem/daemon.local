# Dæmon.Local / Web
A browser sibling of the Android app, not a remote chat frontend. Wllama runs the user's single-file text/Instruct GGUF entirely in the browser; no API key or application server is required. The app shell and both WASM engine assets are precached on HTTPS or localhost.

    cd web
    npm ci
    npm test
    npm run build
    npm run preview

Open the printed localhost URL, select Models, import a supported GGUF, and chat. Model weights are intentionally not included. Safari uses the bundled compatibility build when needed; WebGPU is selected only when an adapter is detected, with CPU fallback. Isolated origins can use multiple WASM threads; ordinary preview uses a single thread. Browser hardware readings are approximate, not free-RAM measurements. Context and model size gates are conservative. Check the actual model test; a model that generates an incorrect result is not verified.

The same ASCII shark geometry and interaction as Android is rendered in Canvas, with a grayscale glyph/halftone theme, reduced-motion handling, chat history, search, notes, TXT/Markdown vault retrieval with source excerpts, diagnostic copy and JSON backups. Vault text is quoted as untrusted reference data. Data is local to the browser origin; browser storage is not an encrypted vault and may be cleared. Export backups. Restore validates the complete file, lists record counts before confirmation, and either adds all records or leaves the previous workspace untouched if capacity or storage prevents restoration. The restore file limit is 16 MiB. Model caching tries OPFS, chunked IndexedDB and Cache Storage; if all fail, the model runs in the current session only. Reload is not equivalent to a verified offline inference test.

## Vault 2.0 (web 0.2.0)

See [the shared product guide](../docs/VAULT_2.md) for scoped knowledge workspaces, PDF text and code imports, optional locally imported MiniLM hybrid search, explicitly selected memory cards and zero-inference utilities. Try the synthetic sample workspace in Vault without loading any model. Semantic mode requires the exact pinned files. PDF worker resources and the ONNX WASM engine are local build assets, precached for offline use.

## Verification and remaining gaps
- Smoke-tested actual 101 MiB SmolLM2-135M-Instruct Q4_K_M local inference (CPU/WASM, 2K context); first text 980 ms, 34 tok/s in the cloud browser. It gave a wrong arithmetic answer, so this is runtime evidence, not reasoning quality evidence.
- The updated shark and vault navigation were viewed in a real browser. Unit tests cover device decisions, GGUF header validation, exact counting verification, lossless backup round trips and capacity rejection, deterministic shark sampling, and lexical retrieval.
- Model retention initially failed in the cloud browser; the chunked-storage fallback needs repeat write/reopen verification. No claim for cold offline GGUF inference yet. The Vault itself successfully reopened and searched with the preview server stopped.
- Next: physically qualify Qwen 2B/4B on target Android and real browsers, benchmark GPU and browser RAM; test Safari/iOS and Firefox; share compatible Android/web backup schema, full pinned model catalog, parsed GGUF metadata and more exact KV estimation; unify onboarding, personas, pin/rename, Markdown renderer, streaming metrics and accessible dialogs. Android screenshot blocking is not available on web. No cloud fallback, agent tools or MCP are claimed.
