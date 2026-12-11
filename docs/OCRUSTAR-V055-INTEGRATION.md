# IR Remote Studio v0.5.5: direct Ocrustar learning integration preview

## Source provenance: corrected

The editable source for **Android v0.5.4-alpha** was located on the existing GitHub branch
`android/ocrustar-continuous-usb-receiver-v0.5.4-alpha`. The default `main` branch
contained an older v0.2.1 prototype and had led to the incorrect conclusion that
v0.5.4's source was missing. This preview branches from the **actual v0.5.4 source**.

## Scope

- The **existing installed v0.5.4** is preserved. This preview has a
  different Android `applicationId`:
  `com.mixtervee.irstudio.v055preview`, and is separately installed.
- The v0.5.4 Harmony and SofaBaton source, learner selection, library, layout
  editor, import/export and backup/restore logic are carried forward.
- Ocrustar **045C:0132 / D552** learning uses the capture path field-validated
  in Ocrustar IR Lab v0.4 on an original Ocrustar upgraded to R9:
  FC hello, verified FC 70 01 identity, FA ACK, FE learn, FD stop.
  Bulk IN 0x82, OUT 0x02. Receiver reads complete FE framed payload,
  performs strict timing validation, trims clear repeated-frame tails
  conservatively and converts to raw Pronto `0000`.
- Other Ocrustar models preserve the existing v0.5.4 USB backend.
- **No experimental Ocrustar USB transmission path is included.**
  A standard Android `ConsumerIrManager` test may still exist from v0.5.4;
  that is unrelated to direct Ocrustar USB output.
- Successful captured signals flow into the **existing v0.5.4 editor**
  (named button, remote selection, save, export to IrPlus). Existing named
  button learning still uses v0.5.4's save-after-capture behavior.
- A reminder warns that Bluetooth-paired TCL/smart remotes might not emit
  any infrared. A phone-camera comparison with a known IR Logitech helped
  diagnose the previous apparent learning failures.
- 38 kHz is an **assumed carrier frequency**, not read from the Ocrustar.

## Validation and limits

**Previously validated with the separate IR Lab:** 390-byte captured payload,
182 pairs, .irplus export, import into IR Remote Studio v0.5.4,
and one successful IR command on target (single response).

**Not yet validated:** A direct capture performed inside this new
v0.5.5 editor preview on the user's hardware, since the new pathway was
not in v0.4. CI builds and JUnit only verify compilation and algorithmic
tests. Test a known infrared-emitting remote, capture one safe command, and
export it to IrPlus. Do not confuse successful builds with hardware proof.

## Safety and signing

Use the CI-produced preview APK, built under a **different application ID**.
Do **not** uninstall, replace, or overwrite the restored, persistently
signed v0.5.4. Preview data is isolated from the production app.

Only after field testing, decide whether to produce an in-place update
signed with the **exact same persistent signing key** as v0.5.4.
Never ask the user to uninstall v0.5.4 to install an unsigned/differently
signed replacement: Android normally deletes private remotes on uninstall.
Backup v0.5.4's library to a shared JSON file first.

## GitHub

Source: branch `ocrustar-v055-direct-integration`.
Build: GitHub Actions workflow `.github/workflows/ocrustar-v055-preview.yml`.
