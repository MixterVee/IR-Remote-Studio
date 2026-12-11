# Ocrustar import deep-dive — 2026-12-11

## Scope and evidence

Read-only analysis of the user's **official Ocrustar APK v7.5.7**,
file `Ocrustar-base.apk` (about 34 MB), package **com.payne.okux**.
This report distinguishes actual APK evidence from hypotheses about
unverified UI routing and vendor cloud behavior. No root, production app
data modifications, account access or vendor API requests were used.

### Finding 1: no general external .irplus/JSON file importer

The binary AndroidManifest.xml was decoded directly from the APK.
No exported Activity accepting XML/JSON/irplus via ACTION_VIEW or
ACTION_OPEN_DOCUMENT appears in its intent filters. There is an
AndroidX FileProvider with `exported=false`, used for internal
attachments rather than importing IR remotes. The app's
`android:allowBackup` flag is **false**.

**Inference, not proof of absence:** The manifest does not rule out a
document picker launched from inside an Activity. But searching the
APK's Ocrustar-app bytecode found no general-purpose import/open
document code path for remotes. The one Activity found using the
system file sharing/camera helper is
`UserCameraFreebackActivity`, a feedback-photo mechanism.

The app stores DIY data in a Realm database called **ELKDiy.realm**
(local `DiyRemote`, `DiyKey` and `DiyIRData` models appear in
app bytecode). Modifying that database from an external app is
blocked by normal Android app sandboxing; Shizuku / ADB shell access
does not automatically grant root or writable access to another
app's private Realm file.

### Finding 2: **built-in manual raw timing entry!**

This is the most promising interoperability route found.

The APK contains:
- `com.payne.okux.customirsent.CustomTimeirCodeActivity`
- `res/layout/activity_custom_time_ir_code.xml`
- English UI strings `elk_custom_ir_timecode = "Custom IR Code"`,
  `elk_please_input_ir_timecode = "Please enter the IR timecode"`,
  `elk_test_input_ir_timecode = "Test the input IR timecode"`,
  and `ir_Learn_save_key = "Save signals"`.
- A numeric EditText and distinct Test / Save buttons.
- The code implementing these actions lives in obfuscated
  `LB4/g;.onClick`. The Test path checks
  `^[\\d,\\n]+$`; the Save path checks `^[0-9,]+$`.
  It parses comma-separated decimal integers and supplies the
  integer timing array to
  `com.esmart.ir.IROTG.sendIRDataToExternalDevice`.
- The confirm/save handler `LB4/h` creates/saves local Realm
  entities and returns to the custom key list.
- The app's embedded example is **68** positive durations, alternating
  IR marks/spaces, with about a 38 ms terminal gap. No explicit
  carrier-frequency selector appears in the inspected layout.
- Other custom-IR entry classes exist for NEC, RC5, RC6,
  Sony SIRC, Sharp and custom protocol structures.

**Caveat:** We have proven the screen, parser, and local persistence
logic from code; **we have not yet navigated to this screen on the
user's Ocrustar v7.5.7 installation nor field-tested pasted data**.
The human navigation likely runs through the app's Custom IR remote,
Custom key list, and Add input code flow. Avoid claiming exact menu
positions until confirmed by screenshots.

### Finding 3: experimental remote JSON is not a file import

IR Remote Studio v0.5.4 already implements
`OcrustarUirExporter` using an observed
`UirUploadParam` shape with:
```json
{
  "frequency": 38000,
  "irkeys": [
    { "keyId": 1, "keyName": "Power", "irData": [9000,4500,560,560] }
  ]
}
```
The `keyId` values in our exporter are placeholders.
Ocrustar's APK and independent prior analysis refer to ElkSmart
`/app/learn/uirUpload` and authenticated user DIY functions,
including `/app/learn/batchUpdate`. They provide some cloud
upload/synchronization mechanisms but **no documented support for
importing arbitrary JSON locally**. Cloud uploads may expose DIY
commands to a vendor service or user-contributed library. Do not call
vendor write APIs or manipulate account tokens just to try importing.

## Concrete interoperability strategy

**Step A — one-button copy/paste, no root or cloud.**

1. Export an existing remote to `.irplus` from IR Remote Studio.
2. Open the self-contained offline
   `Ocrustar-Import-Bridge.html` helper.
3. Pick the `.irplus` file; the bridge reads `PRONTO_HEX`
   `<button>` entries from the `<irplus>` XML.
4. For each command, convert raw Pronto 0000:
   `carrierHz = round(1000000 / (freqDivider * 0.241246))`;
   `microseconds[i] = round(prontoTimeWord[i] * 1000000 / carrierHz)`.
5. Join the resulting **even number** of timings as a decimal string
   separated by commas, with **no spaces**.
6. Paste one code into Ocrustar's
   **Custom IR Code → Please enter the IR timecode** field.
7. Test with a harmless button, then **Save signals**;
   repeat for other buttons.

If the carrier differs substantially from 38 kHz, warn:
the inspected raw timecode page has no carrier frequency selector,
so playback accuracy could be affected.

**Step B — if manual field-test works:** add
`Copy selected button as Ocrustar timecode` to the real
IR Remote Studio editor. This requires no vendor API access.
Optional further work: guided, user-authorized Android
Accessibility/ADB automation to paste and save a sequence
of buttons, avoiding private app data or vendor cloud writes.
Automation must be field-tested against the current UI.

**Step C — ask vendor for a supported whole-remote format / sync API.**
True single-file import requires a documented feature or more invasive
modification; do not claim our exporter already achieves it.

## Verification performed

A local, offline HTML converter was created.
It was opened in headless Chromium and tested with a valid synthetic
raw Pronto `.irplus` button, producing correctly decoded comma-separated
microseconds (e.g. an 8-duration sample). No network calls or USB
transmissions were made. **This is a converter test, not successful
in-app Ocrustar import validation.**

## Supporting public material
- Official Ocrustar user documentation:
  https://ocrustar.net/docs/user-manual
- Independent APK analysis / vendor cloud routes:
  https://github.com/deadboy18/Ocrustar-USB-IR/blob/main/docs/APK_ANALYSIS.md
- Existing IR Remote Studio `IrplusCodec` and `OcrustarUirExporter`
  on this repository branch.

## Decision

**Recommendation: test raw timecode manual entry first.**
It is an actual implemented user-facing Ocrustar function, requires no
root, no vendor cloud request and no replacement Ocrustar APK.
Only if this fails should we prioritize a polished clone or
more ambitious account-sync interoperability.
