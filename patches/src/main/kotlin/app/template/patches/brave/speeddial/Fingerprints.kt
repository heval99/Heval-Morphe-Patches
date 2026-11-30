package app.template.patches.brave.speeddial

import app.morphe.patcher.Fingerprint
import com.android.tools.smali.dexlib2.AccessFlags

internal const val NTP_LAYOUT = "Lorg/chromium/chrome/browser/ntp/BraveNewTabPageLayout;"
internal const val BOOKMARK_BRIDGE = "Lorg/chromium/chrome/browser/bookmarks/BookmarkBridge;"
internal const val BOOKMARK_MODEL = "Lorg/chromium/chrome/browser/bookmarks/BookmarkModel;"
internal const val BOOKMARK_ID = "Lorg/chromium/components/bookmarks/BookmarkId;"
internal const val BOOKMARK_ITEM = "Lorg/chromium/components/bookmarks/BookmarkItem;"
internal const val BOOKMARK_ACTIVITY = "Lorg/chromium/chrome/browser/app/bookmarks/BookmarkActivity;"
internal const val PROFILE_TYPE = "Lorg/chromium/chrome/browser/profiles/Profile;"
internal const val TAB_INTERFACE = "Lorg/chromium/chrome/browser/tab/Tab;"
internal const val TAB_IMPL = "Lorg/chromium/chrome/browser/tab/TabImpl;"
internal const val GURL = "Lorg/chromium/url/GURL;"
internal const val GURL_PARSED = "Lorg/chromium/url/Parsed;"
internal const val LOAD_URL_PARAMS = "Lorg/chromium/content_public/browser/LoadUrlParams;"
internal const val BROWSER_CONTEXT_HANDLE_TYPE = "Lorg/chromium/content_public/browser/BrowserContextHandle;"
internal const val LARGE_ICON_CALLBACK = "Lorg/chromium/components/favicon/LargeIconBridge\$LargeIconCallback;"

// BraveNewTabPageLayout.onFinishInflate(): inflates the Most Visited stub (inflatedId mv_tiles_container) and
// stores the result in a ViewGroup field; the speed dial goes in right after that view.
internal object NtpFinishInflateFingerprint : Fingerprint(
    definingClass = NTP_LAYOUT,
    name = "onFinishInflate",
    returnType = "V",
    parameters = emptyList(),
)

// BookmarkModel.getForProfile(Profile) (B in 1.100.59): the only static (Profile)BookmarkModel on the class.
internal object BookmarkModelForProfileFingerprint : Fingerprint(
    definingClass = BOOKMARK_MODEL,
    returnType = BOOKMARK_MODEL,
    parameters = listOf(PROFILE_TYPE),
    custom = { method, _ -> AccessFlags.STATIC.isSet(method.accessFlags) },
)

// BookmarkBridge.getBookmarkById(BookmarkId) (j): the only (BookmarkId)BookmarkItem on the class.
internal object BookmarkGetItemFingerprint : Fingerprint(
    definingClass = BOOKMARK_BRIDGE,
    returnType = BOOKMARK_ITEM,
    parameters = listOf(BOOKMARK_ID),
)

// BookmarkBridge.getChildIds(BookmarkId) (l): the only (BookmarkId)ArrayList on the class.
internal object BookmarkChildIdsFingerprint : Fingerprint(
    definingClass = BOOKMARK_BRIDGE,
    returnType = "Ljava/util/ArrayList;",
    parameters = listOf(BOOKMARK_ID),
)

// BookmarkBridge.deleteBookmark(BookmarkId) (d): the only (BookmarkId)V on the class.
internal object BookmarkDeleteFingerprint : Fingerprint(
    definingClass = BOOKMARK_BRIDGE,
    returnType = "V",
    parameters = listOf(BOOKMARK_ID),
)

// BookmarkBridge.finishLoadingBookmarkModel(Runnable) (f): runs now if loaded, else after the load.
internal object BookmarkRunAfterLoadedFingerprint : Fingerprint(
    definingClass = BOOKMARK_BRIDGE,
    returnType = "V",
    parameters = listOf("Ljava/lang/Runnable;"),
)

// The @CalledByNative BookmarkItem factory (kept name): its iputs name the BookmarkItem fields.
internal object CreateBookmarkItemFingerprint : Fingerprint(
    definingClass = BOOKMARK_BRIDGE,
    name = "createBookmarkItem",
    returnType = BOOKMARK_ITEM,
)

// BookmarkUtils.addBookmarkInternal (f82.a in 1.100.59 arm64, i72 on x86_64). Its class also holds the static
// (BookmarkModel, BookmarkId)I folder classifier that names every top-level folder getter.
internal object AddBookmarkFingerprint : Fingerprint(
    returnType = BOOKMARK_ID,
    parameters = listOf(
        "Landroid/content/Context;", PROFILE_TYPE, BOOKMARK_MODEL, "Ljava/lang/String;", GURL, BOOKMARK_ID, "I", "Z",
    ),
    strings = listOf("enhanced_bookmark_last_used_parent_folder", "Bookmarks.AddBookmarkType"),
    custom = { method, _ -> AccessFlags.STATIC.isSet(method.accessFlags) },
)

// GURL.init(String spec, boolean isValid, Parsed) (@CalledByNative, kept): the spec goes into the String field.
internal object GurlInitFingerprint : Fingerprint(
    definingClass = GURL,
    name = "init",
    returnType = "V",
    parameters = listOf("Ljava/lang/String;", "Z", GURL_PARSED),
)

// LargeIconBridge.getLargeIconForUrl(GURL, int, int, LargeIconCallback) (kda.b): the class is renamed, the
// callback interface is kept.
internal object LargeIconForUrlFingerprint : Fingerprint(
    returnType = "Z",
    parameters = listOf(GURL, "I", "I", LARGE_ICON_CALLBACK),
)

// Tab.loadUrl(LoadUrlParams) (k on arm64, l on x86_64): the extension's TabBridge finds it at runtime by this
// parameter type; the patch only checks it is still there, exactly once.
internal object TabLoadUrlFingerprint : Fingerprint(
    definingClass = TAB_INTERFACE,
    parameters = listOf(LOAD_URL_PARAMS),
)
