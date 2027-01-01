package com.originhooks.app.xposed.handlers;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import io.github.libxposed.api.XposedInterface;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;

public final class WindowStyleMoodCubeHook {
    private static final String TAG = WindowStyleConfig.TAG + ".MoodCube";
    private final XposedInterface module;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private volatile boolean installed;
    private volatile boolean cleanedUp = false;

    private Class<?> itemClass;
    private Field itemStyleField;
    private Method itemSetStyleMethod;
    private Method itemSetTitleMethod;
    private Method itemSetDisableTitleMethod;
    private Method itemSetNormalDrawableMethod;
    private Method itemSetAnimDrawablesMethod;
    private Method itemSetStateMethod;

    private Field panelPresenterField;
    private Field panelAdapterField;
    private Field panelGridField;
    private Method presenterGetListMethod;
    private Method presenterBuildListMethod;
    private Method adapterRefreshMethod;
    private Method adapterCountMethod;
    private Method adapterSetListMethod;
    private Field gridItemHeightField;

    private volatile WeakReference<Object> lastPanelRef = new WeakReference<>(null);
    private final Drawable[] normalIcons = new Drawable[WindowStyleConfig.EFFECT_COUNT];
    private final Drawable[][] animIcons = new Drawable[WindowStyleConfig.EFFECT_COUNT][];

    public WindowStyleMoodCubeHook(XposedInterface module) {
        this.module = module;
    }

