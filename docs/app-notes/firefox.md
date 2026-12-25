# Firefox

`org.mozilla.firefox`, `COMPATIBILITY_FIREFOX`. New notes go at the end; the rules are in [README.md](README.md).

## Until 25 December 2026, from above the entry in Constants.kt

Written 2026-10-18 against org.mozilla.firefox 158.0 (versionCode 2016189054 for x86_64 and
2016189050 for arm64-v8a, APKMirror standalone APKs), signer CN=Release Engineering,
O=Mozilla Corporation (cert SHA-256 a78b62a5...9b04). Fenix is built with -dontobfuscate and
GeckoView keeps its API, but R8 inlines single-caller getters and narrows signatures, so
anchors are class + name + parameters, never a fixed return type.
  - Disable telemetry: every Glean PingUploader that builds HttpStatus answers HttpStatus(200)
    at once (pings are dropped as sent); Settings telemetry / daily usage ping / marketing /
    experimentation getters are false; Adjust initSdk/enable/trackEvent/trackThirdPartySharing
    /gdprForgetMe return; SentryService.initIfNeeded returns and every CrashReporterService
    report overload (Sentry, Socorro) sends nothing; Nimbus.fetchExperiments returns.
  - Hide sponsored content: contile / Pocket sponsored stories / sponsored suggestions getters
    and isPocketSponsoredStoriesFeatureEnabled are false; MacTopSitesProvider.getTopSites
    answers EmptyList. Non-sponsored suggestions stay.
  - Enable about:config: GeckoRuntimeSettings$Builder.aboutConfigEnabled(Z) gets true.
  - Unlock secret settings: getShowSecretDebugMenuThisSession is true and FeatureFlags
    customExtensionCollectionFeature is stored true after its <clinit> store.
  - Hide promotional prompts: NimbusMessagingStorage.getNextMessage(String, List) is null,
    microsurveys off, MessageNotificationWorker succeeds at once, HomeActivity.onCreate's
    isDefaultBrowser result is true, the onboarding filter lambda drops the default-browser
    card (proved at patch time through OnboardingCardType and the WhenMappings switch) and
    the sync sign-in page, ContinuousOnboardingFeature.start returns, ShowReviewPromptBinding
    .onState returns Unit. Sign-in in the menu and settings is untouched.
  - Keep background tabs loaded (default off, experimental): ServiceAllocator$InstanceInfo
    .setPriorityLevel (162.0: ServiceAllocator$e.d) raises IDLE to BACKGROUND for content
    processes; tab reload cover on.
FirefoxSmokeTest passes; CLI applies all six without -f on both ABIs; the decompile check
found exactly the 18 intended classes changed. Emulator (morphe-play, API 35, x86_64)

2026-10-18, re-signed stock vs patched: no crash; no default-browser card or system prompt
(stock showed both), no sponsored shortcuts (stock: adidas, Trip.com), about:config opens,
Secret Settings / Install extension from file / custom collection shown, Data collection
toggles off, no Nimbus fetch in logcat, uBlock Origin installs from AMO and blocks. With
the tabs patch, background tab processes sat at adj 0-100 in the foreground (stock not
measured). Sponsored stories and sponsored suggestions did not appear on stock in that run,
so those two steps are bytecode-only. Re-signing may break Send Tab and web push.

