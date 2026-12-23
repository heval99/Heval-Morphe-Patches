package app.template.extension.truecaller.glass;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.TargetApi;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityManager;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

/**
 * "Hide on scroll" (#279): slides the floating bar below the screen edge while the page scrolls down
 * and back while it scrolls up. Only the bar's translation changes, so the page keeps its bottom
 * padding and nothing jumps. The page's lists are the scrolling views BottomSpace pads; each window
 * scroll event compares their content offset (ScrollHiding.contentOffset) with the last one. The bar
 * comes back at the top of the list, on a tab change, when the list leaves the screen or can no longer
 * scroll, when the bar is hidden with the stock bar, and when it is detached. Decisions: ScrollHiding.
 */
@TargetApi(31) // only the glass bar uses it, and FloatingNavigationBar.install returns below MIN_SDK
final class HideOnScroll {

    private static final long SLIDE_MS = 300;

    /**
     * Moves early and settles late. An accelerating exit spent most of its time barely moving and then left
     * within a few frames, which looked like the bar just vanished (#279).
     */
    private static final Interpolator SLIDE = new PathInterpolator(0.4f, 0f, 0.2f, 1f);

    /** Per list: a child whose top tracks the content, and the content offset seen last. */
    private static final class Track {
        /** Weak: the list is a weak key, and a strong child would keep the list (and its page) alive. */
        WeakReference<View> anchor;

        int offset;
    }

    private final FloatingNavigationView bar;

    private final ScrollHiding hiding;

    private final int hiddenExtra;

    private final Map<View, Track> lists = new WeakHashMap<>();

    private final Rect visible = new Rect();

    private WeakReference<View> active;

    private boolean enabled;

    /** Whether the bar is out (or sliding out). */
    private boolean out;

    /**
     * Whether the bar's slide is not yet back at 0. Showing only undoes our own slide, so with the
     * setting off nothing here touches a translation the app may set.
     */
    private boolean moved;

    /** How far the bar is slid down now, in pixels. */
    private float position;

    private ValueAnimator sliding;

    HideOnScroll(FloatingNavigationView bar) {
        this.bar = bar;
        this.hiding = new ScrollHiding(GlassUnits.dp(bar.getContext(), ScrollHiding.THRESHOLD_DP));
        this.hiddenExtra = GlassUnits.dp(bar.getContext(), ScrollHiding.HIDDEN_EXTRA_DP);
    }

    /** The bar is out or on its way out, so it takes no touches. */
    boolean isOut() {
        return this.out;
    }

    /** The bar is out and at rest: nothing of it is on screen. */
    boolean isGone() {
        return this.out && this.sliding == null;
    }

    void setEnabled(boolean enabled) {
        this.enabled = enabled;
        if (!enabled) {
            show(false);
        }
    }

    /** A scrolling view of the page (BottomSpace found and padded it). */
    void track(View list) {
        if (list instanceof ViewGroup && !this.lists.containsKey(list)) {
            this.lists.put(list, new Track());
        }
    }

    /** A window scroll event: hide or show the bar by the list that moved the most. */
    void onScrolled(boolean touchingBar) {
        if (!this.enabled) {
            return;
        }
        View moved = null;
        int movedBy = 0;
        for (Map.Entry<View, Track> entry : this.lists.entrySet()) {
            final View list = entry.getKey();
            if (list == null) {
                continue;
            }
            final Track track = entry.getValue();
            if (!isOnScreen(list)) {
                track.anchor = null;
                continue;
            }
            final int dy = step((ViewGroup) list, track);
            if (Math.abs(dy) > Math.abs(movedBy)) {
                moved = list;
                movedBy = dy;
            }
        }
        if (moved == null) {
            return;
        }
        this.active = new WeakReference<>(moved);
        final boolean hide = this.hiding.onScroll(movedBy, !moved.canScrollVertically(-1), touchingBar,
                moved.getHeight() / 2);
        if (hide && !this.out && !touchExploration()) {
            slide(true, true);
        } else if (!hide && this.out) {
            slide(false, true);
        }
    }

