# 365Scores

`com.scores365`, `COMPATIBILITY_365SCORES`. New notes go at the end; the rules are in [README.md](README.md).

## Until 25 December 2026, from above the entry in Constants.kt

Verified 2026-08-19 against 365scores.apkm v14.8.8 (universal, Android 7.0+).
App uses Google Mobile Ads (AdMob) loaded via the Blaze GAM SDK wrapper.
MobileAds.initialize(Landroid/content/Context;)V and the (Context, Listener)
overload are both present unobfuscated in com.google.android.gms.ads.MobileAds.
Ad SDKs observed: Google Mobile Ads, Unity, InMobi, Vungle, Mintegral,
ByteDance Pangle, Meta Audience Network (all GAM-mediated).

Re-verified 2026-09-17 on 14.9.4 with morphe-cli -f: Disable ads still applies.

Re-verified 2026-09-28 on 14.9.5 (versionCode 1495, APKPure): both initialize
overloads are empty in the decompiled output.

Verified 2026-10-07 against 14.9.6 (versionCode 1496, APKPure XAPK merged): Disable
ads applies unchanged; Scores365SmokeTest passes.

2026-10-12, 14.9.6 (still the latest on APKMirror and APKPure): Disable ads also forces
every concrete showAdsForContext()/isBannerNeedToBeShown() app ad gate to false. Added
"Enable Premium" (EntitlementState constructor forces adsFree/tipster/plus/
delayedNotifications/notificationSounds true and its feature getters return true, since
the startup cache is read with Gson and skips the constructor; entitlements come from the
365 purchase gateway and are only mapped locally; the Remove ads screen reads its grace
start key "iabc_fnrts" under another name, because the forced state starts a grace period
that would make it show the purchase screen), "Disable update prompts" (BaseActivity and
BaseActionBarActivity onCreate no longer find the ForceUpdateDialog/NewVersionPopup
extras) and "GmsCore support" (shared builder, off by default; social login uses
play-services-auth GoogleSignIn, push uses FCM; signing cert SHA-1 47f994bd...f1a1 read
from the APKMirror bundle's v2/v3 block; launch activity com.scores365.ui.Splash; pulls in
"Spoof signature", which routes every getPackageInfo call through the signature extension
so Firebase's X-Android-Cert carries the original certificate and its API key stops
answering 403 API_KEY_ANDROID_APP_BLOCKED). Ideas
from github.com/0xtalos/365score-patches; its FirebaseAnalytics.logEvent hook has no
target in 14.9.6 (R8 removed the method), so no telemetry patch here. 14.9.4 and 14.9.5
were dropped from the targets: the new patches were only verified on 14.9.6. The GmsCore
"Clone" option renames the package, which Spoof signature does not follow (it spoofs
com.scores365 only), so keep Clone off when notifications matter.

2026-10-14: Disable ads also neutralises the other MobileAds statics (rule 9).

2026-10-17: updated to version 14.9.7 (versionCode 1497, APKMirror bundle arm64-v8a +
armeabi-v7a 480-640dpi, merged; signer CN=Roe Aharoni, O=365 Scores, SHA-1 47f994bd...f1a1,
the same key, with a Play source stamp). Every anchor is unchanged and unique; only R8 names
moved (the GMS common holder is now common/a; the ServiceCheck (int, Context) shape still
matches). 14.9.6 dropped (latest verified version only). CLI decompile-checked (every hook,
nothing dropped). Emulator 2026-10-17 (morphe-play with MicroG RE, stock control on the same
test key): no crash in 2 cold starts; the InMobi banners, in-list ad rows and sponsored
match creative are gone with no gap; the stock re-signed build gets Firebase Installations
403 API_KEY_ANDROID_APP_BLOCKED (push broken) while the patched one initialises Firebase
without it; following a match works. The battery-optimisation dialog leaks from the
finishing Splash (known GmsCore-check gap; no crash).
Rule 12, 2026-10-19 (CLI, no -f, default set plus GmsCore support, all Applied; aapt2 dump
resources stock vs patched, PUBLIC flags ignored): no string, plural or array value changes
and no entry is lost. Only the case-twin ids subTitle/subtitle, tvSubTitle/tvSubtitle and
tvToolTipText/tvTooltipText come back as id_0x... names (same IDs).

