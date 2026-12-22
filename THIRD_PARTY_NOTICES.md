# Third-party notices

Dæmon.Local packages no model weights. Model names, sizes, repository paths, SHA-256 digests, licenses, and descriptions in the pinned starter catalog are metadata only; each model remains under its own license at the linked repository.

## Blorple

The starter model metadata, GGUF header parsing and runtime memory estimation algorithms, the BM25+/MMR lexical retrieval scoring approach, and the interactive ASCII/Bitmap shark scene were adapted from Blorple v1.0.68 (`github.com/blorpleapp/blorple`, commit `ee57b0824cfbc3505b6341bb2df6fb94b5971d92`):

- `lib/services/gguf_starter_catalog.dart` → `app/src/main/java/app/offllm/PinnedCatalog.kt`
- `lib/services/gguf_header_parser.dart` → `app/src/main/java/app/offllm/Gguf.kt`
- `lib/services/memory_estimator.dart` → `app/src/main/java/app/offllm/Gguf.kt`
- `lib/services/bm25_scorer.dart` → `app/src/main/java/app/offllm/Vault.kt` (BM25+ scoring)
- `lib/services/hybrid_retrieval_service.dart` → `app/src/main/java/app/offllm/Vault.kt` (MMR Jaccard fallback; lexical-only, no embeddings or RRF in this build)
- `lib/core/widgets/ascii_art_engine/ascii_math_noise.dart` → `app/src/main/java/app/offllm/Shark.kt` (shark SDF, sample constants, glyph ramp, Bayer matrix)
- `lib/core/widgets/ascii_art_engine/ascii_sculptures.dart` → `app/src/main/java/app/offllm/Shark.kt` (1,280-point surface sampling)
- `lib/core/widgets/ascii_art_engine/interactive_shark_canvas.dart` → `app/src/main/java/app/offllm/Shark.kt` and `Motion.kt` (autonomous steering, tap attraction, burst dart, ripples, bubbles, lifecycle)
- `lib/core/widgets/ascii_art_engine/ascii_bitmap_renderer.dart` → `app/src/main/java/app/offllm/Motion.kt` (field compositor, micro-dot grid, halftone and bloom approach)

The shark is a Kotlin reimplementation of Blorple's ASCII-engine concepts with Dæmon.Local's own lavender/ink palette, type, and layout. No Flutter UI, branding, model assets, embeddings, or other Blorple source is included.

```
MIT License

Copyright (c) 2026 Prashant C

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## Browser runtime

The browser uses [Wllama](https://github.com/ngxson/wllama) 4.1.0 and its compatibility package, distributed under MIT (see their package license files). The native WebAssembly binaries are packaged by the upstream packages. The browser ASCII shark and lexical retrieval logic in web/src/shark.js and web/src/vault.js are JavaScript adaptations of the Android versions, subject to the Blorple MIT notice above. No model weights are included.

## Pinned starter models

Sizes, SHA-256 digests, and licenses were read from the Hugging Face Hub API on 2026-11-26. Repositories and weights remain governed by their own licenses; nothing here grants rights to the weights.

| Model | File | License | Repository |
| --- | --- | --- | --- |
| SmolVLM 500M (images) | `SmolVLM-500M-Instruct-Q8_0.gguf` (+ `mmproj-SmolVLM-500M-Instruct-Q8_0.gguf`) | Apache-2.0 | `ggml-org/SmolVLM-500M-Instruct-GGUF` |
| MiniCPM-V 4.7 1B (images) | `MiniCPM-V-4_7-1B-Q4_K_M.gguf` (+ `mmproj-model-f16.gguf`) | Apache-2.0 | `openbmb/MiniCPM-V-4.7-1B-gguf` |
| SmolLM2 360M Instruct | `SmolLM2-360M-Instruct-Q4_K_M.gguf` | Apache-2.0 | `unsloth/SmolLM2-360M-Instruct-GGUF` |
| Qwen3 0.6B | `Qwen3-0.6B-Q4_K_M.gguf` | Apache-2.0 | `unsloth/Qwen3-0.6B-GGUF` |
| Gemma 3 1B | `gemma-3-1b-it-Q4_K_M.gguf` | Gemma Terms of Use | `unsloth/gemma-3-1b-it-GGUF` |
| Llama 3.2 1B Instruct | `Llama-3.2-1B-Instruct-Q4_K_M.gguf` | Llama 3.2 Community License | `unsloth/Llama-3.2-1B-Instruct-GGUF` |
| Qwen3 1.7B | `Qwen3-1.7B-Q4_K_M.gguf` | Apache-2.0 | `unsloth/Qwen3-1.7B-GGUF` |
| Llama 3.2 3B Instruct | `Llama-3.2-3B-Instruct-Q4_K_M.gguf` | Llama 3.2 Community License | `unsloth/Llama-3.2-3B-Instruct-GGUF` |
| Qwen3 4B | `Qwen3-4B-Q4_K_M.gguf` | Apache-2.0 | `unsloth/Qwen3-4B-GGUF` |
| Phi-4 mini Instruct | `Phi-4-mini-instruct-Q4_K_M.gguf` | MIT | `unsloth/Phi-4-mini-instruct-GGUF` |
| Gemma 3 4B | `gemma-3-4b-it-Q4_K_M.gguf` | Gemma Terms of Use | `unsloth/gemma-3-4b-it-GGUF` |

Links in the app open the repository page in the user's browser. Downloading and using a model may require accepting that model's license on Hugging Face.

## llama.cpp

The packaged native inference engine is built from llama.cpp under the MIT License. See [`third_party/llama.cpp.LICENSE`](third_party/llama.cpp.LICENSE) for the full notice.


## Vault 2.0 dependencies and optional weights

- PDF.js 6.5.438 (web) and PDFBox-Android 2.0.27.0 (Android) are Apache-2.0 licensed. PDF.js standard-font and CMap resources include their upstream license files in the built assets.
- ONNX Runtime Web 1.31.1 and ONNX Runtime Android 1.22.0 are MIT licensed. The optional all-MiniLM-L6-v2 graph and vocabulary from Xenova, revision 751bff3, are Apache-2.0 licensed; [model source and license](https://huggingface.co/Xenova/all-MiniLM-L6-v2/tree/751bff3). They are not bundled or published in this repository.
- PDFBox-Android uses Bouncy Castle transitive dependencies under their upstream licenses.
