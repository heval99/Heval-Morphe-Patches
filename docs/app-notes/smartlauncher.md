# Smart Launcher

`ginlemon.flowerfree`, `COMPATIBILITY_SMARTLAUNCHER`. New notes go at the end; the rules are in [README.md](README.md).

## Until 25 December 2026, from above the entry in Constants.kt

Checked 2026-11-21 against ginlemon.flowerfree 6.6 build 026 (versionCode 660260; Play arm64
split set merged with APKEditor, signer CN=vincenzo colucci, SHA-256 dbc3effb...2de60).
App code is R8-renamed (ginlemon.flower.App, Lz99, Ld74...), so every anchor is a library API,
a stable string or a shape. Disable telemetry: (1) the no-arg boolean method that reads a
FirebaseAnalytics field and calls Boolean.valueOf is the inlined
setAnalyticsCollectionEnabled(userChoice); false is loaded into its argument register before
the call, so Firebase and the app's own flag stay off at start and on every preference change;
(2) FirebaseAnalytics.logEvent, the only (String, Bundle) void in the kept class, returns at
once; (3) Crashlytics' renamed setCrashlyticsCollectionEnabled(boolean) (the (Z)V holding
"firebase_crashlytics_collection_enabled" next to SharedPreferences.Editor.putBoolean) gets
its parameter overwritten with false. Hide promotions: the remote-config data class is found
by its toString prefix "SLConfig(isDefaultConfig="; its single constructor (one build path
for the default and the fetched config) gets isRatingActivityEnabled,
isScheduledPromoEnabled, isSeasonalPromoEnabled, showSurveyTip and enableProBanner set to
false and periodicPromoSchedule set to "" at entry. The property-to-parameter map is derived
at patch time from the toString labels and checked against the constructor types (026 and 029,
checked in the 029 decompile: p6, p12, p13, p25, p28 and p16). The schedule reader tests length() > 0 before parsing, so ""
is safe. The Play review prompt is gated by isRatingActivityEnabled (its guard returns false when the flag is false), so it needs no hook.
Spoof signature (a dependency of both patches): App.onCreate starts a coroutine that reads
getPackageInfo(pkg, GET_SIGNATURES).signatures[0], takes its SHA-1 and, when it equals neither
0C6F28FE... nor DFAAB993DE750D7B5430BBD4217472311D94F9D0, logs "Not genuine apk..." and calls
System.exit(0), so a re-signed build would close at start. The Play certificate read from the
v3 block (SHA-256 dbc3effb...) has SHA-1 dfaab993de750d7b5430bbd4217472311d94f9d0, the second
constant, so the shared spoof satisfies the check. The other signature reader, a static int
method that calls getPackageInfo("ginlemon.flower.slcompanionapp", 0x40), inspects the
companion app, not this one, so the spoof (own package only) leaves it alone.
Enable Premium: ported from MrCool-888/mrcool-patches (GPL-3.0), adapted from
hoo-dles/morphe-patches (copyright 2026 Hoo-dles, GPL-3.0). The PurchasableItems holder's
static initializer gets the "lifetime" item set to true through its own setter and fires
"ginlemon.action.hasPremiumAccessChanged", so feature gates, the licence provider and widgets
see one consistent Pro state; the Play Billing refresh's revoke flag is forced false, because
a sideloaded app gets no purchases and the stock refresh would clear that state again.
Fix Galaxy Buds3 Pro widget: ported from the same project. Samsung's provider still points at
the One UI 6/7 configure activity, which redirects without forwarding the launcher's result,
so both stock config launches are replaced with a helper that starts
WidgetSettingActivityUI85 directly on One UI >= 80500 (Buds package, same profile, activity
exported/enabled), otherwise falls back. The size publisher is wrapped for Buds so only the
current measurement is reported (min = max = current) and the invalidation coroutine keeps
the last usable size; other widgets keep the stock path. Runtime NOT_RUN (needs a Galaxy
device with Buds3 Pro + One UI 8.5/9); smoke test, CLI and decompile only.
No ad SDK in dex (only the gms ads-identifier from Firebase measurement; no
MobileAds/AdView/MAX); Disable ads not applicable and not shipped.
Runtime not run (NOT_RUN); smoke test, CLI without -f and apkanalyzer only.

2026-11-30: updated to 6.6 build 029 (versionCode 660290), the build issue #196 asked for, now
served by Google Play (fetched with goopdl, device profile B1 = Galaxy S25 Ultra; Play split set
merged with APKEditor, same signer dbc3effb...2de60). Telemetry, promotions and the signature
spoof apply unchanged. The ported Enable Premium and Buds widget fingerprints pinned R8 names
(Lk19;, Lhec;, Laz4;, Laac;) that 029 renamed; they now match by shape plus stable strings
("billing_legacy_grants", "Cannot update widget size", "appWidgetSizes" in invokeSuspend), each
unique in 029. The licence refresh's revoke flag is now v18, which const/4 cannot address (rule
11; the one-instruction snippet failed with "Collection is empty"), so const/16 is used through
the checked helper. Smoke test, CLI without -f and decompile pass on 029; runtime NOT_RUN.

## Until 25 December 2026, from inside the entry

2026-12-07: updated to 6.6 build 030 (660300, Play arm64-v8a, same signer). SmartLauncherSmokeTest and CLI without -f verified; runtime NOT_RUN.

2026-12-15 (#196): opt-in "Hide hidden apps entry" (built 2026-11-27, unshipped until now): both drawer
menu builders drop the Hidden apps entry (the Compose button stays as "Exit" while the list is open) and
holding the drawer title for 2 s opens the list through DrawerPanel's own opener, so the PIN/biometric
gate still applies. Drawer fingerprints OK-unique in the real probe; SmartLauncherSmokeTest and the
HoldGesture unit test pass; runtime NOT_RUN.

2026-12-19: updated to version 6.6 build 031 (versionCode 660310, Play, same signer). The widget
reconfiguration launch moved from a lambda invoke() into a plain R8-named method, so
WidgetReconfigurationFingerprint now takes the one app caller outside AppWidgetEncapsulationActivity;
the Drawer constructor has 19 registers (p0 = v16), so Hide hidden apps entry copies this to v1 first.
Smoke test, the matcher (CLI --validate), CLI without -f and the stock-vs-patched comparison pass. Runtime NOT_RUN.

2026-12-20: three additions on 6.6 build 031, each changing one constant argument (set before the call,
restored after it). Longer calendar look-ahead: the calendar widget's "Number of days to show" slider
(7..21 in steps of 7, default 14) ends at 91; found by string/prefCalendarLookaheadDaysTitle, not an R8 name.
(The registry's pref_calendar_look_ahead_hours default is read only by a change listener and was a no-op;
not used.) Shorter random wallpaper interval: the refresh period row's minimum 3600 s becomes 900 s
(WorkManager's shortest period). Hide promotions also starts the feed's Beaky News banner and tip dismissed.
Smoke test, the real probe (new fingerprints OK-unique), CLI without -f and the method comparisons pass.
Runtime on morphe-test: the slider stops at 91 and the widget at 56 days lists events 20 and 45 days out
(stock 14 days: none); the period dialog accepts 15 minutes and rejects 10 ("between 15 minutes and 30
days"). The Beaky banner did not show even with both flags false (feed conditions), so it is not observed.
Experimental options are already unlocked in stock by long-pressing Version info: no patch.

## Newer notes