2026-12-17 (issue #264, no AppTarget change, static only on 15.0.4, runtime NOT_RUN): Patch settings also opens
on a long press of the dashboard top bar's profile picture (iv_top_profile_avatar) or the logo beside it
(iv_app_logo, for when the picture is hidden); taps stay stock. Anchor: the kept
DashboardTopBarBrandView.onAttachedToWindow()V, right after its single super call (p0, the brand view).
Scores365SmokeTest checks the call, p0 and the stock flag read that follows.

2026-12-23 (15.0.4, no AppTarget change; smoke, matcher, CLI apply; runtime NOT_RUN): "Hide match tabs", "Default match
tab" and "Hide competition cards" (all off by default). The match page's tab groups are filtered in their
builder (m08.I2) before they become pages, and a card's link to a hidden tab does nothing
(GameCenterBaseActivity.g); the start tab is written into the activity and its view model after the first
build (O0). The competition page's card map is filtered before it is sorted (cu3.r0). Disable nags also
answers false for the follow and notification popups through the same gate.

2026-12-24 (15.0.4, no AppTarget change, seen on the emulator): four opt-in patches: "Hide competition types", "Hide
competitions by name", "Hide finished matches" (All Scores) and "Copy match details" (an icon beside the back arrow).
The number beside a country is the server's and still counts hidden matches.

2026-12-24 (15.0.4, no AppTarget change): the pickers are sorted by sport and type, and by continent; "Only show
picked countries", "Hide countries in one sport" and lower leagues are new. One new hook, GamesObj.getCountries():
the country rows of "All scores" stayed for a hidden country. The merge of game responses no longer takes a response
whose games are all hidden for an empty one: hiding the first country emptied "All scores". Seen on the emulator.

## Until 25 December 2026, from inside the entry

2026-10-28: updated to 14.9.8 (versionCode 1498, APKPure arm64-v8a, same signer). 14.9.8
replaced the classic Google Mobile Ads SDK with the next-gen Ads SDK, which is compiled
into the app and R8-renamed to ads_mobile_sdk.*: there is no MobileAds.initialize and no
BaseAdView/AdLoader/InterstitialAd/RewardedAd/AppOpenAd left, so the old GMA hooks cannot
anchor. Disable ads now works at the app layer: EntitlementRepository's "ads removed" gate
(the ()Z logging "isUserAdsRemoved=", uej.e in 14.9.8) and its sibling that reads
forceShowAds + IsUserRemovedAdsPackageBuying (uej.a) both answer true, and every
per-activity showAdsForContext/isBannerNeedToBeShown gate still answers false. Every
banner, interstitial, in-feed/MPU, AllScores and betting-promo path checks those gates,
so the app now behaves as ad-free and the betting promos (BPMB) are blocked too. The
per-activity presence check uses GameCenterBaseActivity (BaseActionBarActivity was renamed
u41). Disable update prompts anchors on the onCreate(Bundle) shape (both extras) instead
of the two class names.

2026-11-03: updated to 14.9.9 (versionCode 1499, Play arm64 build via gplaydl, same
signer). All five patches apply unchanged (the ads-removed gate is oij.e in 14.9.9):
Scores365SmokeTest passes and the smoke test applies all five; a CLI run without -f applied the three default ones. 2026-11-03 emulator on 14.9.9 (patched build of the release batch, stock control): two cold starts, no crash.

2026-11-03: updated to 15.0.0 (versionCode 1500, Play arm64 build via gplaydl, same
signer 08ab8092...963b). All five patches apply unchanged (the ads-removed gate is wij.e,
the two update readers are x41/y41.onCreate): Scores365SmokeTest passes and a CLI run
without -f with all five enabled applied them; the gates, readers, EntitlementState and Splash hook
decompile as patched. Rule 12 (aapt2, with GmsCore support): no value changes, only the
same three case-twin id pairs come back as id_0x... names. 2026-11-03 emulator: two patched cold starts, no crash.

2026-11-08: added "Spoiler-free mode" (phase 1: notification handler prologue, match and
competition page toggles, list row formatter + binder, ScoreBoxView header; extensions/scores365
store with one switch per surface). Smoke test only; not run on a device.

2026-11-09: the app now has Patch settings: a "Patch settings" row ends the Settings page's
list (built like the dev-only "Change Server" row, id 0x5EE7; the row click handler asks
SettingsEntry first), and Spoiler-free mode's master and five surfaces are Patch settings
switches (the marks still live in the extension's own store). Smoke test and a CLI run without
-f applied it and the patched list builder, click hook and registry were inspected; not run on a
device. Rule 12 (aapt2): only the case-twin id pairs (subTitle/subtitle, tvSubTitle/tvSubtitle,
tvToolTipText/tvTooltipText) come back as id_0x... names.

2026-11-09: added "Hide competitions" and "Hide countries" (Patch settings lists; GamesObj.getGames()
and getCompetitions() return a filtered copy via extensions/scores365 ListFilters). Smoke test and a CLI
run without -f applied them and the patched getters were inspected; not run on a device.

2026-11-09: added "AMOLED black" (opt-in resource patch: five dark_theme_* colors in values/colors.xml,
each checked against its stock value; the dark background was already #000000). A CLI run without
-f changed exactly those five values in the resource table (aapt2 diff); not run on a device.

2026-11-12: updated to 15.0.1 (versionCode 1501, Play arm64 merged, same signer). Probe: all nine
fingerprints OK-unique, all patches apply unchanged; smoke + CLI without -f; not run on a device.

2026-11-22: updated to 15.0.2 (versionCode 1502, Play, same signer). Smoke test passes, no anchor changes. Smoke test, CLI 2.1.1 without -f and a 277-method whole-APK diff (mapped to the intended and rebuilt methods) done; not run on a device.

2026-11-27: updated to 15.0.3 (versionCode 1503, Play, same signer). Scores365 + clone smoke tests and CLI without -f done; not run on a device.

2026-12-10: updated to 15.0.4 (versionCode 1504, Play, same signer). 2026-12-11: re-anchored
the settings builder/click; the premium grace-key rename was removed; smoke 1/0 both; CLI
without -f applied all 10 (output
650554549AF1F79F996F53EA98FB6AE64651C8F772DD8F9B056B84134041458B); independent apply
byte-identical. Runtime NOT_RUN.

2026-12-20 (15.0.4, no target change): new Disable nags (the static popup gate called by the decision method
with MIN_DAYS_RATE_US_MSG / WIZARD_POPUP_ACTIVATION / EncourageMe answers false for RateUs, TournamentPromotion
and EncourageOnboarding; the my_scores_sorting_switch_popup_shown read is forced true; the Play in-app update
branch stays) and Hide main tabs (Patch settings switches for News, Following, Picks, Betting and Promotion:
the getMenuItems builder's returns are filtered, a hidden selected or deep-linked tab takes the stock Scores
path). MainTabsTest passes. Smoke test, real matcher (new fingerprints OK-unique), CLI apply without -f and a
stock-vs-patched comparison pass. Emulator: all five switches leave only Scores (after rotation, theme and recreation
too), no crash; the rate-us, promotion and wizard pop-ups were not triggered (session-gated).

2026-12-21 (15.0.4, no target change): new Disable telemetry and Keep screen on during matches.
Disable telemetry: the in-house analytics facade's single sink (the static void taking the event
class whose toString starts "AnalyticsEvent(eventName=", in the class holding the "app moved to
background, submitting analytics data" line; p00.l in 15.0.4) returns at once, so nothing reaches
the Firehose recorders (its only subscribers; the rate-us and session logic do not read it).
Firebase via forceFirebaseManifestSwitches (Analytics + ad ID, Sessions, Performance; Crashlytics
through the synchronized arbiter getter found by shape, log line stripped: k35.m). AppsFlyerLib
subclass start/logEvent/logSession/logAdRevenue return; Facebook core logEvent returns, auto-log
(instance ()Z here) and advertiser ID getters answer false. Messaging, Installations, Remote Config,
the unused TikTok SDK and the user's "send logs" button are untouched. Keep screen on during
matches: Patch settings switch (patch on, switch off) hooking GameCenterBaseActivity.onResume/onPause
(ScreenOn adds/clears FLAG_KEEP_SCREEN_ON). Smoke test (Scores365SmokeTest + Clone) passes; runtime NOT_RUN.

## Newer notes
