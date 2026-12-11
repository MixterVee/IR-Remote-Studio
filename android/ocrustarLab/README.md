# Ocrustar IR Lab (separate diagnostic APK)

**Status: v0.1 has successfully captured a 552-byte IR payload on a real OnePlus 15. v0.2 decoder remains to be verified on hardware.** The Android module has been added
on branch "ocrustar-v054-recovery". It must be built in Android Studio before use.

This is a **separate Android application** with package ID
"com.mixtervee.ocrustarlab". It **does not replace** the signed IR Remote Studio
v0.5.4 app ("com.mixtervee.irstudio") or read its saved remotes.

## Safety and scope

- Accepts ONLY USB VID:PID **045C:0132** with BULK OUT **0x02** and IN **0x82**.
- Device scan and endpoint discovery are read-only.
- "Learn IR — handshake + capture" sends only FC x4 (hello), optionally
  FA x4 (reply acknowledgement when an FC/FA greeting is received), FE x4
  (learn start), and FD x4 (learn stop).
- "Alternative: Learn IR — no handshake" sends only FE x4 and FD x4.
- Stops after a maximum of 15 seconds or when a complete FE capture arrives, whichever occurs first. STOP is attempted in a finally block
  even if capture fails. No firmware, configuration, or transmission commands.
- All USB activity is isolated to a worker thread; the UI presents timestamps
  and **exact raw incoming USB bytes in hex**.
- No network permission, no file access, no transmission permission, no analytics.

### First test (OnePlus 15)

1. Exit/force-stop the official Ocrustar application so it releases USB.
2. Install **ocrustarLab** from Android Studio, **without uninstalling v0.5.4**.
3. Insert the orange-insert Ocrustar dongle.
4. Start **Ocrustar IR Lab**, tap **Scan USB**. Confirm 045C:0132 and IN/OUT.
5. Tap **Learn IR — handshake + capture**, and approve the Android USB prompt.
6. While the app is listening, aim your Harmony/SofaBaton remote at the IR
   receiving end and press a button as with the official successful procedure.
7. Tap **Copy full report**, paste its contents in ChatGPT.
8. If the first test returns nothing, try **Alternative: Learn IR — no handshake**
   as a *separate* test, then copy that report. Do not use both simultaneously.

The raw logs can identify which packet is or is not received; they do NOT by
themselves prove why the official app succeeds. Do not interpret a timeout as
a broken receiver: the official app already confirmed learning and replay.

### Building on the already configured Windows machine

1. In PowerShell, change to the project's root:
   cd "$env:USERPROFILE\StudioProjects\IR-Remote-Studio"
   then run:
   git pull --ff-only
2. Open the "android" Gradle project in Android Studio.
3. Wait for Gradle sync; select **ocrustarLab** (not **app**) as the run
   configuration. Choose a real Android device; an emulator cannot interface
   with the USB-C dongle.
4. Build/install the diagnostic; unplug the phone's data cable and connect
   Ocrustar before running the IR learning test.

The host Android Studio installation already uses JDK 17 and Gradle 8.13;
this lab shares the existing Android Gradle Plugin 8.13.2 build setup.

## Limitations

The official Ocrustar SDK has an internal read loop and framing rules not
fully verified against v0.5.4. This diagnostic logs raw USB packets; it now reassembles complete FE-framed IR payloads and reports tentative 16-us timings, but does
not yet verify their carrier or waveform against playback or replace production learning code.
The handshake is experimental and is deliberately limited to the small
known FC/FA/FE/FD command family.


## v0.2: Successful hardware test and reassembly

The user's 045C:0132 orange-insert dongle, connected to a OnePlus 15, returned:

- HELLO: `FC FC FC FC` => `FC FC FC FC 70 01`.
- HELLO ACK: `FA FA FA FA`.
- LEARN START: `FE FE FE FE`.
- `FA FA FA FA 22 01` status packet.
- IR frame header: `FE FE FE FE 02 28` => 552-byte big-endian payload.
- Nine IR USB reads totaling 558 bytes, including the 6-byte frame header.
- A separate 6-byte status packet, resulting in ten reads and 564 total USB bytes.
- Final LEARN STOP `FD FD FD FD`.

v0.2 verifies the declared payload size, joins fragments, reports tentative timing statistics, and stops as soon as all 552 bytes have been received. This is a host-side parsing experiment, not an automatic replay implementation.

## v0.2 field test — OnePlus 15, November 21, 2026

Screenshot verified the **handshake + capture** test with the orange-insert 045C:0132 dongle:

- HELLO reply `FC FC FC FC 70 01`, then acknowledged with `FA FA FA FA`.
- LEARN START sent, then status `FA FA FA FA 22 01` received.
- First data packet `FE FE FE FE 02 28 ...` (552-byte declared payload).
- Reassembler reported `COMPLETE IR PAYLOAD: 552 / 552 bytes` and `extra bytes=0`.
- Observed ten USB read packets totaling 564 bytes: 6-byte status plus 558-byte framed capture.
- Tentative timing interpretation: **520 durations**, 32 overflow bytes (`FF`), 0 trailing overflow bytes, all 520 durations within 16–200000 μs, maximum 58992 μs, aggregate timing 691920 μs.
- Automatic STOP `FD FD FD FD` sent at ~7.67 s; USB interface closed.

**Next evidence needed:** complete copyable hex report from the lab app to independently validate format, repetitions, and carrier assumptions, then demonstrate replay against a real device. The 16-μs timing model is provisional; successful capture does not yet prove correct IR playback.

## v0.3 guarded replay experiment