2026-10-25: updated to version 158.0.2 (archive.mozilla.org, arm64-v8a 2016191570; x86_64
2016191574 read from Mozilla's x86_64 build; same Mozilla signer). FirefoxSmokeTest passes;
CLI (no -f) applies all 6 patches and only the intended 37 methods change (+1 helper).
Emulator not re-run for this bump.

2026-11-03: updated to 159.0 (Play arm64 build via gplaydl, versionCode 2016191887; x86_64
2016191886 read from Mozilla's archive x86_64 build, same signer; Mozilla's archive arm64
build is 2016191882), all 6 patches apply unchanged; smoke + CLI without -f.

2026-11-03 emulator: stock and patched cold starts OK, no crash.

2026-11-03 (#121): "DNS filter" (opt-in; options dohUrl, default CleanBrowsing Family, and
dohMode strict|fallback). The GeckoView half is shared with Focus (see there: the TRR mode /
URI / excluded-domains setters are pinned and GeckoRuntime.create applies them). Fenix only:
Settings.getDohSettingsMode() returns Engine$DohSettingsMode MAX (INCREASED for fallback),
and SettingsFragment.onResume passes false to the DNS over HTTPS preference's setVisible
(the value read from showDohEntryPoint$delegate), so the entry is hidden, not removed.
DoH exceptions the user adds are dropped. With Enable about:config a network.trr.* edit
lasts until the next restart. Strict means nothing resolves while the resolver is
unreachable. FirefoxSmokeTest (default and fallback options) passes on 159.0; not
runtime-tested.

2026-11-07: updated to 159.0.1 (Play arm64 build via gplaydl, versionCode 2016193999; x86_64
2016193998 read from Mozilla's archive x86_64 build, same Mozilla signer), all patches apply unchanged; smoke + CLI without -f.
Real-device check (Android 15, arm64), patched build: cold start to the welcome screen, no
crash log.

2026-11-13: updated to 160.0 (Play arm64 build, versionCode 2016194415; x86_64 2016194414
read from Mozilla's archive x86_64 build, same Mozilla signer). 160 dropped the notification,
widget and toolbar onboarding cards, so the card filter lambda now captures only the default
browser flag: Hide promotional prompts finds it as the Function1 whose <init> takes only
booleans, and the patch-time proof accepts the single if-ne case branch. Smoke + CLI without
-f; not runtime-tested.

2026-12-22: updated to version 162.0.2 (Play arm64 build, versionCode 2016202823, same signer), no patch code
changed. FirefoxSmokeTest PASS, CLI 2.7.0 --validate without -f applied all seven, full comparison: 33 changed
methods + 1 helper, as on 162.0.1. Runtime NOT_RUN.

## Until 25 December 2026, from inside the entry

2026-11-25: updated to version 161.0 (Play arm64 build, versionCode 2016197111, Mozilla
Release Engineering signer a78b62a5...9b04). Only the arm64 code was seen; the x86_64 code
was not checked, so it is not declared.

2026-12-03: updated to version 161.0.1 (Play arm64 build, versionCode 2016199487, same signer). All seven patches
apply (the Fenix code is not obfuscated: the patches find targets by name or shape; only the DNS filter uses Fingerprint
objects, the four shared GeckoView API fingerprints in shared/misc/dns); smoke test and CLI without -f verified; whole-APK
method diff: 43 changed methods + 1 added helper, all intended; runtime not run.

2026-12-10: updated to version 162.0 (Play arm64 build, versionCode 2016200159, same signer).

2026-12-11: re-anchored ServiceAllocator$e/b/d, the Nimbus fetch (AC superclass), the
renamed Kotlin Continuation/Flow/Unit shapes for MessageNotificationWorker and
ShowReviewPromptBinding, the DoH entry hiding (Settings.getShowDohEntryPoint call in
SettingsFragment.onResume) and the default-browser prompt guard (uc2$a.b(Context) in
HomeActivity.onCreate). FirefoxSmokeTest 1/0; CLI without -f applied all seven (output
AB78D3F559D1161D9160EBEEAB4F7BAC9E22095B4FFFCF5B36BCC84EF31369F9); independent apply
byte-identical (33 changed methods in 17 classes + 1 helper; the two 2026-12-11 fixes are
the only differences from the earlier output). Runtime NOT_RUN.

2026-12-17: updated to version 162.0.1 (Play arm64 build, versionCode 2016202079, same signer). FirefoxSmokeTest PASS;
CLI 2.7.0 without -f applied all seven; full comparison: 33 changed methods in 17 classes + 1 helper,
the same set as 162.0 (only R8 rename: the default-browser guard is now yc2$a.b). Runtime NOT_RUN.

2026-12-24: "Scroll with volume keys" (opt-in, see Brave) and "Strip tracking parameters" (opt-in, also
for Focus): every ClipboardManager.setPrimaryClip call and every text extra of an ACTION_SEND intent goes
through the extension, which leaves clips marked sensitive alone. Saved logins, the profiler and AndroidX
preferences keep the stock call. Found by the Android calls and kept packages. BrowserExtrasSmokeTest;
seen on the emulator. Firefox focuses a page only at its first touch, so the scroll keys focus it themselves.

## Newer notes
