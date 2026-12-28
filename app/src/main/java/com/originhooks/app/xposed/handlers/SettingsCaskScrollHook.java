package com.originhooks.app.xposed.handlers;

import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.AbsListView;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.content.SharedPreferences;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Zero-GC-allocation, 120Hz-optimized iPhone Cask scroll hook for Settings & Vivo companion apps.
 *
 * v4.1 Optimizations:
 *  - Double-buffered IdentityHashMap swap in RecyclerView (ZERO per-frame map allocations / GC pauses!).
 *  - Cached row list per ScrollView/NestedScrollView (ZERO per-frame View-tree walks & RowEntry allocations!).
 *  - Cached scroll-container type check (avoids String.contains() on every View.onScrollChanged tick).
 *  - Per-frame animation cap (max 5 rows per scroll tick) prevents animator storms during fast flings.
 */
public final class SettingsCaskScrollHook {
    private static final String TAG = SettingsCaskConfig.TAG + ".Scroll";
    private static final long VIEW_RETRIGGER_COOLDOWN_MS = 260L;
    private static final long ROW_CACHE_TTL_MS = 1800L;
    private static final int MAX_ANIMS_PER_FRAME = 5;

    private static final class ListScrollState {
        boolean initialized;
        int prevFirstPos = -1;
        int prevLastPos = -1;
        int prevFirstTop = 0;
        int lastCount = -1;
        int lastDy = 0;
        final HashSet<Integer> seenPositions = new HashSet<>();
    }

    private static final class RvScrollState {
        boolean initialized;
        int rowCounter = 0;
        IdentityHashMap<View, Boolean> prevVisible = new IdentityHashMap<>(24);
        IdentityHashMap<View, Boolean> scratchVisible = new IdentityHashMap<>(24);
        final WeakHashMap<View, Boolean> seenOnce = new WeakHashMap<>();
    }

    private static final class ScrollContainerState {
        final WeakHashMap<View, Boolean> seenOnce = new WeakHashMap<>();
        final ArrayList<RowEntry> cachedRows = new ArrayList<>(32);
        int cachedRootHeight = -1;
        int cachedRootChildren = -1;
        long cachedAtMs = 0L;
        float cachedDensity = 0f;
        int rowCounter = 0;
    }

    private static final class RowEntry {
        final View view;
        final int top;
        final int bottom;

        RowEntry(View view, int top, int bottom) {
            this.view = view;
            this.top = top;
            this.bottom = bottom;
        }
    }

    public interface PrefsProvider {
        SharedPreferences get();
    }

    private final XposedInterface module;
    private final PrefsProvider prefsProvider;
    private final Map<Object, ListScrollState> listStates = Collections.synchronizedMap(new WeakHashMap<>());
    private final Map<Object, RvScrollState> rvStates = Collections.synchronizedMap(new WeakHashMap<>());
    private final Map<Object, ScrollContainerState> scrollStates = Collections.synchronizedMap(new WeakHashMap<>());
    private final Map<Object, Boolean> scrollContainerTypeCache = Collections.synchronizedMap(new WeakHashMap<>());
    private final Map<View, Long> lastAnimatedAt = Collections.synchronizedMap(new WeakHashMap<>());

    private Class<?> androidxRvClass;
    private Class<?> internalRvClass;
    private Class<?> nestedScrollViewClass;

    private volatile boolean installed;
    private volatile boolean cleanedUp;
    private volatile boolean enabledCached;
    private volatile SettingsCaskConfig.Snapshot configCached = SettingsCaskConfig.Snapshot.defaults();

    public SettingsCaskScrollHook(XposedInterface module) {
        this(module, null);
    }

    public SettingsCaskScrollHook(XposedInterface module, PrefsProvider prefsProvider) {
        this.module = module;
        this.prefsProvider = prefsProvider;
    }

    public void install(ClassLoader cl) {
        if (installed || cleanedUp || cl == null) return;
        installed = true;
        refreshConfig();
        try {
            nestedScrollViewClass = Class.forName("androidx.core.widget.NestedScrollView", false, cl);
        } catch (Throwable ignored) {}

        installAbsListViewHooks();
        androidxRvClass = installRecyclerViewHooksForClass(cl, "androidx.recyclerview.widget.RecyclerView");
        internalRvClass = installRecyclerViewHooksForClass(cl, "com.android.internal.widget.RecyclerView");
        installScrollContainerHooks();
    }