Based on the FC FC FC FC 70 01 response, the lab now provides an optional **single** transmission through the documented D552 (no-Huffman) protocol. The USB product ID 045C:0132 remains the only supported device.

- It assumes 38 kHz carrier because the captured stream contains no measured carrier.
- A capture must pass strict checks (even mark/space count, 16..200000 µs per duration, no zeros, total under 1 second) before the playback button becomes available.
- The November 21 example with a 446-byte payload is deliberately **not** replayable: only 346 of 422 nominal timings satisfied the validity checks and some durations were zero.
- A clean capture like the previously observed 552-byte signal with 520 plausible timings may enable replay, depending on the entire strict validation.
- Pressing **Test playback** opens a confirmation dialog, sends just one command, and reports the USB acknowledgement. It does not save codes or change firmware.
- Test with an appliance you own, and verify the target action yourself; a USB acknowledgement alone does not prove optical transmission or successful decoding.
- Implementation uses the corrected D552 two-regime duration encoder, 62-byte USB data frames plus checksum, and mandatory handshake acknowledgement documented by deadboy18/Ocrustar-USB-IR (MIT): https://github.com/deadboy18/Ocrustar-USB-IR

This replay functionality is **experimental, not yet tested on real hardware**. No replay changes are merged into production IR Remote Studio.

## November 21 safety halt — persistent failure after experimental replay

After one successful experimental D552 replay (which caused several TCL volume increments), the dongle stopped returning IR learning payloads. USB enumeration, FC identity (`70 01`) and FA acknowledgement (`22 01`) continued to work. Learning timed out repeatedly in **both** IR Lab and the official Ocrustar Android app, even after unplug/replug, a full phone shutdown and power cycle, and retrying at the official app's 1 cm distance. There is no evidence yet proving whether the failure is firmware state, receiver circuit damage, or an unrelated coincident hardware problem.

**Do not run further replay attempts** on this hardware. The lab's replay interface and USB replay implementation have been disabled/removed on this recovery branch as of commit 1d1542528466d92cdaeef4444270ef296bbebbbe. Previously distributed v0.3 APKs still contain experimental replay code and must not be used for further transmission. A USB power cycle is documented as a fix for handshake failures, but does not establish a recovery for this situation. Avoid speculative firmware resets or undocumented USB commands. Seek manufacturer diagnosis/replacement guidance.

## v0.4 — Isolated IR Remote Studio .irplus bridge (December 11, 2026)

**Context:** Both Ocrustar 5th-gen dongles, now firmware R9, successfully learned IR commands through the official app. The apparent failures with the TCL remote were due at least in part to the tested remote not visibly transmitting infrared while paired over Bluetooth; a separate TCL remote already operating in IR mode was learned successfully. A phone-camera check against the known IR-emitting Logitech Harmony is a useful control. Do not assume every hybrid remote button emits IR.

**New feature (source / CI build):**
- Complete, strictly validated FE captures are convertible **offline** to raw Pronto 0000 timing codes, with explicit **assumed 38 kHz** carrier (the Ocrustar learning data does not measure the actual carrier).
- If a long space of >=20 ms occurs after >=16 mark/space pairs *and* enough additional data remains, the exporter selects the first frame only, avoiding replaying later held-key repetitions in many common protocols. This is an unverified heuristic, not a universal IR decoder; inspect exports on the target equipment.
- User taps **Export one learned button as .irplus**, enters manufacturer, model and button label, then saves a new single-button .irplus XML file with Android's system document picker. They can **import that file into their already installed IR Remote Studio v0.5.4**. This does not overwrite that app or its private storage, and does **not** merge buttons automatically into an existing remote.
- Experimental D552 USB transmission remains **disabled**. The lab will not send any IR playback frames or flash/configuration commands. Learning still sends only the previously hardware-tested FC/FA/FE/FD handshake/capture commands.
- Unit tests cover first-frame truncation, raw Pronto header/count, XML escaping, and malformed signals.
- The APK uses separate application ID `com.mixtervee.ocrustarlab` and is **not** a v0.5.4 replacement.

**Suggested safe field check:** Use the Logitech Harmony or TCL remote confirmed to be in IR mode. Learn a brief button press; if **EXPORT READY** appears, export one .irplus file; import into IR Remote Studio without operating USB transmission. Check formatting before attempting any actual equipment control. Keep the original signed app installed.

**Limitations:** Recovered GitHub `android/app` sources are at v0.2.1-alpha, *not* the existing, signed v0.5.4 with advanced Harmony/SofaBaton support. Do not install a build of `:app` over v0.5.4. Full in-app Ocrustar learning requires restoring/consolidating newer source first. This bridge provides a practical interoperability path without risking a regression.

## v0.4 hardware validation — December 11, 2026

On the **original Ocrustar 045C:0132 upgraded to firmware ET219i2609R9**, the user tested Ocrustar IR Lab v0.4 on a OnePlus 15 with a verified IR-emitting remote. The capture log showed 390/390 bytes of complete FE payload, 364 valid timing durations (182 pairs), and an **EXPORT READY** state. The user then exported a .irplus file, imported it into their installed and separately signed **IR Remote Studio v0.5.4-alpha**, and successfully transmitted the imported command to the target device.

**Validated end-to-end:** Ocrustar capture → strict timing decoder → assumed-38-kHz Pronto .irplus export → IR Remote Studio import → remote command works. Hardware tests do not yet establish universal carrier accuracy, single-press repeat behavior, or reliability across different protocols. The direct experimental Ocrustar USB playback path in the IR Lab remains disabled. The user's existing IR Remote Studio v0.5.4 is a **capture/editor workshop**, while IrPlus is their principal remote-control application; restored v0.5.4 source is not present in the GitHub branch.
