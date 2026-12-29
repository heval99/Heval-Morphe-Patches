# Lemur Browser

`com.lemurbrowser.exts`, `COMPATIBILITY_LEMUR_BROWSER`. New notes go at the end; the rules are in [README.md](README.md).

## Until 25 December 2026, from above the entry in Constants.kt

Added 2026-12-20 (Morphe request board) on com.lemurbrowser.exts 2.7.6.049 (versionCode 276049, Play arm64-v8a
split set merged; signer CN=Lemur Browser, O=CQ, C=CN). No PairIP, no ad SDK: the ads are Lemur's own,
configured by its bootstrap server (placement banners and the app pop-up, sponsored home tiles, "ad" cards in
the Discover feed). VIP is not patched: a purchase counts only after login, when Lemur's backend verifies the
Play purchase token. Telemetry: Umeng, Firebase Analytics/Crashlytics/Sessions and two first-party beacons.
Disable ads: the placement lookup returns an empty list (its VIP answer), "ad" Discover articles are not
renderable, no server home tile is displayable. Disable telemetry: canCollectAnalytics false, Umeng preInit/init
return, the Firebase switches are forced, the search and launch beacons return (the country lookup stays).
Smoke test, the real probe (9/9 OK-unique), CLI without -f and the method comparisons pass. Runtime NOT_RUN: the
arm64 Chromium code crashes under the emulator's ARM translation (stock control crashes identically, SIGSEGV
in libchrome); Play serves no x86_64 split.

2026-12-20 (#288): "External download manager" (opt-in), the Chromium patch shared with Brave: the same kept
names (createDownloadInfo with the same 23 parameters, onDownloadItemCreated/Updated, SplitChromeApplication).
ChromiumDownloadsSmokeTest and probe OK-unique. The manifest declares the DownloadBroadcastManager cancel service
and QUERY_ALL_PACKAGES like Brave's; runtime NOT_RUN here (see above), demonstrated on Brave.

2026-12-24: "Scroll with volume keys" (opt-in, see Brave) and "Strip tracking parameters" (opt-in): the clipboard
call of Chromium's one (ClipData)V, the text extras of the share_origin intent builder and of the selected-text
share helper go through the extension, as in Brave's patch. BrowserExtrasSmokeTest; runtime NOT_RUN
(Lemur does not run on the emulator).

## Newer notes

2026-12-29 (#321): "Customize menu" (opt-in), one hide option per entry and a list of entries for the top. The phone menu is the dialog
`Ld37;`, built in the menu button's click handler (`Ls74;->onClick`, case 5) from `dialog_menu_bottom_web` or `dialog_menu_bottom`, new on every
open. `BottomMenuItem.createMenus` and its neighbours look like the menu but nothing calls them. The extension `lemurmenu` gets the finished
dialog right before `show()`, sets rows GONE and moves rows inside `ll_menu_actions_card`; clicks belong to the row views, so moving is safe.
`Ld37;->f()` adds Home, Tabs, Community, Back, Forward and Open in app without a view id, so they are tagged there with the button's number.
It does the same for a button the user chose for the toolbar that has no room there (numbers from 101): Window Management 120, Add to screen 121,
Super Video 122 and Devtools 126 have the text of a normal row and go with it; the other such buttons cannot be hidden.
The app pins the height of a long menu (72% of the screen) first; it is measured again after hiding. Tablets and custom tabs use Chromium's own
menu and stay stock. Two "desktop" entries: the icon `shortcut_desktop` (page mode) and the row `action_chrome_style` ("Use desktop mode", the
tab layout); the reporter wants the row gone. Runtime NOT_RUN (Lemur does not run on the emulator).