    // ==================== 1. AbsListView / ListView / GridView ====================

    private void installAbsListViewHooks() {
        int hooked = 0;
        try {
            for (Method m : AbsListView.class.getDeclaredMethods()) {
                String name = m.getName();
                if ("invokeOnItemScrollListener".equals(name) && m.getParameterTypes().length == 0) {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(new XposedInterface.Hooker() {
                            @Override
                            public Object intercept(XposedInterface.Chain chain) throws Throwable {
                                if (cleanedUp) return chain.proceed();
                                Object res = chain.proceed();
                                if (cleanedUp) return res;
                                Object self = chain.getThisObject();
                                if (enabledCached && self instanceof AbsListView) {
                                    onAbsListViewScrolled((AbsListView) self);
                                }
                                return res;
                            }
                        });
                    hooked++;
                } else if ("trackMotionScroll".equals(name) && m.getParameterTypes().length == 2) {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(new XposedInterface.Hooker() {
                            @Override
                            public Object intercept(XposedInterface.Chain chain) throws Throwable {
                                if (cleanedUp) return chain.proceed();
                                Object self = chain.getThisObject();
                                int incDy = toInt(chain.getArg(1));
                                if (enabledCached && self instanceof AbsListView && incDy != 0) {
                                    ListScrollState st = getListState(self);
                                    st.lastDy = -incDy;
                                }
                                Object res = chain.proceed();
                                if (cleanedUp) return res;
                                if (enabledCached && self instanceof AbsListView) {
                                    onAbsListViewScrolled((AbsListView) self);
                                }
                                return res;
                            }
                        });
                    hooked++;
                }
            }

            for (Method m : ViewGroup.class.getDeclaredMethods()) {
                if ("detachViewsFromParent".equals(m.getName()) && m.getParameterTypes().length == 2) {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(new XposedInterface.Hooker() {
                            @Override
                            public Object intercept(XposedInterface.Chain chain) throws Throwable {
                                if (cleanedUp) return chain.proceed();
                                Object self = chain.getThisObject();
                                if (enabledCached && self instanceof AbsListView) {
                                    AbsListView lv = (AbsListView) self;
                                    int start = toInt(chain.getArg(0));
                                    int count = toInt(chain.getArg(1));
                                    int end = Math.min(lv.getChildCount(), start + count);
                                    for (int i = Math.max(0, start); i < end; i++) {
                                        View c = lv.getChildAt(i);
                                        if (c != null) SettingsCaskAnimator.reset(c);
                                    }
                                }
                                return chain.proceed();
                            }
                        });
                    hooked++;
                    break;
                }
            }
            module.log(4, TAG, "Installed AbsListView Cask hooks (" + hooked + ")");
        } catch (Throwable t) {
            module.log(5, TAG, "AbsListView Cask hooks error", t);
        }
    }

    private void onAbsListViewScrolled(AbsListView lv) {
        try {
            int childCount = lv.getChildCount();
            if (childCount <= 0) return;

            int firstPos = lv.getFirstVisiblePosition();
            int lastPos = firstPos + childCount - 1;
            int adapterCount = lv.getCount();
            View firstChild = lv.getChildAt(0);
            int firstTop = firstChild != null ? firstChild.getTop() : 0;

            ListScrollState st = getListState(lv);
            SettingsCaskConfig.Snapshot cfg = configCached;

            if (!st.initialized || st.lastCount != adapterCount
                    || Math.abs(firstPos - st.prevFirstPos) > Math.max(16, childCount + 8)) {
                st.initialized = true;
                st.prevFirstPos = firstPos;
                st.prevLastPos = lastPos;
                st.prevFirstTop = firstTop;
                st.lastCount = adapterCount;
                st.seenPositions.clear();
                for (int p = firstPos; p <= lastPos; p++) {
                    st.seenPositions.add(p);
                }
                return;
            }

            if (firstPos == st.prevFirstPos && lastPos == st.prevLastPos) {
                if (firstTop != st.prevFirstTop) {
                    st.lastDy = st.prevFirstTop - firstTop;
                    st.prevFirstTop = firstTop;
                }
                return;
            }

            long now = SystemClock.uptimeMillis();
            if (lastPos > st.prevLastPos) {
                int startPos = Math.max(firstPos, st.prevLastPos + 1);
                int batch = 0;
                for (int pos = startPos; pos <= lastPos && batch < MAX_ANIMS_PER_FRAME; pos++) {
                    int idx = pos - firstPos;
                    if (idx >= 0 && idx < childCount) {
                        View child = lv.getChildAt(idx);
                        if (child != null && (cfg.alwaysAnimate || st.seenPositions.add(pos))) {
                            if (markAnimatedNow(child, now)) {
                                SettingsCaskAnimator.animate(lv, child, true, pos, (long) batch * cfg.staggerMs, cfg);
                                batch++;
                            }
                        }
                    }
                }
            }

            if (firstPos < st.prevFirstPos) {
                int endPos = Math.min(lastPos, st.prevFirstPos - 1);
                int batch = 0;
                for (int pos = endPos; pos >= firstPos && batch < MAX_ANIMS_PER_FRAME; pos--) {
                    int idx = pos - firstPos;
                    if (idx >= 0 && idx < childCount) {
                        View child = lv.getChildAt(idx);
                        if (child != null && (cfg.alwaysAnimate || st.seenPositions.add(pos))) {
                            if (markAnimatedNow(child, now)) {
                                SettingsCaskAnimator.animate(lv, child, false, pos, (long) batch * cfg.staggerMs, cfg);
                                batch++;
                            }
                        }
                    }
                }
            }

            st.prevFirstPos = firstPos;
            st.prevLastPos = lastPos;
            st.prevFirstTop = firstTop;
            st.lastCount = adapterCount;
        } catch (Throwable ignored) {}
    }

