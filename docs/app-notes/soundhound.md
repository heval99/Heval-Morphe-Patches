# SoundHound

`com.melodis.midomiMusicIdentifier.freemium`, `COMPATIBILITY_SOUNDHOUND`. New notes go at the end; the rules are in [README.md](README.md).

## Until 25 December 2026, from above the entry in Constants.kt

Verified 2026-10-07 against com.melodis.midomiMusicIdentifier.freemium 10.5.8
(versionCode 21134, APKPure universal). NOTE the package: the free app is
com.melodis.midomiMusicIdentifier.freemium - the com.melodis.soundhound.android
name the candidates doc previously guessed does not exist. The app code is
R8-obfuscated, but every ad runs through the full public Google Mobile Ads API
(banner AdView, native AdLoader, interstitial, rewarded, rewarded-interstitial,
app-open, Ad Manager banner/interstitial, GMA preloading) plus Meta Audience
Network, so the patch hooks those stable library surfaces: the SDKs never
initialize, preload never starts and every load/loadAd/loadAds becomes a no-op.
No PairIP or other shields in the dex. Play Billing is present for the Pro
subscription but the premium gates are obfuscated; premium deep-dive parked -
ads only.

2026-10-14: Disable ads also neutralises the other MobileAds statics (rule 9).

2026-12-15: Disable telemetry added on the same 10.5.8 APK (SHA-256 68d63438..., signer
unchanged; SoundHoundSmokeTest, FingerprintProbe 8/8, CLI without -f and full comparison
(12 changed methods = targets)): Firebase Analytics, Crashlytics and
Sessions switches (shared helper); the first-party logger's LoggerBase.log returns early and
FileUploader.uploadFile answers true without sending (queued files are dropped, the logger
service still gets its completion notice); LoggerMgr.setLLProfileAttribute (both overloads)
returns early; the update check's partner list (UpdateInformation.getPartners) is empty and
its "partners" makeRequest is a nop, while the update request/response stays stock; the
Facebook SDK's auto app events and advertiser id flags answer false. Anchors are the kept
com.soundhound.logger / appcommon class and method names and the public Facebook API. The
Localytics SDK itself keeps running (it registers and shows the app's push notifications), so its
own sessions, the customer id and two other profile writers (media provider, play count) still
reach Localytics. Runtime NOT_RUN.

## Until 25 December 2026, from inside the entry

2026-12-23: opt-in "Hide main tabs" (Playlists, History menu items). Anchors read in the 10.5.8 dex;
smoke test, real matcher
and CLI apply pass; runtime NOT_RUN.

## Newer notes
