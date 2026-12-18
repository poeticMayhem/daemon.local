# iQOO Neo 6 acceptance run

Record Android version, physical RAM (8/12 GB), firmware, app commit, model filename and its SHA-256, quantization, and context. Report phone observations separately from host smoke tests.

- **Install:** Verify the APK installs without bypassing Play Protect and launches to the local model picker.
- **Import:** Place a valid SmolLM2 135M Instruct GGUF in Downloads, turn on airplane mode, then import it. A text file should be rejected with a friendly error.
- **Generate:** Ask “What is 2 + 2? Just the number.” Check a real response arrives. Test a longer prompt and tap Stop; repeat a short prompt afterward.
- **Persistence:** Close and relaunch the app. Confirm past chat and imported files are listed; reload a model and send another prompt.
- **Qwen:** Repeat on Qwen3.5 2B Q4_K_M with 2K context. Run five prompts with clear success criteria, including arithmetic, formatting, short reasoning, and a follow-up referencing a previous turn. Note latency and whether answers actually succeed.
- **4B trial:** Only after the 2B run: try a Qwen3.5 4B Q4 model with short context. Record time to first token, cold-load time, speed after ten minutes, failures, and handset temperature warnings or app kills. Do not claim stable use if it only loads.

## Disposable emulator regression probe

This probe mutates the test install’s local conversation and model files. **Do not run it on a phone with a conversation you want to keep.** It is built into a separate test APK, not the distributed app.

1. Build and install the normal debug APK. Import a small GGUF using the app. Disable network access and verify `adb shell dumpsys connectivity` reports no active default network.
2. Optionally use a much smaller fixture for slow software emulators. Put a valid text Instruct GGUF in the target app sandbox as `files/offllm-probe.gguf` using `adb exec-in run-as app.offllm sh -c "'cat > files/offllm-probe.gguf'" < model.gguf`. This fixture is for QA only; model quality is not the test.
3. Build and install the instrumentation APK and run:

```sh
./gradlew :app:assembleDebugAndroidTest
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -r -e disposable yes app.offllm.test/app.offllm.OffllmProbe
```

The probe checks bad-file rejection, context settings and persistence, real model output through JNI, the concurrent-send guard, Stop, conversation persistence, switching, removal, and clearing. Inspect the reported PASS/FAIL lines; a successful APK build alone does not prove the probe passed.