    // ==================== 2. RecyclerView (Zero-Allocation Double-Buffered!) ====================

    private Class<?> installRecyclerViewHooksForClass(ClassLoader cl, String className) {
        try {
            Class<?> rvClass = Class.forName(className, false, cl);
            int hooked = 0;

            try {
                Method dispatchOnScrolled = rvClass.getDeclaredMethod("dispatchOnScrolled", int.class, int.class);
                module.hook(dispatchOnScrolled)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(new XposedInterface.Hooker() {
                        @Override
                        public Object intercept(XposedInterface.Chain chain) throws Throwable {
                            if (cleanedUp) return chain.proceed();
                            Object res = chain.proceed();
                            if (cleanedUp || !enabledCached) return res;
                            Object self = chain.getThisObject();
                            if (self instanceof ViewGroup) {
                                int dx = toInt(chain.getArg(0));
                                int dy = toInt(chain.getArg(1));
                                onRecyclerViewScrolled((ViewGroup) self, dx, dy);
                            }
                            return res;
                        }
                    });
                hooked++;
            } catch (Throwable ignored) {}

            try {
                Method dispatchChildDetached = rvClass.getDeclaredMethod("dispatchChildDetached", View.class);
                module.hook(dispatchChildDetached)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(new XposedInterface.Hooker() {
                        @Override
                        public Object intercept(XposedInterface.Chain chain) throws Throwable {
                            if (cleanedUp) return chain.proceed();
                            if (enabledCached) {
                                Object self = chain.getThisObject();
                                Object arg0 = chain.getArg(0);
                                if (arg0 instanceof View) {
                                    View child = (View) arg0;
                                    SettingsCaskAnimator.reset(child);
                                    if (self != null) {
                                        RvScrollState st = rvStates.get(self);
                                        if (st != null) {
                                            st.prevVisible.remove(child);
                                        }
                                    }
                                }
                            }
                            return chain.proceed();
                        }
                    });
                hooked++;
            } catch (Throwable ignored) {}

            module.log(4, TAG, "Installed " + className + " Cask hooks (" + hooked + ")");
            return rvClass;
        } catch (Throwable t) {
            return null;
        }
    }

