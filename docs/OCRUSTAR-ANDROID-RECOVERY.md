# Ocrustar Android v0.5.4 recovery — confirmed findings

This file tracks recovery work on `ocrustar-v054-recovery`. **Do not merge into `main` or replace the user's installed v0.5.4 APK until a replacement build has been tested.**

## What has been proven on real hardware

- An orange-insert Ocrustar USB-C dongle **successfully learned an IR command and replayed it on a OnePlus 15**, using the manufacturer's Android app, through **Add New Remote → IR Learning**.
- The manufacturer's **Existing Remote → Add Key** learning path timed out on the same hardware.
- Therefore a missing or universally defective IR receiver, and generic Android incompatibility, are ruled out. The two UI flows may differ in session setup or state even though both ultimately use the same USB learning command.
- The target dongle's USB ID is **045C:0132**; observed bulk endpoints are **OUT 0x02 / IN 0x82**.
- Our v0.5.4 Android APK could enumerate/communicate with the dongle but IR capture timed out.

## Binary inspection

Sources examined: user's original official `Ocrustar-base.apk` and their `IR-Remote-Studio-v0.5.4-alpha-Android-persistently-signed.zip` (contains only `app-debug.apk`). **These binaries are not editable original source files.**

- The official APK calls `com.esmart.ir.IROTG.startLearnIr()` and `stopLearnIr()`.
- Learning start command: `FE FE FE FE`.
- Learning stop command: `FD FD FD FD`.
- Official USB implementation runs a continuous bulk-IN reader and dispatches decoded captures through `onReadLearnedIrData(byte[])`.
- Our v0.5.4 binary includes `OcrustarUsbLearner`, `OcrustarUsbReadPump`, and `OcrustarUsbProtocol`. It also sends the same start/stop learning commands and uses a continuous reader. **The exact cause of the timeout is not yet established.**
- v0.5.4 handshake logic distinguishes FC identity responses from FA firmware identity responses, and its parser handles FE capture headers. Verify its exact behavior against official code before changing device commands.

## Source provenance and safety

- The GitHub `android/` source currently corresponds to **v0.2.1-alpha** and does **not** include the v0.5.4 Android Ocrustar and SofaBaton implementations. A clean Gradle build of it does not recover v0.5.4.
- The user has cloned the repository locally under `C:\Users\mixte\StudioProjects\IR-Remote-Studio`, opened `android/` in Android Studio, configured JDK 17 and Gradle 8.13, and achieved successful Gradle sync.
- Recovery branch `ocrustar-v054-recovery` is created and pushed to GitHub. Original `main` remains untouched.
- Keep any experimental USB receiver as a **separately installable lab build**, with a distinct application ID, to protect the existing signed v0.5.4 install and its saved IR remotes.
- No firmware or configuration writes. Log packet hex and timestamps, limit capture duration, always attempt STOP after START, and close/release the interface.

## Next engineering verification

1. Compare the full official *working* learning flow with v0.5.4: USB session opening, claim interface, FC/FA handshake, initial draining, reader startup timing, receive-frame splitting, FE header/payload aggregation, cancellation, and error path.
2. Build a separate minimal Ocrustar lab receiver that records and displays raw responses for **045C:0132 / 0x82**, preserving both the success and timeout traces.
3. Test with the user's proven physical procedure: official app exited, OnePlus 15 + orange-insert dongle, Harmony/SofaBaton remote button, then inspect packet trace.
4. Only after capture is reproducible should the recovered backend be integrated into the wider app, preserving Harmony, SofaBaton, remote storage, UI functionality and signing.


## 2026-11-23 — Offline forensic analysis of the official Ocrustar APK

**Read-only investigation only.** Recovered the user's `Ocrustar-base.apk` (34,108,299 bytes) from the ChatGPT Library and inspected `classes.dex`, `classes2.dex`, and ZIP assets locally, without connecting to the USB hardware, querying the firmware server, or executing code from the APK.

**Major finding: the official app includes a dedicated USB IR firmware updater.**
- `com/payne/okux/view/upgrade/IROTGUpgradeActivity` is a genuine Android activity with update UI and lifecycle calls into the firmware-upgrade manager (obfuscated name `S4/G`).
- Firmware-upgrade model gating (`S4/k`) explicitly includes the decimal PID string `"306"`; **306 decimal = 0x0132**, the user's USB product ID. It also lists other model IDs, and applies version/model/date guards. This is not proof the user's exact board or currently installed firmware can safely accept an upgrade.
- The upgrade manager distinguishes strings `"306"` (normal product PID) and `"256"` (apparently related boot/recovery PID, inference from code; not validated on hardware), with USB reconnect and recovery states, version verification, and checks prior to flash/erase.
- It contacts `https://api.elksmart.com/firmware/checkUpdate?` with device PID, app version, firmware version, hardware version and platform; this endpoint was **not contacted** during this analysis.
- The APK contains an embedded resource `assets/firmware_mock/306/CH32X035_ET219i2609R9_260923.bin` of **26,672 bytes**, SHA-256 `3e2bc2358fc1ae61a70106a8725b01d96bd9a3b3a6cca557be01513a9cfaa14a`. The byte length and SHA match constants in `S4/G.J()`. Its path is explicitly named **firmware_mock**: treat this as a bundled internal/test file, **not** as an approved production recovery image.
- The USB infrared SDK `com/esmart/ir/IROTG` confirms learning start `FE FE FE FE`, stop `FD FD FD FD`, with a separate `UsbHostManager.onReStart()` USB reconnect method. No confirmed factory-reset command for the IR receiver was identified in that SDK.

**Implications:** An official firmware upgrade/recovery pathway for the PID-306 family is plausible and merits asking the manufacturer about, but there is currently no verified safe procedure for recovering a device that still handshakes and ACKs learning yet never captures data. The cause of the post-transmission fault is unknown. **Do not flash the embedded mock file, send bootloader commands, or run experimental transmissions.** Wait for manufacturer confirmation of the exact supported recovery tool/image and board/firmware applicability.

**Field symptom:** Following a successful experimental D552 transmit of a previously learned TCL Volume Up signal (TV volume incremented four times), learning ceased to return FE payloads. The lab still observed `FC FC FC FC 70 01` handshake and `FA FA FA FA 22 01` learning status. The official app then timed out on both OnePlus 15 and Pixel, including after phone power cycle and different proximity tests. The association with experimental playback is temporal, not a proven cause.
