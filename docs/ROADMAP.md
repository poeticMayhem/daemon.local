# Web sprint and platform parity

The first browser implementation is now in [web/](../web/README.md). The device capability probe, local WASM runtime, responsive monochrome interface and ASCII shark, chat, notes, lexical local vault, backup, and offline shell are implemented. A real 135M model streamed locally, but model retention was not verified in the preview; cold offline inference and GPU/2B/4B qualification remain open.

Next: align Android and browser backup formats, pinned catalog, detailed GGUF metadata/KV estimates, personas and Markdown rendering, onboarding animation sequences, pin/rename/regenerate, accessibility, and cross-browser testing. Host with secure origin and optional COOP/COEP for multi-threading. No silent cloud fallback. Physical iQOO testing and exact per-device model verification remain required.


## Vault 2.0 sprint

Implemented scoped local knowledge collections, source-level search without a model, text PDF and code/data ingestion, optional quantized MiniLM hybrid retrieval, explicit memory cards and deterministic utility operations. See [product and verification guide](VAULT_2.md). Browser offline source search is now verified after server shutdown; cold GGUF inference, target-phone performance and full cross-platform backup/UX parity remain explicitly open.
