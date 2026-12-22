# Vault 2.0 — Dæmon.Local's practical identity

**A private knowledge workstation, even without a chat model.** Unlike a chat-only wrapper, the user can search their own documents, inspect the source, calculate, format JSON and count text with no generative inference. The optional model adds explanation rather than becoming a dependency.

## Four product distinctions
1. **Intelligence without inference.** Indexed search, offline source preview and deterministic utilities work on a device that cannot run a chat GGUF.
2. **Grounded on your own files.** Collections, page/heading anchors, bounded excerpts and a grounded mode which does not generate a reply if no evidence was retrieved. A model may still misinterpret or invent claims despite the prompt. Inspect the quoted sources.
3. **Two independent models, neither mandatory.** The chat model is a user-provided GGUF. Optional 23 MB MiniLM embeddings supplement keyword search without running a chat model. Keyword search stays available when semantic mode exceeds a 128-passage bound or memory/engine support is inadequate.
4. **Inspectable memory, not surveillance.** Notes only enter ordinary chat when the user marks them as memory. Up to four cards, bounded by context, are supplied as reference data; a user can forget or delete them. Grounded mode excludes personal memory.

## Import and operate

- Create a collection name during import, move documents later, and select the scope for search and grounding. Import TXT/Markdown, CSV, JSON, plain-text source code and logs, or text-layer PDFs. PDF pages become section anchors; the raw PDF layout, image/OCR and Office formats are not supported. Limits: 2 MB extracted text per document, 20 MB PDF files, 250 pages, 32 documents and 4 million characters total. Browser storage quota may be lower. Keep original files and export backups.
- Use Search for passages without a model. In chat turn on Grounded to avoid generating on no matches. Citation references identify the actual excerpts supplied, not proof that every generated claim is correct. Android shows scope and grounding in the Vault sheet; web has a scope rail at the composer.
- Utilities: calculator (bounded arithmetic parser, no eval), JSON formatter, text statistics. Native Android utilities are inside Vault and browser utilities have a sidebar destination.
- Optional hybrid search: download only [model_quantized.onnx](https://huggingface.co/Xenova/all-MiniLM-L6-v2/resolve/751bff3/onnx/model_quantized.onnx) and [vocab.txt](https://huggingface.co/Xenova/all-MiniLM-L6-v2/resolve/751bff3/vocab.txt), then select both from the Vault. Both clients require the exact SHA-256 hashes listed below. Android keeps the model in app-private storage; web uses IndexedDB if allowed. The first query embeds the bounded passage set; no cloud inference. Embeddings are generated with a 256-token uncased WordPiece tokenizer, mean pooling and cosine similarity, combined with lexical scores. The engine is optional, and weights are not bundled.

| File | SHA-256 |
| --- | --- |
| model_quantized.onnx | afdb6f1a0e45b715d0bb9b11772f032c399babd23bfc31fed1c170afc848bdb1 |
| vocab.txt | 07eced375cec144d27c900241f3e339478dec958f92fddbc551f295c992038a3 |

## Evidence, not marketing

- [x] Web: sample Vault collection searched in real Chrome with the chat model absent.
- [x] Web: preview server stopped; same-origin reload restored documents and scope, and a fresh local search returned the exact relevant excerpt.
- [x] Real transformer test: actual pinned MiniLM ONNX graph, 384-dimensional result. Related paraphrase cosine 0.522, unrelated fruit passage 0.002; real hybrid ranking selected the related passage. Test runs with ONNX Runtime WASM under Node on the cloud computer. Browser and Android semantic UI/runtime require additional device qualification, not claimed as separately verified.
- [x] Real PDF.js parser extracted text from a synthetic PDF and preserved Page 1 source anchor.
- [x] Browser utility produced 10 from (42 + 8) / 5, no model loaded.
- [x] Android Kotlin/JVM tests and APK build; no Internet permission in the manifest.
- [ ] Physical iQOO Neo 6 battery/thermal performance, sustained Qwen 2B/4B generation and semantic indexing. Cold GGUF load + new model reply after full browser restart remains open; offline **search** is verified separately.
- [ ] Full native/browser backup interoperability and precise PDF table/layout extraction. Large corpora and cross-browser stress tests, Android PDF/semantic actual runtime UI test, and full semantic index persistence are next. Semantic vectors are currently rebuilt per changed corpus/session; the keyword index is persisted.

Acceptance test: with a downloaded model absent, import or create a sample collection, search for a known technical phrase and a nonsense query, inspect source page/heading, reopen offline and search again. If an embedding model is enabled, compare true paraphrases versus unrelated passages. Use the source card to verify what a grounded answer actually knows.
