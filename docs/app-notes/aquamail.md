# Aqua Mail

`org.kman.AquaMail`, `COMPATIBILITY_AQUAMAIL`. New notes go at the end; the rules are in [README.md](README.md).

## Until 25 December 2026, from above the entry in Constants.kt

Verified 2026-09-17 against org.kman.AquaMail 2.7.0 (versionCode 200700061) from
APKPure. LicenseManager computes a licence level (0 free / 10-20 Pro / 30 migration /
40 Pro+ subscription) and LockFeatures answers the per-feature locks; both classes and
methods are unobfuscated. The UI reads getLicenseLevel() directly, so the patch forces
the level to 40 as well as the derived booleans.
Issue #16 (reported against bundle 1.3.1, the free version still displayed): the
account list, the prefs license line and the account-limit logic all gate on
getLicenseData() != null, which is null on a free install, so the forced getters
were never consulted past that gate. getLicenseData() now returns a licensed
snapshot instead (state licensed, confirm deadline + expiry far future; the
snapshot's R8-renamed fields are discovered structurally from the licensed checks
themselves). Re-verified against the same APK on 2026-10-06 - AquaMailSmokeTest
asserts the snapshot prefix in the emitted bytecode.

2026-10-12 APK-finder audit: only distributed as a split bundle (APKMirror BUNDLE /
APKPure-Uptodown XAPK), so apkFileType is APKM.

2026-10-29: updated to version 2.8.1 (versionCode 200801029, arm64 Play build via gplaydl,
merged split bundle, same signer O=Hypnotica). Enable Premium applies unchanged: smoke test
green and CLI without -f applied it.

2026-11-25: updated to version 2.8.2 (versionCode 200802033, arm64 Play build via gplaydl, same
signer O=Hypnotica). Disassembled LicenseManager, LicenseData and LockFeatures in 2.8.1 and 2.8.2:
LicenseData and LockFeatures are identical and LicenseManager differs in 56 of 3507 lines (the first 20 read were R8-renamed call sites; the rest were not read).

2026-12-15: Disable telemetry and Disable ads added on the same 2.8.2 APK (SHA-256 3a767992..., signer
da3a9396... per provenance, unchanged). Telemetry: Firebase Analytics/Crashlytics/Sessions switches
(shared helper); the two privacy prefs (prefsAnalyticsEnable, prefsCrashReportsEnable) read false in
the methods holding the "TrackersHelper" tag; the AppsFlyer init/start method (log "AppsFlyer will NOT
be initialized") and the Adjust.onCreate wrapper ("sandbox"/"production") return early. Ads:
PromoManager_Market's static ads-allowed check (one debug flag + the free-user check found by the
UnlockerMarket/UnlockerPayPro strings) returns false and the AppExitAdActivity companion's
(Activity)Z show check (calls LicenseManager.isLicensedVersion) returns false. AquaMailSmokeTest asserts every
step; FingerprintProbe 13 OK-unique plus the TrackersHelper fingerprint matching its 3 intended methods
(matchAll, guarded to one class); CLI without -f and the full stock-vs-patched comparison (11 methods
changed, manifest and resources unchanged) verified; runtime NOT_RUN.

## Until 25 December 2026, from inside the entry

2026-12-17 updated to 2.8.3 (200803038): smoke test PASS; CLI 2.7.0 without -f; full comparison shows the 20 intended premium, telemetry and ad hooks only. Runtime NOT_RUN.

2026-12-20 (2.8.3, no target change): new Clean tracking links (extension aquamail.mpe, LinkCleaner with unit
tests): the static (String, Activity, MailAccount, Uri)V link dispatcher (strings
com.android.browser.application_id / create_new_tab / "Activity for %s not found: %s" + a chrometabs call)
cleans its Uri first; it serves message taps and the long-press Open item. utm_* and click ids go, Outlook
Safe Links and Google redirects are unwrapped. Copy/share link items stay raw. Smoke test, real matcher (new
fingerprints OK-unique) and CLI apply without -f (bundle a9be8723) and a stock-vs-patched comparison pass.
Emulator: launches without a crash; link cleaning NOT_RUN (needs a mail account).

2026-12-24 (2.8.3): Clean tracking links also cleans what the message's long-press menu copies (the menu item calling
ClipboardCompat.putText) and shares (the one reading R$string.webview_context_menu_send). Text that is not one web
link stays as it is. smoke, matcher, CLI apply and stock comparison; runtime NOT_RUN (needs a mail account).

2026-12-24: updated to version 2.8.4 (versionCode 200804039, same signer). Smoke test and real matcher pass
(TrackersHelperPrefsFingerprint matches three methods on purpose, the patch changes all of them);
CLI without -f applied the default patches. Stock comparison of the defaults: 40 methods in 15 classes,
manifest unchanged. Opened on the emulator without a crash; the patched features were not tried there.

## Newer notes
