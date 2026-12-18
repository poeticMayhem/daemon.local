# Build and smoke verification

- Android debug APK: Gradle compiled the original Kotlin/Compose app and packaged the native ARM64 and x86_64 libraries. The APK signature validated. This is a debug key, not a distribution key.
- APK manifest: no `android.permission.INTERNET` and no broad storage permission.
- Four Gradle unit tests passed: GGUF magic bytes, context fallback, history pairing, and reasoning/answer display.
- The native bridge streamed real content with SmolLM2 135M Instruct Q4_K_M and Qwen3.5 2B Q4_K_M on the Linux host. The Qwen test returned “2 + 2 equals 4.” Both repeated runs stopped after the second emitted callback when asked to cancel. This is a bridge smoke test, not a phone speed benchmark.
- On-device results on the iQOO Neo 6 and any 4B support claims remain unverified. Use the device test protocol before declaring either model stable on that handset.

The x86_64 Android emulator launched the APK, imported SmolLM2 135M through Android's file picker, and displayed streamed model output with no active default network. The emulator used CPU software emulation, so its latency and animation capture frame rate are not phone benchmarks. The original radar animation and motion cues were captured from the installed APK, without a browser mockup.

## Dæmon.Local update

The monochrome build uses an original ram-skull etching, with curled horns drawn entirely from individually animated ASCII glyphs. Android’s animation setting disables the entrance and holds the etching still. The APK uses no background audio. The last-run context meter counts native prompt tokens, reserves output capacity, and shows skipped older messages.

The context smoke test verified a model-declared 512-token cap, a 128-token completion reserve, and trimming a deliberately oversized old turn without dropping the latest prompt. The emulator and model fixtures are not included in Git.
