# Action Launcher

`com.actionlauncher.playstore`, `COMPATIBILITY_ACTIONLAUNCHER`. New notes go at the end; the rules are in [README.md](README.md).

## Until 25 December 2026, from above the entry in Constants.kt

Checked 2026-11-13 against com.actionlauncher.playstore 53.0 (versionCode 53000001, Google
Play splits merged; signer cert SHA-256 5f8dbfbe...41a2; Play download). Plus is bought with
Play Billing and decided on-device: the purchase mapping (al3_plus, al_plus_ex,
al3_plus_and_donate_1, the supporter packs) stores one integer purchase code, and a single
() -> boolean answers whether it equals the Plus code 0x10382 (31 feature call sites:
Quickbar, Shutters, covers, extra grids, onboarding and settings). "Enable Premium" forces
that method true. Billing and the purchase flow are untouched.
  - Disable ads: the native ad loads through AdMobAdHandle.d(), the only concrete AdHandle
    and the only caller of MobileAds in the app; it returns at once, so nothing requests an
    ad and no other MobileAds static can throw (rule 9).
  - Disable telemetry: Crashlytics is the only telemetry SDK (the app's logger calls log() and
    recordException(), both no-oped) and the manifest switches stop automatic crash/session
    collection. The aapt2 string diff against stock is empty (33585 string lines, 0 changed).
Smoke-tested and bytecode-verified; NOT run on a device.

## Newer notes