    private void onRecyclerViewScrolled(ViewGroup rv, int dx, int dy) {
        try {
            int childCount = rv.getChildCount();
            int topBound = rv.getPaddingTop();
            int bottomBound = rv.getHeight() - rv.getPaddingBottom();
            if (childCount <= 0 || bottomBound <= topBound) return;

            RvScrollState st = getRvState(rv);

            if (dy == 0) {
                if (dx == 0) {
                    st.prevVisible.clear();
                    for (int i = 0; i < childCount; i++) {
                        View c = rv.getChildAt(i);
                        if (c != null && c.getBottom() > topBound && c.getTop() < bottomBound) {
                            st.prevVisible.put(c, Boolean.TRUE);
                            if (!st.initialized) {
                                st.seenOnce.put(c, Boolean.TRUE);
                            }
                        }
                    }
                    st.initialized = true;
                }
                return;
            }

            if (Math.abs(dy) < Math.abs(dx)) return;

            SettingsCaskConfig.Snapshot cfg = configCached;
            boolean scrollingDown = dy > 0;
            // Reuse scratchVisible buffer (ZERO allocations per 120Hz frame!)
            IdentityHashMap<View, Boolean> nowVisible = st.scratchVisible;
            nowVisible.clear();
            long now = SystemClock.uptimeMillis();
            int batch = 0;

            for (int i = 0; i < childCount; i++) {
                View c = rv.getChildAt(i);
                if (c == null || c.getVisibility() != View.VISIBLE) continue;

                int cTop = c.getTop();
                int cBottom = c.getBottom();
                boolean isVis = cBottom > topBound && cTop < bottomBound;

                if (isVis) {
                    nowVisible.put(c, Boolean.TRUE);
                    boolean wasVis;
                    if (st.initialized) {
                        wasVis = st.prevVisible.containsKey(c);
                    } else {
                        int oldTop = cTop + dy;
                        int oldBottom = cBottom + dy;
                        wasVis = oldBottom > topBound && oldTop < bottomBound;
                    }

                    if (!wasVis) {
                        boolean allowed = cfg.alwaysAnimate || !st.seenOnce.containsKey(c);
                        st.seenOnce.put(c, Boolean.TRUE);
                        if (allowed && batch < MAX_ANIMS_PER_FRAME && markAnimatedNow(c, now)) {
                            int rowIdx = st.rowCounter++;
                            SettingsCaskAnimator.animate(rv, c, scrollingDown, rowIdx, (long) batch * cfg.staggerMs, cfg);
                            batch++;
                        }
                    } else if (!st.initialized) {
                        st.seenOnce.put(c, Boolean.TRUE);
                    }
                } else if (st.prevVisible.containsKey(c)) {
                    SettingsCaskAnimator.reset(c);
                }
            }

            // Swap reusable buffers (zero GC churn!)
            st.scratchVisible = st.prevVisible;
            st.prevVisible = nowVisible;
            st.initialized = true;
        } catch (Throwable ignored) {}
    }

    // ==================== 3. ScrollView / NestedScrollView (Cached Row Tree!) ====================

    private void installScrollContainerHooks() {
        try {
            Method onScrollChanged = View.class.getDeclaredMethod(
                "onScrollChanged", int.class, int.class, int.class, int.class
            );
            module.hook(onScrollChanged)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(new XposedInterface.Hooker() {
                    @Override
                    public Object intercept(XposedInterface.Chain chain) throws Throwable {
                        if (cleanedUp) return chain.proceed();
                        Object res = chain.proceed();
                        if (cleanedUp || !enabledCached) return res;
                        int t = toInt(chain.getArg(1));
                        int oldt = toInt(chain.getArg(3));
                        if (t == oldt) return res;
                        SettingsCaskConfig.Snapshot cfg = configCached;
                        if (!cfg.allContainers) return res;
                        Object self = chain.getThisObject();
                        if (isVerticalScrollContainerCached(self)) {
                            onScrollContainerScrolled((ViewGroup) self, t, oldt, cfg);
                        }
                        return res;
                    }
                });
            module.log(4, TAG, "Installed ScrollView / NestedScrollView Cask hooks");
        } catch (Throwable t) {
            module.log(5, TAG, "ScrollView Cask hooks error", t);
        }
    }

    private boolean isVerticalScrollContainerCached(Object obj) {
        if (!(obj instanceof ViewGroup)) return false;
        Boolean cached = scrollContainerTypeCache.get(obj);
        if (cached != null) return cached.booleanValue();

        boolean result = computeIsVerticalScrollContainer(obj);
        scrollContainerTypeCache.put(obj, result ? Boolean.TRUE : Boolean.FALSE);
        return result;
    }

    private boolean computeIsVerticalScrollContainer(Object obj) {
        if (obj instanceof ScrollView) return true;
        if (nestedScrollViewClass != null && nestedScrollViewClass.isInstance(obj)) return true;
        if (obj instanceof HorizontalScrollView || obj instanceof AbsListView) return false;
        if (isRecyclerView(obj)) return false;
        String simple = obj.getClass().getSimpleName();
        return simple.contains("ScrollView") && !simple.contains("Horizontal");
    }

