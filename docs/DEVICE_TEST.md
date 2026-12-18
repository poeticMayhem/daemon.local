# iQOO Neo 6 acceptance run

Record Android version, physical RAM (8/12 GB), firmware, app commit, model filename and its SHA-256, quantization, and context. Report phone observations separately from host smoke tests.

- **Install:** Verify the APK installs without bypassing Play Protect and launches. On a fresh install the five-act onboarding should play: swipe or tap Next through the globe, vault, chip, and wave scenes, then pick *Ocean Dark* or *Bitmap Light* on the last act and enter the app. With Android animations disabled, scenes hold still and transitions are skipped. Clearing app data should bring onboarding back; **Replay intro** in the sidebar should replay it without erasing chats.
- **Look and feel:** Toggle the theme from the onboarding or the sidebar. Check that the scene, text contrast, composer, and status-bar icons all follow the theme. Tap the background scene to confirm ripples appear and the sigil drifts toward the touch, then settles back. Open **About** and confirm version 0.3.0.
- **Adaptive setup:** Open **Models**. Confirm the *This device* card shows the real ABI (arm64-v8a), the CPU feature list (including asimddp/asimdhp on this phone), free RAM/storage, the resolved engine (`android-arm64-v8.2`), and that the recommendation is Qwen3.5 2B “not yet verified” — never chosen from the device name. With every model un-imported, verify the suggestion is still 2B and the 4B shows fit/size info. Deny nothing extra: no new permissions should be listed.
- **Verify:** Import SmolLM2 135M (or 2B) and tap **Test** in its library row. Watch the busy state, then confirm the row shows *Verified* with tok/s, first-token ms, and load time (or *Slow*/*Unstable*/*Failed* with a plain reason and suggested next step). Check the result survives an app restart. For an imported 4B, test it: the suggestion must stay on 2B unless the 4B passes; if it fails or runs slow, a warning should name it.
- **Notes and export:** Open **Notes**, add two notes, edit one, delete one, search for a word from a note in the sidebar (should appear under NOTES). Export a chat, the notes, and everything through the system file picker; open the `.md` files and confirm headings, roles, and that no hidden thinking text is included.
- **Degradation:** With no model imported or after removing all models, confirm chats, notes, search, personas, and export all still work and the app explains why no model is being run.
- **Import:** Place a valid SmolLM2 135M Instruct GGUF in Downloads, turn on airplane mode, then import it. A text file should be rejected with a friendly error. The starter cards should show copy-link feedback, and *Open page ↗* should open the browser (the app itself has no internet permission).
- **Generate:** Ask “What is 2 + 2? Just the number.” Check a real response arrives. Test a longer prompt and tap Stop; repeat a short prompt afterward. Try **Regenerate** on the last answer and **Copy**. Ask for a numbered list and a fenced code block to check Markdown rendering.
- **Personas:** Switch personas (Dæmon, Forge, Tutor, Draft, Spark) from the persona pill or sidebar. Confirm the pill shows the chosen temperature and that replies change character; verify the selection survives restart.
- **Chats:** Start two chats, search in the sidebar, pin one, switch between them, delete one, and clear the active chat. Confirm each survives restart and that the 0.1.x single-conversation history migrates into the first chat when upgrading.
- **Persistence:** Close and relaunch the app. Confirm past chats, pins, theme, persona, and imported files are listed; reload a model and send another prompt.
- **Qwen:** Repeat on Qwen3.5 2B Q4_K_M with 2K context. Run five prompts with clear success criteria, including arithmetic, formatting, short reasoning, and a follow-up referencing a previous turn. On reasoning models check the “Show thinking” panel streams, collapses when the answer starts, and can be reopened. Note latency and whether answers actually succeed.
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
