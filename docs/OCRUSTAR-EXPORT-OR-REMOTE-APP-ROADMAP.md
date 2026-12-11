# Ocrustar destination strategy: native import or our graphical remote app

## Goal
Users create or learn IR controls once in IR Remote Studio and use them with
IrPlus, the official Ocrustar app, or an original polished remote player.
Do not trade away the existing capture/editor workflows, v0.5.4 library,
Harmony or SofaBaton learning. Work from the v0.5.4 source branch,
not the older main branch.

## Track A — official Ocrustar interoperability

Known:
- IR Remote Studio v0.5.4 already has "Export Ocrustar UIR JSON
  (experimental)" based on APK-observed `UirUploadParam`.
- This export is **not** a supported file importer. Generated keyId values
  are placeholders, and carrier frequencies are validated by the converter.
- Public Ocrustar manuals explain DIY learning and cloud-saved remotes
  but do not document arbitrary .irplus or JSON file import.
- Public reverse engineering of `com.payne.okux` documents the
  `UirUploadParam` data shape and a cloud `/app/learn/uirUpload`
  endpoint. This does **not** authorize posting to third-party APIs,
  importing someone else's data, or assuming the backend will accept
  this file. Account/client semantics and app behavior remain unverified.

Next permitted read-only research:
1. Inspect official APK v7.5.7 for imported file intent filters,
   user-accessible document pickers and exported Activity/ContentProvider paths.
2. Trace the local DIY/remote model through save/load and UI list management.
3. Distinguish app-local persistence, supported official sync, and any
   backend upload route. Do not modify private app files or hit cloud
   write APIs unless the user explicitly opts in to such a supported workflow.
4. If no supported/robust import appears, treat the JSON as an experimental
   interchange representation only.

## Track B — original graphical remote app

Reuse proven v0.5.4/v0.5.5 source: saved remote models, Pronto,
.irplus import/export, Harmony learning, SofaBaton learning,
Ocrustar 045C:0132 D552 learning, layout editor and backups.
Create original UI art; do not copy Ocrustar's logos, assets or
proprietary button art. Separate workshop editing from daily use:

* Library: graphical room/device shelves with remote thumbnails, quick
  favorites and search.
* Remote surface: physical-looking bezel, rounded/round keycaps, relief,
  spacing and subtle press animation, dynamic themes, icon/symbol labels.
* Layout editor: snap grid, drag/drop, scalable buttons, per-button color,
  icon, alignment, grouping, undo and live preview.
* Capture: visually clear learner selection; READY cue; capture result;
  save to selected button immediately; source Bluetooth warning.
* Export: `.irplus` is the interoperable primary format; optionally
  JSON full library backup and validated experimental UIR export.
* Playback abstraction: Android phone IR (only when public API is
  available), and independently validated USB OTG Ocrustar D552 output.

### Transmission gate: NOT yet solved for the user's dongle
The user's real Ocrustar VID/PID is **045C:0132**, D552 identity
`FC FC FC FC 70 01`, USB bulk OUT 0x02 / IN 0x82.
The public `deadboy18/Ocrustar-USB-IR` docs describe D552 using
pulse compression (without D226 Huffman), the FC/FA handshake, FF
preamble, encoded carrier, length and framed payload. Other repositories
do not necessarily certify the user's exact 0132/R9 variant.

Before adding a send button:
1. Create pure Java encoder/decoder unit tests and strict validators.
2. Compare isolated encodings against known capture data and independent
   published vectors. Do not send partial or unverified encoded frames.
3. Require explicit user-initiated one-shot test of a harmless command
   on spare hardware, with bounded timeouts and disabled repeats.
4. Verify correct single action and confirmed USB ACK on **045C:0132**.
5. Keep firmware, configuration and device-reset APIs inaccessible.

The user's previous working lab **capture to .irplus to IR Remote Studio
replay** proves format conversion, NOT USB transmission via the Ocrustar
dongle. The public reference project's success on other variants is
valuable evidence but no guarantee for R9 0132.

### Release gates
- Continue to protect production persistently-signed v0.5.4.
- Prototype in separate application ID and isolated app-private library.
- Build and unit test in CI, then field test on the user's OnePlus 15.
- Never ask the user to uninstall production v0.5.4.
- If stable, consider a properly signed in-place update only after a full
  shared-file library backup.

## References
- https://ocrustar.net/docs/smart-ir-blaster
- https://github.com/deadboy18/Ocrustar-USB-IR/blob/main/docs/PROTOCOL.md
- https://github.com/deadboy18/Ocrustar-USB-IR/blob/main/docs/APK_ANALYSIS.md
- https://github.com/cid-moosa/ir-blaster

## Decision
Pursue read-only official import discovery first, but keep original
graphical-app development unblocked. If a reliable authorized import
path is unavailable, an original remote-player UI is the independent
route to support the Ocrustar hardware without vendor app limitations.
