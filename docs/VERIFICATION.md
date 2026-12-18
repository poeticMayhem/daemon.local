# Build and smoke verification

## 0.2.0 (design + multi-chat update)

- **Build:** Gradle 8.9 / AGP 8.7.3 / Kotlin 2.0.21 / JDK 17 compiled the app against Android platform 35 and packaged `app/build/outputs/apk/debug/app-debug.apk` (versionName `0.2.0`, versionCode 3, 16,312,265 bytes). `apksigner verify` reports a valid APK Signature Scheme v2 signature (debug key, not a distribution key).
- **Unit tests:** 18 JVM tests pass — `ChatRulesTest` (9: GGUF magic, context fallback, reasoning/answer split, history pairing, persona system prompt, blank-system fallback, dangling-turn filtering, title truncation, snippet priority), `MarkdownTest` (6: block parsing, unclosed fences, line joining, plain flattening, inline passthrough, empty input), `PersonaTest` (3: unique ids/temperatures, fallback lookup, starter URLs).
- **Manifest:** `aapt2 dump badging` shows package `app.offllm` 0.2.0, label Dæmon.Local, adaptive launcher icon, no `android.permission.INTERNET`, and no storage permission. The only listed permission is AndroidX’s internal `app.offllm.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`.
- **Native engine:** `liboffllm.so` (arm64-v8a, 5,935,616 bytes stripped) was rebuilt from the pinned llama.cpp checkout with the updated JNI bridge: `generate(...)` now accepts a per-persona `temperature` (NaN falls back to 0.55, clamped to 0..1.5), and the sampler chain adds `min_p 0.05` alongside top-k 40 and top-p 0.90. `libc++_shared.so` is packaged beside it. ELF `PT_LOAD` segments are 16 KB aligned, and `zipalign -c -P 16 4` reports all native libraries OK.
- **Smoke scripts:** `scripts/smoke/NativeEngine.java` and `ChatSmoke.java` were updated for the new six-argument signature but have not been re-run against real weights after this change (the change is a sampler constant plus a clamped parameter).
- **Not yet verified on the iQOO Neo 6:** on-device install, onboarding playback, scene animation smoothness with Android animations on/off, both themes, persona switching, Markdown rendering, multi-chat search/pin/delete, and generation. The APK was built inside the phone’s app sandbox, which cannot observe the screen or grant itself package-install permission (`pm install` from the app UID is denied). The APK is copied to `/sdcard/Download/daemon-local-0.2.0.apk` and an install `VIEW` intent was dispatched; confirm the system installer prompt and then follow `docs/DEVICE_TEST.md`.

## 0.1.1 baseline (previous build)

- Android debug APK: Gradle compiled the Kotlin/Compose app and packaged the native ARM64 library; the APK signature validated. This was a debug key, not a distribution key.
- APK manifest: no `android.permission.INTERNET` and no broad storage permission.
- Four Gradle unit tests passed: GGUF magic bytes, context fallback, history pairing, and reasoning/answer display.
- The native bridge streamed real content with SmolLM2 135M Instruct Q4_K_M and Qwen3.5 2B Q4_K_M on a Linux host. The Qwen test returned “2 + 2 equals 4.” Both repeated runs stopped after the second emitted callback when asked to cancel. This is a bridge smoke test, not a phone speed benchmark.
- The x86_64 Android emulator launched the APK, imported SmolLM2 135M through Android's file picker, and displayed streamed model output with no active default network. The emulator used CPU software emulation, so its latency and animation capture frame rate are not phone benchmarks.
- The monochrome build used an original ram-skull etching drawn entirely from individually animated ASCII glyphs. Android’s animation setting disabled the entrance and held the etching still. The APK uses no background audio. The last-run context meter counts native prompt tokens, reserves output capacity, and shows skipped older messages.
- The context smoke test verified a model-declared 512-token cap, a 128-token completion reserve, and trimming a deliberately oversized old turn without dropping the latest prompt. The emulator and model fixtures are not included in Git.