    public void install(ClassLoader cl) {
        if (installed || cleanedUp || cl == null) return;
        installed = true;
        cleanedUp = false;
        try {
            // OS 6 (Android 16) obfuscation: item x5.i (OS 5 t4.f), presenter e6.b (OS 5 a5.b),
            // adapter deformer.c (OS 5 deformer.d). Method/field names are unchanged.
            // OS 5 also has unrelated e6.b (R class) and deformer.c classes, so pick by OS first.
            boolean os6 = android.os.Build.VERSION.SDK_INT >= 36;
            itemClass = loadFirst(cl, os6 ? new String[]{"x5.i", "t4.f"} : new String[]{"t4.f", "x5.i"});
            Class<?> presenterClass = loadFirst(
                cl,
                os6 ? new String[]{"e6.b", "a5.b"} : new String[]{"a5.b", "e6.b"}
            );
            Class<?> panelClass = Class.forName("com.vivo.moodcube.ui.deformer.WallPaperDeformPanel", false, cl);
            Class<?> gridClass = Class.forName("com.vivo.moodcube.ui.deformer.DeformGridView", false, cl);
            Class<?> adapterClass = loadFirst(
                cl,
                os6
                    ? new String[]{"com.vivo.moodcube.ui.deformer.c", "com.vivo.moodcube.ui.deformer.d"}
                    : new String[]{"com.vivo.moodcube.ui.deformer.d", "com.vivo.moodcube.ui.deformer.c"}
            );

            itemStyleField = findFieldByPreferredNameOrType(itemClass, "a", int.class);
            itemSetStyleMethod = findMethodBySignature(itemClass, new String[]{"A"}, void.class, false, int.class);
            itemSetTitleMethod = findMethodBySignature(itemClass, new String[]{"B"}, void.class, false, String.class);
            itemSetDisableTitleMethod = findMethodBySignature(itemClass, new String[]{"q"}, void.class, false, String.class);
            itemSetNormalDrawableMethod = findMethodBySignature(itemClass, new String[]{"s"}, void.class, true, Drawable.class);
            itemSetAnimDrawablesMethod = findMethodBySignature(itemClass, new String[]{"r"}, void.class, true, Drawable[].class);
            itemSetStateMethod = findMethodBySignature(itemClass, new String[]{"y"}, void.class, false, int.class);

            panelPresenterField = requireFieldByType(panelClass, presenterClass, "presenter");
            panelAdapterField = requireFieldByType(panelClass, adapterClass, "adapter");
            panelGridField = requireFieldByType(panelClass, gridClass, "grid");

            resolvePresenterListMethods(presenterClass);
            adapterRefreshMethod = findMethodBySignature(adapterClass, new String[]{"g", "h"}, void.class, true, ViewGroup.class);
            adapterCountMethod = findMethodBySignature(adapterClass, new String[]{"e"}, int.class, true);
            adapterSetListMethod = findMethodBySignature(adapterClass, new String[]{"k"}, void.class, true, List.class);
            gridItemHeightField = findFieldByPreferredNameOrType(gridClass, "a", int.class);

            // 1) Hook a5.b.d() / e6.b.d() -> append all 13 custom effect items
            Method presenterBuildList = presenterBuildListMethod;
            module.hook(presenterBuildList)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(new XposedInterface.Hooker() {
                    @Override
                    public Object intercept(XposedInterface.Chain chain) throws Throwable {
                        if (cleanedUp) return chain.proceed();
                        Object res = chain.proceed();
                        if (res instanceof List) {
                            handlePresenterBuildList(chain.getThisObject(), (List) res);
                        }
                        return res;
                    }
                });

            // 2) Hook t4.f.y(int) -> feed -1 (selected) or 0 (unselected) for our 13 items!
            module.hook(itemSetStateMethod)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(new XposedInterface.Hooker() {
                    @Override
                    public Object intercept(XposedInterface.Chain chain) throws Throwable {
                        if (cleanedUp) return chain.proceed();
                        Object item = chain.getThisObject();
                        int styleId = getItemStyle(item);
                        if (WindowStyleConfig.isCustomStyleId(styleId)) {
                            int idx = WindowStyleConfig.styleIdToIndex(styleId);
                            Context ctx = getLastContext();
                            int mask = WindowStyleConfig.readEffectiveMask(module, ctx);
                            boolean on = (mask & (1 << idx)) != 0;
                            return chain.proceed(new Object[]{ on ? -1 : 0 });
                        }
                        return chain.proceed();
                    }
                });

            // 3) Hook WallPaperDeformPanel.A(int) on OS 6 / G(int) on OS 5 -> toggle custom effect
            String[] clickNames = os6 ? new String[]{"A", "G"} : new String[]{"G", "A"};
            Method panelClick = findMethodBySignature(panelClass, clickNames, void.class, false, int.class);
            module.hook(panelClick)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(new XposedInterface.Hooker() {
                    @Override
                    public Object intercept(XposedInterface.Chain chain) throws Throwable {
                        if (cleanedUp) return chain.proceed();
                        Object panel = chain.getThisObject();
                        lastPanelRef = new WeakReference<>(panel);
                        Object arg0 = chain.getArg(0);
                        int pos = (arg0 instanceof Integer) ? ((Integer) arg0) : -1;
                        if (handleCustomItemClick(panel, pos)) {
                            return null;
                        }
                        return chain.proceed();
                    }
                });

            // 4) Hook WallPaperDeformPanel.O() on OS 6 / K() on OS 5 -> sync state on panel open
            String[] openNames = os6 ? new String[]{"O", "K"} : new String[]{"K", "O"};
            Method panelOpen = findMethodBySignature(panelClass, openNames, void.class, false);
            module.hook(panelOpen)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(new XposedInterface.Hooker() {
                    @Override
                    public Object intercept(XposedInterface.Chain chain) throws Throwable {
                        if (cleanedUp) return chain.proceed();
                        Object panel = chain.getThisObject();
                        lastPanelRef = new WeakReference<>(panel);
                        Object res = chain.proceed();
                        syncCustomPanelItems(panel);
                        return res;
                    }
                });

            // 5) Hook DeformGridView.setAdapter(d) -> 2-column scrollable compact grid
            Method setAdapter = gridClass.getDeclaredMethod("setAdapter", adapterClass);
            module.hook(setAdapter)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(new XposedInterface.Hooker() {
                    @Override
                    public Object intercept(XposedInterface.Chain chain) throws Throwable {
                        if (cleanedUp) return chain.proceed();
                        GridLayout grid = (GridLayout) chain.getThisObject();
                        Object adapter = chain.getArg(0);
                        int count = getAdapterCount(adapter);
                        prepareGridBeforeAdapter(grid, count);
                        Object res = chain.proceed();
                        compactGridAfterAdapter(grid, count);
                        return res;
                    }
                });

            module.log(4, TAG, "Installed MoodCube 13-Effect Window Style hooks");
        } catch (Throwable t) {
            module.log(6, TAG, "Failed to install MoodCube hooks", t);
        }
    }