    private boolean isRecyclerView(Object obj) {
        if (obj == null) return false;
        if (androidxRvClass != null && androidxRvClass.isInstance(obj)) return true;
        return internalRvClass != null && internalRvClass.isInstance(obj);
    }

    private void onScrollContainerScrolled(ViewGroup scroller, int scrollY, int oldScrollY,
                                           SettingsCaskConfig.Snapshot cfg) {
        try {
            int h = scroller.getHeight();
            if (h <= 0 || scroller.getChildCount() <= 0) return;

            int dy = scrollY - oldScrollY;
            if (dy == 0) return;
            if (oldScrollY == 0 && Math.abs(dy) > h) return;

            ScrollContainerState st = getScrollState(scroller);
            if (st.cachedDensity <= 0f) {
                st.cachedDensity = scroller.getResources().getDisplayMetrics().density;
            }
            float density = st.cachedDensity;

            View root = scroller.getChildAt(0);
            if (!(root instanceof ViewGroup)) return;
            ViewGroup rootVg = (ViewGroup) root;

            long now = SystemClock.uptimeMillis();
            int rootH = rootVg.getHeight();
            int rootKids = rootVg.getChildCount();

            // Rebuild cached row list ONLY when layout changed or TTL expired (ZERO per-frame tree walks!)
            if (st.cachedRows.isEmpty() || rootH != st.cachedRootHeight
                    || rootKids != st.cachedRootChildren
                    || (now - st.cachedAtMs) > ROW_CACHE_TTL_MS) {
                st.cachedRows.clear();
                collectAnimatableRows(rootVg, rootVg.getTop(), 0, density, st.cachedRows);
                st.cachedRootHeight = rootH;
                st.cachedRootChildren = rootKids;
                st.cachedAtMs = now;
            }

            ArrayList<RowEntry> rows = st.cachedRows;
            int rowCount = rows.size();
            if (rowCount == 0) return;

            int margin = Math.round(4f * density);
            int padTop = scroller.getPaddingTop();
            int padBot = scroller.getPaddingBottom();
            int winTop = scrollY + padTop;
            int winBottom = scrollY + h - padBot;
            int oldWinTop = oldScrollY + padTop;
            int oldWinBottom = oldScrollY + h - padBot;

            boolean scrollingDown = dy > 0;
            int batch = 0;

            for (int i = 0; i < rowCount; i++) {
                RowEntry entry = rows.get(i);
                int itemTop = entry.top;
                int itemBottom = entry.bottom;

                boolean nowVis = (itemBottom > winTop + margin) && (itemTop < winBottom - margin);
                boolean wasVis = (itemBottom > oldWinTop + margin) && (itemTop < oldWinBottom - margin);

                if (nowVis && !wasVis) {
                    boolean allowed = cfg.alwaysAnimate || !st.seenOnce.containsKey(entry.view);
                    st.seenOnce.put(entry.view, Boolean.TRUE);
                    if (allowed && batch < MAX_ANIMS_PER_FRAME && markAnimatedNow(entry.view, now)) {
                        int rowIdx = st.rowCounter++;
                        SettingsCaskAnimator.animate(
                            scroller, entry.view, scrollingDown, rowIdx, (long) batch * cfg.staggerMs, cfg
                        );
                        batch++;
                    }
                } else if (itemBottom <= winTop || itemTop >= winBottom) {
                    if (itemBottom > oldWinTop && itemTop < oldWinBottom) {
                        SettingsCaskAnimator.reset(entry.view);
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    private void collectAnimatableRows(ViewGroup container, int containerTop, int depth,
                                       float density, ArrayList<RowEntry> out) {
        int count = container.getChildCount();
        int minRowH = Math.round(16f * density);
        int maxLeafH = Math.round(210f * density);

        for (int i = 0; i < count; i++) {
            View child = container.getChildAt(i);
            if (child == null || child.getVisibility() != View.VISIBLE) continue;
            int ch = child.getHeight();
            if (ch < minRowH) continue;

            int top = containerTop + child.getTop();
            int bottom = top + ch;

            if (child instanceof AbsListView || child instanceof ScrollView
                    || child instanceof HorizontalScrollView || child instanceof WebView
                    || (nestedScrollViewClass != null && nestedScrollViewClass.isInstance(child))) {
                continue;
            }
            if (isRecyclerView(child)) {
                if (child.canScrollVertically(1) || child.canScrollVertically(-1)) {
                    continue;
                }
                if (depth < 4) {
                    collectAnimatableRows((ViewGroup) child, top, depth + 1, density, out);
                    continue;
                }
            }

            if (depth < 4 && child instanceof ViewGroup && shouldDescendInto((ViewGroup) child, density, maxLeafH)) {
                collectAnimatableRows((ViewGroup) child, top, depth + 1, density, out);
            } else {
                out.add(new RowEntry(child, top, bottom));
            }
        }
    }

    private boolean shouldDescendInto(ViewGroup vg, float density, int maxLeafH) {
        int count = vg.getChildCount();
        if (count == 0) return false;
        if (vg.isClickable() || vg.hasOnClickListeners()) return false;

        if (vg instanceof LinearLayout) {
            LinearLayout ll = (LinearLayout) vg;
            if (ll.getOrientation() != LinearLayout.VERTICAL) return false;
            int substantive = countSubstantiveChildren(vg, Math.round(24f * density));
            if (substantive >= 2) return true;
            if (count == 1 && vg.getChildAt(0) instanceof ViewGroup) return true;
            return false;
        }

        if (count == 1 && vg.getChildAt(0) instanceof ViewGroup) {
            return true;
        }

        if (vg.getHeight() > maxLeafH) {
            int verticalGroups = 0;
            int lastTop = Integer.MIN_VALUE;
            int minGroupH = Math.round(28f * density);
            for (int i = 0; i < count; i++) {
                View c = vg.getChildAt(i);
                if (c instanceof ViewGroup && c.getVisibility() == View.VISIBLE && c.getHeight() >= minGroupH) {
                    if (c.getTop() > lastTop + minGroupH / 2) {
                        verticalGroups++;
                        lastTop = c.getTop();
                    }
                }
            }
            return verticalGroups >= 2;
        }

        return false;
    }

    private static int countSubstantiveChildren(ViewGroup vg, int minH) {
        int n = 0;
        int count = vg.getChildCount();
        for (int i = 0; i < count; i++) {
            View c = vg.getChildAt(i);
            if (c != null && c.getVisibility() == View.VISIBLE && c.getHeight() >= minH) {
                n++;
            }
        }
        return n;
    }

    // ==================== Prefs & Helpers ====================

    public void onRemotePrefsChanged(String key) {
        if (cleanedUp) return;
        if (SettingsCaskConfig.isCaskPrefKey(key)) {
            refreshConfig();
        }
    }

    private void refreshConfig() {
        SharedPreferences prefs = prefsProvider != null ? prefsProvider.get() : null;
        enabledCached = SettingsCaskConfig.isEnabled(prefs);
        configCached = prefs != null
            ? SettingsCaskConfig.readFromPrefs(prefs)
            : SettingsCaskConfig.Snapshot.defaults();
    }

    public void cleanupForHotReload() {
        cleanedUp = true;
        installed = false;
        enabledCached = false;
        configCached = SettingsCaskConfig.Snapshot.defaults();
        listStates.clear();
        rvStates.clear();
        scrollStates.clear();
        scrollContainerTypeCache.clear();
        lastAnimatedAt.clear();
    }

    private boolean markAnimatedNow(View v, long now) {
        Long prev = lastAnimatedAt.get(v);
        if (prev != null && (now - prev.longValue()) < VIEW_RETRIGGER_COOLDOWN_MS) {
            return false;
        }
        lastAnimatedAt.put(v, Long.valueOf(now));
        return true;
    }

    private ListScrollState getListState(Object lv) {
        ListScrollState st = listStates.get(lv);
        if (st == null) {
            st = new ListScrollState();
            listStates.put(lv, st);
        }
        return st;
    }

    private RvScrollState getRvState(Object rv) {
        RvScrollState st = rvStates.get(rv);
        if (st == null) {
            st = new RvScrollState();
            rvStates.put(rv, st);
        }
        return st;
    }

    private ScrollContainerState getScrollState(Object scroller) {
        ScrollContainerState st = scrollStates.get(scroller);
        if (st == null) {
            st = new ScrollContainerState();
            scrollStates.put(scroller, st);
        }
        return st;
    }

    private static int toInt(Object obj) {
        return (obj instanceof Integer) ? ((Integer) obj).intValue() : 0;
    }
}
