# Dæmon.Local

**Runs on your device. Answers to no server.**

The display name is **Dæmon.Local**; use `daemon.local` for the repository name. The hostname is a name, not a network endpoint the app connects to.

Dæmon.Local is a native Android app for bringing your own text chat GGUF and running it on the device. It has no internet permission, cloud fallback, account, telemetry, or bundled model weights.

## What is in 0.2.0

- **Animated onboarding.** Five short, swipeable acts introduce on-device inference with generated ASCII and halftone scenes (globe, vault, chip, wave) drawn from code, not images or video. The last act assembles the ram-skull sigil glyph by glyph. Tapping the scene sends ripples through it. Respects Android's “remove animations” setting.
- **Two themes.** *Ocean Dark* and *Bitmap Light*, selectable during onboarding or from the chat sidebar. The live scene, typography, and system bar icons follow the theme.
- **Personas.** Dæmon, Forge, Tutor, Draft, and Spark each set a system prompt and a sampling temperature. Pick one from the persona pill above the composer.
- **Multiple chats.** A sidebar holds every conversation with search, pin, delete, and clear. History from 0.1.x is migrated automatically to the first chat.
- **Richer replies.** Headings, lists, quotes, rules, fenced code blocks, and inline bold/italic/code/links render in place. Reasoning models get a foldable “thinking” panel that streams live and collapses when the answer starts. Every answer can be copied or regenerated.
- **Starter model cards.** Ready-made Hugging Face links for a smoke-test model and for Qwen3.5 2B/4B, with copy-link buttons. The app still has no internet permission: links open in your browser.
- **Sampling controls.** Top-k 40, top-p 0.90, min-p 0.05, and per-persona temperature clamped to 0–1.5 on the native side.

## Run it

1. Install the test APK on a 64-bit ARM Android phone (Android 8.0+).
2. Put a text **Instruct** GGUF in Downloads before going offline. On the iQOO Neo 6, start with [Qwen3.5 2B Q4_K_M](https://huggingface.co/unsloth/Qwen3.5-2B-GGUF/tree/main). A smaller [SmolLM2 135M Instruct Q4_K_M](https://huggingface.co/bartowski/SmolLM2-135M-Instruct-GGUF/tree/main) is a low-cost smoke-test model, not a reasoning recommendation. Choose the text GGUF, not an `mmproj` file.
3. Turn on airplane mode. In Dæmon.Local, use **Set up a model → Import GGUF** and select the file. Leave enough free storage for the original and the private copy.
4. When the model is ready, send a prompt. Try **Stop** while text is streaming. Close and reopen the app to check chat history. You can reload your imported models from **Models** without copying them again.
5. For a model that fails to fit, start at **1K** context or choose a smaller quantization. Inference is CPU-only in this version.

## Build from this repository

The first build downloads the pinned llama.cpp source archive if it is not already in `third_party/`, verifies its SHA-256, and caches it for later builds. The Kotlin app and JNI adapter are original to Dæmon.Local. SDK, Gradle and engine downloads are build-time only; the installed app does not use the network.

Requirements: JDK 17+, Android SDK platform 35 and build tools 35.0.0; NDK 28.2.13676358; CMake 3.22+, Ninja, Python 3. On a standard Android SDK installation:

```sh
export ANDROID_HOME=/path/to/Android/sdk
sdkmanager "platforms;android-35" "build-tools;35.0.0" "ndk;28.2.13676358"
./scripts/build-android.sh
```

The script obtains and verifies the pinned engine archive, compiles and strips the engine for ARM64, builds the debug APK, and runs the JVM unit tests. Set `OFFLLM_ABI=x86_64` to build the emulator ABI. Gradle fails packaging if no native engine has been built. APK output: `app/build/outputs/apk/debug/app-debug.apk`. Debug builds are for testing. Use your own release signing key before distribution.

To smoke-test the JNI bridge with real weights on a Linux or macOS development machine (JDK and C++ tools installed):

```sh
./scripts/smoke-host.sh /path/to/model.gguf
```

This invokes the same JNI source and tests both streamed bytes and cooperative cancellation. It does not replace an on-device Android test.

## Scope

- Local pick-and-copy using Android’s file picker; no broad storage permission.
- One active text model, multiple persistent conversations; model changes retain the open conversation. Imported files, chats, and preferences live in app-private storage. Load a model again after restarting.
- CPU inference, 1K/2K/4K context, live text, Stop, Copy, Regenerate, and real last-run prompt token accounting. Experimental 8K/16K modes check available memory and respect the model’s declared limit. The context rail shows how much fit and whether older turns were dropped. A free-memory check is not a guarantee against OS memory pressure.
- No image input, additional memory, tools, MCP, background inference, or in-app model downloads. Chat-template and architecture support are limited to the bundled engine; loading one GGUF is not a compatibility claim for all GGUFs.
- A real reasoning-model trial on the Neo 6 remains the acceptance test. The 4B target is not advertised as supported without hardware test results. See [test protocol](docs/DEVICE_TEST.md).

## Platform boundaries

- Android runs the pinned native engine with an ABI-specific library. The default build script produces ARM64; set `OFFLLM_ABI=x86_64` for an emulator build. Both can be packaged in the same APK.
- Choosing a CPU library is not the same as choosing a model. Context is capped by both the requested window and the model’s declared limit. The 8K/16K choices are experimental, not promises for a given phone.
- Sample links in the starter cards open your browser through a normal `VIEW` intent; the app itself holds no `INTERNET` permission and sends nothing.
- iOS and web aren't part of this Android build. A future browser version needs its own inference backend and a browser-specific performance check. The Android APK cannot run in a browser.

## Source and licenses

The application and build scripts are separate from the upstream engine archive. The latter keeps its own MIT license, included in `third_party/llama.cpp.LICENSE`. User-imported model weights and Android/Gradle dependencies keep their respective licenses. The published application source does not yet specify an open-source license. The upstream MIT license applies to llama.cpp.