    /**
     * Before each frame: brings a hidden bar back when the list that hid it is no longer on screen
     * or can no longer scroll up (another page, a page that cannot scroll, the list reset to its top).
     */
    void check() {
        if (!this.out) {
            return;
        }
        final View list = (this.active != null) ? this.active.get() : null;
        if (!this.enabled || list == null || !isOnScreen(list) || !list.canScrollVertically(-1)
                || touchExploration()) {
            show(true);
        }
    }

    /** Shows the bar (tab change, bar hidden or detached, setting off). */
    void show(boolean animate) {
        this.hiding.reset();
        if (this.out || this.moved) {
            slide(false, animate);
        }
    }

    /** Puts the bar back at once, without animation (failure fallback, detach). */
    void stop() {
        this.hiding.reset();
        if (this.out || this.moved) {
            this.out = false;
            this.moved = false;
            stopSliding();
            place(0f);
        }
    }

    private void slide(boolean hide, boolean animate) {
        this.out = hide;
        final float target = hide ? ScrollHiding.hiddenOffset(this.bar.getHeight(), bottomMargin(this.bar),
                this.hiddenExtra) : 0f;
        this.moved = true;
        stopSliding();
        if (!animate || !this.bar.isAttachedToWindow()) {
            place(target);
            this.moved = hide;
            return;
        }
        final ValueAnimator animator = ValueAnimator.ofFloat(this.position, target);
        animator.setDuration(SLIDE_MS);
        animator.setInterpolator(SLIDE);
        animator.addUpdateListener((frame) -> place((float) frame.getAnimatedValue()));
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator ended) {
                if (HideOnScroll.this.sliding == ended) { // not one that a newer slide replaced
                    HideOnScroll.this.sliding = null;
                    HideOnScroll.this.moved = hide;
                }
            }
        });
        this.sliding = animator;
        animator.start();
    }

    private void stopSliding() {
        final ValueAnimator running = this.sliding;
        this.sliding = null;
        if (running != null) {
            running.cancel();
        }
    }

    private void place(float position) {
        this.position = position;
        this.bar.setSlide(position);
    }

    /** How far the list's content moved since the last event, 0 when unknown (new anchor). */
    private static int step(ViewGroup list, Track track) {
        final View anchor = (track.anchor != null) ? track.anchor.get() : null;
        if (anchor == null || anchor.getParent() != list) {
            // A middle child: the least likely to be recycled before the next event.
            final int count = list.getChildCount();
            final View child = (count > 0) ? list.getChildAt(count / 2) : null;
            track.anchor = (child != null) ? new WeakReference<>(child) : null;
            track.offset = offset(list, child);
            return 0;
        }
        final int now = offset(list, anchor);
        final int dy = now - track.offset;
        track.offset = now;
        return dy;
    }

    private static int offset(ViewGroup list, View anchor) {
        return ScrollHiding.contentOffset(list.getScrollY(), (anchor != null) ? anchor.getTop() : 0);
    }

    /** Attached, shown and at least partly on screen (a ViewPager page swiped away is not). */
    private boolean isOnScreen(View view) {
        return view.isAttachedToWindow() && view.isShown() && view.getGlobalVisibleRect(this.visible);
    }

    /** With TalkBack exploring by touch the bar stays, so it can always be found. */
    private boolean touchExploration() {
        try {
            final AccessibilityManager accessibility = this.bar.getContext()
                    .getSystemService(AccessibilityManager.class);
            return accessibility != null && accessibility.isTouchExplorationEnabled();
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    private static int bottomMargin(View view) {
        return (view.getLayoutParams() instanceof ViewGroup.MarginLayoutParams margins) ? margins.bottomMargin : 0;
    }
}
