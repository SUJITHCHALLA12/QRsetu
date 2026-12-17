# Play Store listing draft (#6)

Draft only — nothing here has been submitted. Screenshots, the feature
graphic and the final privacy-policy URL still need the owner's device
and accounts.

## Short description (max 80 chars)

Convert any UPI payment QR into a standard QR every UPI app can scan.

## Full description

QRsetu bridges the gap between QR codes that only work inside one app or
phone ecosystem and the standard UPI QR that works everywhere. *Setu*
means bridge.

Scan a payment QR with the camera, pick it from your gallery, or paste
its payload or a UPI ID. QRsetu reads the UPI details — UPI ID, payee
name, amount and note — lets you review and edit them, then regenerates
a clean, standard UPI QR you can copy, open in a UPI app, share as an
image card, or save to your gallery.

QRsetu is honest about what it cannot convert: QRs that hold only a web
payment link, closed-wallet QRs, and signed or dynamic payloads with no
readable UPI ID are reported as such instead of faking a result.

Everything happens on your phone. QR images, payment details and
conversion history never leave the device, and history is excluded from
cloud backup.

## Data safety (draft answers)

- Data collected: none. The app has no INTERNET permission and no
  analytics or ads SDKs.
- Data shared: none. Sharing a QR image or opening a UPI link happens
  only when the user taps Share / Open, through other apps the user
  picks.
- Data stored on device: conversion history (UPI ID, payee name,
  amount, note, timestamp) in app-private storage; excluded from cloud
  backup (`backup_rules.xml` / `data_extraction_rules.xml`); deletable
  in-app (per entry or Clear history).
- Encryption in transit: not applicable — no network traffic.

## Permissions declaration (draft)

- `CAMERA`: used only to scan payment QR codes on-device (CameraX +
  ML Kit). Frames are not stored or transmitted. Gallery and paste
  input work without it.

## Privacy policy (draft text — needs a public URL before submission)

QRsetu does not collect, store on any server, or share personal data.
QR codes you scan or pick, the payment details extracted from them, and
your conversion history stay on your device. History is excluded from
cloud backup and can be deleted at any time inside the app. The camera
is used only to scan QR codes; images are processed on-device and are
not saved. When you tap Share, Save or Open in UPI app, the generated
QR or UPI link is handed to the app or gallery you choose — that step
is under your control and the receiving app's own policy applies.

## Assets still needed (owner / device)

- [ ] 512×512 Play icon PNG (export from the adaptive launcher icon)
- [ ] Feature graphic 1024×500
- [ ] Phone screenshots: scan → review/convert → share flow
- [ ] Privacy policy hosted at a public URL (text above)
- [ ] Signed AAB (depends on #5 signing secrets)