    public void onRemotePrefsChanged(String key) {
        if (cleanedUp) return;
        if (!WindowStyleConfig.isWindowStylePrefKey(key)) return;
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                if (cleanedUp) return;
                Object panel = lastPanelRef.get();
                if (panel != null) {
                    syncCustomPanelItems(panel);
                }
            }
        });
    }

    public void cleanupForHotReload() {
        cleanedUp = true;
        installed = false;
        lastPanelRef = new WeakReference<>(null);
        for (int i = 0; i < normalIcons.length; i++) {
            normalIcons[i] = null;
            animIcons[i] = null;
        }
        mainHandler.removeCallbacksAndMessages(null);
    }

    private static Class<?> loadFirst(ClassLoader cl, String... names) throws ClassNotFoundException {
        ClassNotFoundException last = null;
        for (String name : names) {
            try {
                return Class.forName(name, false, cl);
            } catch (ClassNotFoundException e) {
                last = e;
            }
        }
        throw last != null ? last : new ClassNotFoundException();
    }

    /**
     * Resolves a method by preferred obfuscated name first, then falls back to exact
     * parameter/return-type signature matching so MoodCube updates stay resilient.
     */
    private static Method findMethodBySignature(Class<?> clazz, String[] preferredNames, Class<?> returnType,
                                                boolean allowAmbiguousFallback, Class<?>... params)
            throws NoSuchMethodException {
        for (String name : preferredNames) {
            try {
                Method m = clazz.getDeclaredMethod(name, params);
                if (returnType == null || returnType.equals(m.getReturnType())) {
                    m.setAccessible(true);
                    return m;
                }
            } catch (NoSuchMethodException ignored) {}
        }
        List<Method> matches = new ArrayList<>();
        for (Method m : clazz.getDeclaredMethods()) {
            if (m.isSynthetic() || m.isBridge() || Modifier.isStatic(m.getModifiers())) continue;
            if (!Arrays.equals(m.getParameterTypes(), params)) continue;
            if (returnType != null && !returnType.equals(m.getReturnType())) continue;
            matches.add(m);
        }
        matches.sort((a, b) -> a.getName().compareTo(b.getName()));
        if (matches.isEmpty()) {
            throw new NoSuchMethodException(clazz.getName() + "#" + Arrays.toString(params));
        }
        if (matches.size() > 1 && !allowAmbiguousFallback) {
            throw new NoSuchMethodException(clazz.getName() + " ambiguous " + Arrays.toString(params));
        }
        Method m = matches.get(0);
        m.setAccessible(true);
        return m;
    }

    private void resolvePresenterListMethods(Class<?> presenterClass) throws NoSuchMethodException {
        presenterGetListMethod = findNamedListMethod(presenterClass, "c");
        presenterBuildListMethod = findNamedListMethod(presenterClass, "d");
        if (presenterGetListMethod != null && presenterBuildListMethod != null
                && presenterGetListMethod.equals(presenterBuildListMethod)) {
            presenterBuildListMethod = null;
        }
        if (presenterGetListMethod != null && presenterBuildListMethod != null) return;

        List<Method> candidates = new ArrayList<>();
        for (Method m : presenterClass.getDeclaredMethods()) {
            if (m.isSynthetic() || m.isBridge() || Modifier.isStatic(m.getModifiers())) continue;
            if (m.getParameterTypes().length == 0 && m.getReturnType() == List.class) {
                m.setAccessible(true);
                candidates.add(m);
            }
        }
        candidates.sort((a, b) -> a.getName().compareTo(b.getName()));
        if (presenterGetListMethod == null && !candidates.isEmpty()) {
            presenterGetListMethod = candidates.get(0);
        }
        if (presenterBuildListMethod == null) {
            for (Method m : candidates) {
                if (!m.equals(presenterGetListMethod)) {
                    presenterBuildListMethod = m;
                    break;
                }
            }
        }
        if (presenterBuildListMethod == null) presenterBuildListMethod = presenterGetListMethod;
        if (presenterGetListMethod == null || presenterBuildListMethod == null) {
            throw new NoSuchMethodException(presenterClass.getName() + " List methods");
        }
    }

    private static Method findNamedListMethod(Class<?> clazz, String name) {
        try {
            Method m = clazz.getDeclaredMethod(name);
            if (m.getReturnType() == List.class) {
                m.setAccessible(true);
                return m;
            }
        } catch (NoSuchMethodException ignored) {}
        return null;
    }

    private static Field requireFieldByType(Class<?> clazz, Class<?> targetType, String label)
            throws NoSuchFieldException {
        for (Field f : clazz.getDeclaredFields()) {
            if (!Modifier.isStatic(f.getModifiers()) && f.getType() == targetType) {
                f.setAccessible(true);
                return f;
            }
        }
        throw new NoSuchFieldException(clazz.getName() + " field " + label + ":" + targetType.getSimpleName());
    }

    private static Field findFieldByPreferredNameOrType(Class<?> clazz, String preferredName, Class<?> type)
            throws NoSuchFieldException {
        try {
            Field f = clazz.getDeclaredField(preferredName);
            if (!Modifier.isStatic(f.getModifiers()) && f.getType() == type) {
                f.setAccessible(true);
                return f;
            }
        } catch (NoSuchFieldException ignored) {}
        for (Field f : clazz.getDeclaredFields()) {
            if (!Modifier.isStatic(f.getModifiers()) && f.getType() == type) {
                f.setAccessible(true);
                return f;
            }
        }
        throw new NoSuchFieldException(clazz.getName() + " field " + preferredName + ":" + type.getSimpleName());
    }

    private Context getContextFromPresenter(Object presenter) {
        try {
            for (Field f : presenter.getClass().getDeclaredFields()) {
                if (Context.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    Object val = f.get(presenter);
                    if (val instanceof Context) return (Context) val;
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private Context getLastContext() {
        Object panel = lastPanelRef.get();
        if (panel instanceof View) {
            return ((View) panel).getContext();
        }
        return null;
    }

    private int getItemStyle(Object item) {
        try {
            return itemStyleField.getInt(item);
        } catch (Throwable ignored) {
            return -1;
        }
    }

    private int getAdapterCount(Object adapter) {
        if (adapter == null) return 0;
        try {
            Object res = adapterCountMethod.invoke(adapter);
            return (res instanceof Integer) ? ((Integer) res) : 0;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private void ensureIcon(Context ctx, int idx) {
        if (normalIcons[idx] == null) {
            normalIcons[idx] = WindowStyleIconFactory.createNormalDrawable(ctx, idx);
            animIcons[idx] = WindowStyleIconFactory.createAnimDrawables(ctx, idx);
        }
    }

    @SuppressWarnings("unchecked")
    private void handlePresenterBuildList(Object presenter, List list) {
        try {
            boolean enabled = WindowStyleConfig.isFeatureEnabled(module);
            boolean[] present = new boolean[WindowStyleConfig.EFFECT_COUNT];
            Iterator it = list.iterator();
            while (it.hasNext()) {
                int s = getItemStyle(it.next());
                if (WindowStyleConfig.isCustomStyleId(s)) {
                    if (!enabled) {
                        it.remove();
                    } else {
                        present[WindowStyleConfig.styleIdToIndex(s)] = true;
                    }
                }
            }
            if (!enabled) return;

            Context ctx = getContextFromPresenter(presenter);
            if (ctx == null) ctx = getLastContext();
            if (ctx == null) return;

            int mask = WindowStyleConfig.readEffectiveMask(module, ctx);
            for (int idx = 0; idx < WindowStyleConfig.EFFECT_COUNT; idx++) {
                if (!present[idx]) {
                    ensureIcon(ctx, idx);
                    boolean on = (mask & (1 << idx)) != 0;
                    Object item = createStyleItem(
                        WindowStyleConfig.indexToStyleId(idx),
                        WindowStyleConfig.getEffectLabel(ctx, idx),
                        normalIcons[idx],
                        animIcons[idx],
                        on ? -1 : 0
                    );
                    if (item != null) list.add(item);
                }
            }
        } catch (Throwable t) {
            module.log(5, TAG, "Error augmenting Window Style list", t);
        }
    }

    private Object createStyleItem(int styleId, String label, Drawable normalIcon, Drawable[] animDrawables, int initialState) {
        try {
            Object item = itemClass.getDeclaredConstructor().newInstance();
            itemSetStyleMethod.invoke(item, styleId);
            itemSetTitleMethod.invoke(item, label);
            itemSetDisableTitleMethod.invoke(item, label);
            itemSetNormalDrawableMethod.invoke(item, normalIcon);
            itemSetAnimDrawablesMethod.invoke(item, (Object) animDrawables);
            itemSetStateMethod.invoke(item, initialState);
            return item;
        } catch (Throwable t) {
            module.log(5, TAG, "Failed creating style item " + label, t);
            return null;
        }
    }

    private boolean handleCustomItemClick(Object panel, int pos) {
        try {
            if (pos < 0 || panelPresenterField == null) return false;
            Object presenter = panelPresenterField.get(panel);
            if (presenter == null) return false;
            Object listObj = presenterGetListMethod.invoke(presenter);
            if (!(listObj instanceof List)) return false;
            List list = (List) listObj;
            if (pos >= list.size()) return false;

            Object item = list.get(pos);
            int styleId = getItemStyle(item);
            if (!WindowStyleConfig.isCustomStyleId(styleId)) {
                return false;
            }

            int idx = WindowStyleConfig.styleIdToIndex(styleId);
            Context ctx = ((View) panel).getContext();
            int mask = WindowStyleConfig.readEffectiveMask(module, ctx);
            int newMask = mask ^ (1 << idx);
            WindowStyleConfig.writeEffectMask(ctx, newMask);

            boolean nowOn = (newMask & (1 << idx)) != 0;
            itemSetStateMethod.invoke(item, nowOn ? -1 : 0);

            Object adapter = panelAdapterField != null ? panelAdapterField.get(panel) : null;
            Object grid = panelGridField != null ? panelGridField.get(panel) : null;
            if (adapter != null && grid instanceof ViewGroup) {
                adapterRefreshMethod.invoke(adapter, grid);
            }
            try {
                ((View) panel).performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            } catch (Throwable ignored) {}

            module.log(4, TAG, "Toggled effect idx=" + idx + " -> mask=0x" + Integer.toHexString(newMask));
            return true;
        } catch (Throwable t) {
            module.log(5, TAG, "Error handling custom item click", t);
            return false;
        }
    }

    private void syncCustomPanelItems(Object panel) {
        if (cleanedUp) return;
        try {
            if (panelPresenterField == null || panelAdapterField == null || panelGridField == null) return;
            if (presenterBuildListMethod == null || adapterSetListMethod == null) return;
            Object presenter = panelPresenterField.get(panel);
            Object adapter = panelAdapterField.get(panel);
            Object gridObj = panelGridField.get(panel);
            if (presenter == null || adapter == null || !(gridObj instanceof ViewGroup)) return;

            Object listObj = presenterBuildListMethod.invoke(presenter);
            if (!(listObj instanceof List)) return;
            List list = (List) listObj;

            Context ctx = ((View) panel).getContext();
            int mask = WindowStyleConfig.readEffectiveMask(module, ctx);
            for (Object item : list) {
                int s = getItemStyle(item);
                if (WindowStyleConfig.isCustomStyleId(s)) {
                    int idx = WindowStyleConfig.styleIdToIndex(s);
                    boolean on = (mask & (1 << idx)) != 0;
                    itemSetStateMethod.invoke(item, on ? -1 : 0);
                }
            }

            ViewGroup grid = (ViewGroup) gridObj;
            if (grid.getChildCount() != list.size()) {
                adapterSetListMethod.invoke(adapter, list);
                Method setAdapter = grid.getClass().getDeclaredMethod("setAdapter", adapter.getClass());
                setAdapter.invoke(grid, adapter);
            } else {
                adapterRefreshMethod.invoke(adapter, grid);
            }
        } catch (Throwable ignored) {}
    }

    private void prepareGridBeforeAdapter(GridLayout grid, int count) {
        try {
            float d = grid.getResources().getDisplayMetrics().density;
            if (count > 4) {
                grid.setColumnCount(2);
                grid.setRowCount((count + 1) / 2);
                gridItemHeightField.setInt(grid, Math.round(56f * d));
                ViewGroup targetForMargin = grid;
                ViewParent parent = grid.getParent();
                if (parent instanceof ScrollView) {
                    targetForMargin = (ViewGroup) parent;
                }
                ViewGroup.LayoutParams lp = targetForMargin.getLayoutParams();
                if (lp instanceof ViewGroup.MarginLayoutParams) {
                    ((ViewGroup.MarginLayoutParams) lp).topMargin = Math.round(45f * d);
                    targetForMargin.setLayoutParams(lp);
                }
            } else {
                grid.setColumnCount(2);
                grid.setRowCount(2);
                gridItemHeightField.setInt(grid, Math.round(83f * d));
            }
        } catch (Throwable ignored) {}
    }

    private void compactGridAfterAdapter(GridLayout grid, int count) {
        if (count <= 4) return;
        try {
            float d = grid.getResources().getDisplayMetrics().density;
            int iconH = Math.round(35f * d);
            int iconW = Math.round(52f * d);
            int textGap = Math.round(2f * d);

            for (int i = 0; i < grid.getChildCount(); i++) {
                View itemView = grid.getChildAt(i);
                if (!(itemView instanceof LinearLayout)) continue;
                LinearLayout ll = (LinearLayout) itemView;
                ll.setGravity(Gravity.CENTER_HORIZONTAL);

                if (ll.getChildCount() >= 3) {
                    View icon = ll.getChildAt(0);
                    ViewGroup.LayoutParams ilp = icon.getLayoutParams();
                    if (ilp != null) {
                        ilp.width = iconW;
                        ilp.height = iconH;
                        if (ilp instanceof LinearLayout.LayoutParams) {
                            ((LinearLayout.LayoutParams) ilp).gravity = Gravity.CENTER_HORIZONTAL;
                        }
                        icon.setLayoutParams(ilp);
                    }
                    if (icon instanceof ImageView) {
                        ((ImageView) icon).setScaleType(ImageView.ScaleType.FIT_CENTER);
                    }

                    View mask = ll.getChildAt(1);
                    ViewGroup.LayoutParams mlp = mask.getLayoutParams();
                    if (mlp instanceof LinearLayout.LayoutParams) {
                        LinearLayout.LayoutParams lmlp = (LinearLayout.LayoutParams) mlp;
                        lmlp.width = iconW;
                        lmlp.height = iconH;
                        lmlp.topMargin = -iconH;
                        lmlp.gravity = Gravity.CENTER_HORIZONTAL;
                        mask.setLayoutParams(lmlp);
                    }

                    View labelWrap = ll.getChildAt(2);
                    ViewGroup.LayoutParams llp = labelWrap.getLayoutParams();
                    if (llp instanceof LinearLayout.LayoutParams) {
                        ((LinearLayout.LayoutParams) llp).topMargin = textGap;
                        labelWrap.setLayoutParams(llp);
                    }
                    if (labelWrap instanceof ViewGroup) {
                        ViewGroup vg = (ViewGroup) labelWrap;
                        for (int j = 0; j < vg.getChildCount(); j++) {
                            View c = vg.getChildAt(j);
                            if (c instanceof TextView) {
                                TextView tv = (TextView) c;
                                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
                                tv.setMaxLines(1);
                            }
                        }
                    }
                }
            }

            ViewParent parent = grid.getParent();
            if (parent instanceof ViewGroup && !(parent instanceof ScrollView)) {
                ViewGroup parentGroup = (ViewGroup) parent;
                int index = parentGroup.indexOfChild(grid);
                ViewGroup.LayoutParams origLp = grid.getLayoutParams();
                if (origLp instanceof ViewGroup.MarginLayoutParams) {
                    ((ViewGroup.MarginLayoutParams) origLp).topMargin = Math.round(45f * d);
                }
                final int slop = ViewConfiguration.get(grid.getContext()).getScaledTouchSlop();
                ScrollView sv = new ScrollView(grid.getContext()) {
                    private float downX, downY;
                    @Override
                    public boolean onInterceptTouchEvent(MotionEvent ev) {
                        int action = ev.getActionMasked();
                        if (action == MotionEvent.ACTION_DOWN) {
                            downX = ev.getX();
                            downY = ev.getY();
                        } else if (action == MotionEvent.ACTION_MOVE) {
                            float dx = Math.abs(ev.getX() - downX);
                            float dy = Math.abs(ev.getY() - downY);
                            if (dy > dx && dy > slop * 0.6f && (canScrollVertically(1) || canScrollVertically(-1))) {
                                ViewParent p = getParent();
                                if (p != null) p.requestDisallowInterceptTouchEvent(true);
                            }
                        }
                        return super.onInterceptTouchEvent(ev);
                    }
                };
                sv.setVerticalScrollBarEnabled(true);
                sv.setScrollbarFadingEnabled(true);
                sv.setScrollBarSize(Math.max(2, Math.round(2f * d)));
                sv.setVerticalFadingEdgeEnabled(true);
                sv.setFadingEdgeLength(Math.round(10f * d));
                sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
                sv.setFillViewport(true);

                parentGroup.removeViewAt(index);
                FrameLayout.LayoutParams gridLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                );
                sv.addView(grid, gridLp);
                parentGroup.addView(sv, index, origLp);
            }
        } catch (Throwable t) {
            module.log(5, TAG, "Error compacting DeformGridView", t);
        }
    }
}
