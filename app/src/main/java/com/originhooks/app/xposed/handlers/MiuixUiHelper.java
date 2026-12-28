package com.originhooks.app.xposed.handlers;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import com.originhooks.app.OriginHooksApplication;
import com.originhooks.app.data.HookPreferences;
import java.util.List;
import java.util.Locale;

/**
 * Native Miuix / OriginHooks visual system for full-screen feature settings pages.
 * Matches OriginHooks' exact Miuix Compose theme (Monet / Dark / Light), tonal cards,
 * pill switches, capsule sliders, top app bar, and sticky bottom Force-Stop bar.
 */
public final class MiuixUiHelper {
    private static final String UI_PREFS_NAME = "ui_prefs";

    public static final class Palette {
        public final boolean dark;
        public final boolean isVi;
        public final float d;
        public final int background;
        public final int surfaceCard;
        public final int surfaceVariant;
        public final int primary;
        public final int onPrimary;
        public final int primaryContainer;
        public final int onPrimaryContainer;
        public final int onSurface;
        public final int onSurfaceSummary;
        public final int divider;
        public final int switchOffTrack;

        Palette(Context ctx) {
            this.d = ctx.getResources().getDisplayMetrics().density;
            this.dark = resolveDark(ctx);
            this.isVi = resolveVietnamese(ctx);
            boolean monet = resolveUseMonet(ctx) && Build.VERSION.SDK_INT >= 31;

            if (monet) {
                if (dark) {
                    background         = sysColor(ctx, android.R.color.system_neutral1_900, 0xFF000000);
                    surfaceCard        = blend(sysColor(ctx, android.R.color.system_neutral1_800, 0xFF1C1C1E), 0xFF000000, 0.25f);
                    surfaceVariant     = sysColor(ctx, android.R.color.system_neutral1_700, 0xFF2C2C2E);
                    primary            = sysColor(ctx, android.R.color.system_accent1_200, 0xFF60A5FA);
                    onPrimary          = sysColor(ctx, android.R.color.system_accent1_900, 0xFF0B1F3A);
                    primaryContainer   = sysColor(ctx, android.R.color.system_accent1_700, 0xFF1E3A5F);
                    onPrimaryContainer = sysColor(ctx, android.R.color.system_accent1_100, 0xFFDCEBFF);
                    onSurface          = sysColor(ctx, android.R.color.system_neutral1_50, 0xFFF2F2F7);
                    onSurfaceSummary   = withAlpha(onSurface, 0.62f);
                    divider            = withAlpha(onSurface, 0.08f);
                    switchOffTrack     = sysColor(ctx, android.R.color.system_neutral1_700, 0xFF3A3A3C);
                } else {
                    background         = sysColor(ctx, android.R.color.system_neutral1_10, 0xFFF7F7F7);
                    surfaceCard        = 0xFFFFFFFF;
                    surfaceVariant     = sysColor(ctx, android.R.color.system_neutral1_50, 0xFFECEFF4);
                    primary            = sysColor(ctx, android.R.color.system_accent1_600, 0xFF3482FF);
                    onPrimary          = 0xFFFFFFFF;
                    primaryContainer   = sysColor(ctx, android.R.color.system_accent1_100, 0xFFE3EEFF);
                    onPrimaryContainer = sysColor(ctx, android.R.color.system_accent1_800, 0xFF0D3B8E);
                    onSurface          = sysColor(ctx, android.R.color.system_neutral1_900, 0xFF111111);
                    onSurfaceSummary   = withAlpha(onSurface, 0.58f);
                    divider            = withAlpha(onSurface, 0.07f);
                    switchOffTrack     = sysColor(ctx, android.R.color.system_neutral1_200, 0xFFD8DCE3);
                }
            } else {
                if (dark) {
                    background         = 0xFF000000;
                    surfaceCard        = 0xFF1C1C1E;
                    surfaceVariant     = 0xFF2C2C2E;
                    primary            = 0xFF277AF7;
                    onPrimary          = 0xFFFFFFFF;
                    primaryContainer   = 0xFF163259;
                    onPrimaryContainer = 0xFF8AB8FF;
                    onSurface          = 0xFFEAEAEA;
                    onSurfaceSummary   = 0x99EAEAEA;
                    divider            = 0x16FFFFFF;
                    switchOffTrack     = 0xFF3A3A3C;
                } else {
                    background         = 0xFFF7F7F7;
                    surfaceCard        = 0xFFFFFFFF;
                    surfaceVariant     = 0xFFF0F0F2;
                    primary            = 0xFF3482FF;
                    onPrimary          = 0xFFFFFFFF;
                    primaryContainer   = 0xFFE5F0FF;
                    onPrimaryContainer = 0xFF185ABC;
                    onSurface          = 0xFF111111;
                    onSurfaceSummary   = 0x99111111;
                    divider            = 0x12000000;
                    switchOffTrack     = 0xFFD9D9DE;
                }
            }
        }

        public int dp(float v) {
            return Math.round(d * v);
        }
    }

    public static final class PageScaffold {
        public final Dialog dialog;
        public final Palette p;
        public final LinearLayout body;
        public final LinearLayout bottomBar;
        public final TextView subtitleView;

        PageScaffold(Dialog dialog, Palette p, LinearLayout body, LinearLayout bottomBar, TextView subtitleView) {
            this.dialog = dialog;
            this.p = p;
            this.body = body;
            this.bottomBar = bottomBar;
            this.subtitleView = subtitleView;
        }
    }

    private MiuixUiHelper() {}

    public static Context unwrapActivity(Context ctx) {
        Context cur = ctx;
        while (cur instanceof ContextWrapper) {
            if (cur instanceof Activity) return cur;
            cur = ((ContextWrapper) cur).getBaseContext();
        }
        return ctx;
    }

    public static PageScaffold createFullScreenPage(Context rawCtx, String title, String subtitle) {
        final Context ctx = unwrapActivity(rawCtx);
        final Palette p = new Palette(ctx);

        final Dialog dialog = new Dialog(ctx, android.R.style.Theme_DeviceDefault_NoActionBar);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(p.background);
        root.setLayoutParams(new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));

        int statusBarH = getBarHeight(ctx, "status_bar_height", p.dp(32));
        int navBarH = getBarHeight(ctx, "navigation_bar_height", p.dp(20));

        // ---- Miuix Top App Bar ----
        LinearLayout topBar = new LinearLayout(ctx);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(p.dp(8), statusBarH + p.dp(8), p.dp(16), p.dp(10));
        topBar.setBackgroundColor(p.background);

        BackArrowView backBtn = new BackArrowView(ctx, p.onSurface, p.d);
        backBtn.setLayoutParams(new LinearLayout.LayoutParams(p.dp(44), p.dp(44)));
        backBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        topBar.addView(backBtn);

        LinearLayout titleCol = new LinearLayout(ctx);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setPadding(p.dp(6), 0, 0, 0);
        titleCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvTitle = new TextView(ctx);
        tvTitle.setText(title);
        tvTitle.setTextSize(19.5f);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setTextColor(p.onSurface);
        titleCol.addView(tvTitle);

        TextView tvSub = new TextView(ctx);
        tvSub.setTextSize(12.5f);
        tvSub.setTextColor(p.onSurfaceSummary);
        if (subtitle != null && !subtitle.isEmpty()) {
            tvSub.setText(subtitle);
            tvSub.setVisibility(View.VISIBLE);
        } else {
            tvSub.setVisibility(View.GONE);
        }
        titleCol.addView(tvSub);
        topBar.addView(titleCol);
        root.addView(topBar);

        // ---- Scrollable Body ----
        ScrollView scroll = new ScrollView(ctx);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_ALWAYS);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ));

        LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(p.dp(12), p.dp(4), p.dp(12), p.dp(20));
        scroll.addView(body);
        root.addView(scroll);

        // ---- Sticky Miuix Bottom Bar (for Force Stop button, matching vc1.java) ----
        LinearLayout bottomBar = new LinearLayout(ctx);
        bottomBar.setOrientation(LinearLayout.VERTICAL);
        bottomBar.setBackgroundColor(p.background);
        bottomBar.setPadding(p.dp(16), p.dp(10), p.dp(16), navBarH + p.dp(12));
        root.addView(bottomBar);

        dialog.setContentView(root);

        Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(p.background));
            win.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            win.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            win.setStatusBarColor(p.background);
            win.setNavigationBarColor(p.background);
            if (Build.VERSION.SDK_INT >= 30) {
                try {
                    WindowInsetsController ic = win.getInsetsController();
                    if (ic != null) {
                        int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                        ic.setSystemBarsAppearance(p.dark ? 0 : mask, mask);
                    }
                } catch (Throwable ignored) {}
            }
        }

        return new PageScaffold(dialog, p, body, bottomBar, tvSub);
    }

    public static TextView addSectionTitle(Context ctx, LinearLayout body, Palette p, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(13f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextColor(p.onSurfaceSummary);
        tv.setPadding(p.dp(14), p.dp(14), p.dp(14), p.dp(7));
        body.addView(tv);
        return tv;
    }

    public static LinearLayout addCard(Context ctx, LinearLayout body, Palette p) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(roundRect(p.surfaceCard, p.dp(16)));
        card.setPadding(p.dp(16), p.dp(4), p.dp(16), p.dp(4));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        lp.bottomMargin = p.dp(10);
        card.setLayoutParams(lp);
        body.addView(card);
        return card;
    }

    public static void addDivider(Context ctx, LinearLayout card, Palette p) {
        View v = new View(ctx);
        v.setBackgroundColor(p.divider);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Math.round(p.d * 0.6f))
        );
        v.setLayoutParams(lp);
        card.addView(v);
    }

    public interface OnToggleListener {
        void onToggled(boolean checked);
    }

    public static MiuixSwitch addSwitchRow(Context ctx, LinearLayout card, Palette p,
                                           String title, String summary, boolean checked,
                                           boolean addTopDivider, final OnToggleListener listener) {
        if (addTopDivider) addDivider(ctx, card, p);
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, p.dp(13), 0, p.dp(13));

        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvT = new TextView(ctx);
        tvT.setText(title);
        tvT.setTextSize(15.5f);
        tvT.setTypeface(Typeface.DEFAULT_BOLD);
        tvT.setTextColor(p.onSurface);
        col.addView(tvT);

        if (summary != null && !summary.isEmpty()) {
            TextView tvS = new TextView(ctx);
            tvS.setText(summary);
            tvS.setTextSize(12.5f);
            tvS.setTextColor(p.onSurfaceSummary);
            tvS.setPadding(0, p.dp(2), p.dp(10), 0);
            col.addView(tvS);
        }
        row.addView(col);

        final MiuixSwitch sw = new MiuixSwitch(ctx, p, checked);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(p.dp(50), p.dp(28));
        swLp.leftMargin = p.dp(8);
        sw.setLayoutParams(swLp);
        sw.setOnToggleListener(listener);
        row.addView(sw);

        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sw.toggle();
            }
        });
        card.addView(row);
        return sw;
    }

    public interface OnSliderListener {
        void onChanged(int value, boolean finished);
    }

    public static MiuixSlider addSliderRow(Context ctx, LinearLayout card, Palette p,
                                           String title, final TextView valueView,
                                           int min, int max, int step, int current,
                                           final String suffix, boolean addTopDivider,
                                           final OnSliderListener listener) {
        if (addTopDivider) addDivider(ctx, card, p);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, p.dp(12), 0, p.dp(12));

        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(0, 0, 0, p.dp(8));

        TextView tvT = new TextView(ctx);
        tvT.setText(title);
        tvT.setTextSize(15f);
        tvT.setTypeface(Typeface.DEFAULT_BOLD);
        tvT.setTextColor(p.onSurface);
        tvT.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(tvT);

        valueView.setText(current + suffix);
        valueView.setTextSize(14f);
        valueView.setTypeface(Typeface.DEFAULT_BOLD);
        valueView.setTextColor(p.primary);
        top.addView(valueView);
        box.addView(top);

        MiuixSlider slider = new MiuixSlider(ctx, p, min, max, step, current, new OnSliderListener() {
            @Override
            public void onChanged(int value, boolean finished) {
                valueView.setText(value + suffix);
                if (listener != null) listener.onChanged(value, finished);
            }
        });
        slider.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, p.dp(28)
        ));
        box.addView(slider);
        card.addView(box);
        return slider;
    }

    public static TextView createPrimaryButton(Context ctx, Palette p, String text, View.OnClickListener onClick) {
        TextView btn = new TextView(ctx);
        btn.setText(text);
        btn.setTextSize(15f);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setTextColor(p.onPrimary);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(p.dp(16), p.dp(14), p.dp(16), p.dp(14));
        btn.setBackground(roundRect(p.primary, p.dp(16)));
        btn.setOnClickListener(onClick);
        return btn;
    }

    public static TextView createTonalButton(Context ctx, Palette p, String text, View.OnClickListener onClick) {
        TextView btn = new TextView(ctx);
        btn.setText(text);
        btn.setTextSize(14.5f);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setTextColor(p.onSurface);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(p.dp(16), p.dp(13), p.dp(16), p.dp(13));
        btn.setBackground(roundRect(p.surfaceVariant, p.dp(16)));
        btn.setOnClickListener(onClick);
        return btn;
    }

    public static void styleChip(TextView chip, Palette p, boolean active) {
        chip.setBackground(roundRect(active ? p.primaryContainer : p.surfaceVariant, p.dp(12)));
        chip.setTextColor(active ? p.onPrimaryContainer : p.onSurface);
        chip.setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
    }

    /**
     * Triggers OriginHooks' native ForceStopBridgeHook via HookPreferences.INSTANCE.requestForceStop.
     * Falls back to App Info page if system scope isn't granted.
     */
    public static void triggerForceStop(Context ctx, List<String> packages, String labelVi, String labelEn) {
        boolean isVi = resolveVietnamese(ctx);
        boolean ok = false;
        try {
            ok = HookPreferences.INSTANCE.requestForceStop(OriginHooksApplication.Companion.getCurrentService(), packages);
        } catch (Throwable ignored) {}

        if (ok) {
            Toast.makeText(
                ctx,
                isVi ? ("Đã gửi lệnh buộc dừng: " + labelVi) : ("Force stop sent: " + labelEn),
                Toast.LENGTH_SHORT
            ).show();
        } else {
            Toast.makeText(
                ctx,
                isVi ? "Chưa bật LSPosed cho Hệ thống Android (android) — đang mở trang ứng dụng..."
                     : "Enable System Framework (android) in LSPosed for instant force-stop",
                Toast.LENGTH_LONG
            ).show();
            if (packages != null && !packages.isEmpty()) {
                try {
                    Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + packages.get(0)));
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    ctx.startActivity(i);
                } catch (Throwable ignored) {}
            }
        }
    }

    public static GradientDrawable roundRect(int fill, int radius) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setColor(fill);
        gd.setCornerRadius(radius);
        return gd;
    }

    // ---- Custom Miuix-style Pill Switch ----
    public static final class MiuixSwitch extends View {
        private final Palette p;
        private boolean checked;
        private OnToggleListener listener;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        public MiuixSwitch(Context ctx, Palette p, boolean checked) {
            super(ctx);
            this.p = p;
            this.checked = checked;
            setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    toggle();
                }
            });
        }

        public void setOnToggleListener(OnToggleListener l) {
            this.listener = l;
        }

        public boolean isChecked() {
            return checked;
        }

        public void setChecked(boolean c) {
            if (this.checked != c) {
                this.checked = c;
                invalidate();
            }
        }

        public void toggle() {
            this.checked = !this.checked;
            invalidate();
            if (listener != null) listener.onToggled(this.checked);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;
            float r = h * 0.5f;
            rect.set(0f, 0f, w, h);
            paint.setColor(checked ? p.primary : p.switchOffTrack);
            canvas.drawRoundRect(rect, r, r, paint);

            float inset = p.d * 3.2f;
            float thumbR = r - inset;
            float cx = checked ? (w - r) : r;
            paint.setColor(checked ? p.onPrimary : 0xFFFFFFFF);
            canvas.drawCircle(cx, r, thumbR, paint);
        }
    }

    // ---- Custom Miuix-style Thick Capsule Slider ----
    public static final class MiuixSlider extends View {
        private final Palette p;
        private final int min;
        private final int max;
        private final int step;
        private int value;
        private final OnSliderListener listener;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF trackRect = new RectF();
        private final RectF fillRect = new RectF();

        public MiuixSlider(Context ctx, Palette p, int min, int max, int step, int value, OnSliderListener listener) {
            super(ctx);
            this.p = p;
            this.min = min;
            this.max = max;
            this.step = Math.max(1, step);
            this.value = clamp(value);
            this.listener = listener;
        }

        public void setValue(int v) {
            this.value = clamp(v);
            invalidate();
        }

        private int clamp(int v) {
            int c = Math.max(min, Math.min(max, v));
            return min + Math.round((c - min) / (float) step) * step;
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                float w = Math.max(1f, getWidth());
                float frac = Math.max(0f, Math.min(1f, event.getX() / w));
                int next = clamp(Math.round(min + frac * (max - min)));
                boolean changed = (next != value);
                value = next;
                if (changed) invalidate();
                if (listener != null && (changed || action == MotionEvent.ACTION_UP)) {
                    listener.onChanged(value, action == MotionEvent.ACTION_UP);
                }
                return true;
            }
            return super.onTouchEvent(event);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;
            float r = h * 0.5f;
            trackRect.set(0f, 0f, w, h);
            paint.setColor(p.surfaceVariant);
            canvas.drawRoundRect(trackRect, r, r, paint);

            float frac = (max > min) ? ((value - min) / (float) (max - min)) : 1f;
            float fillW = Math.max(h, w * frac);
            fillRect.set(0f, 0f, fillW, h);
            paint.setColor(p.primary);
            canvas.drawRoundRect(fillRect, r, r, paint);

            // Subtle white indicator dot inside right edge of active capsule
            paint.setColor(withAlpha(p.onPrimary, 0.85f));
            canvas.drawCircle(fillW - r, r, p.d * 3.0f, paint);
        }
    }

    // ---- Crisp Miuix Back Arrow ----
    private static final class BackArrowView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final float d;

        BackArrowView(Context ctx, int color, float d) {
            super(ctx);
            this.d = d;
            paint.setColor(color);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.2f * d);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float cx = getWidth() * 0.5f;
            float cy = getHeight() * 0.5f;
            float s = 6.5f * d;
            path.reset();
            path.moveTo(cx + s * 0.4f, cy - s);
            path.lineTo(cx - s * 0.6f, cy);
            path.lineTo(cx + s * 0.4f, cy + s);
            canvas.drawPath(path, paint);
        }
    }

    private static int getBarHeight(Context ctx, String name, int fallback) {
        try {
            int id = ctx.getResources().getIdentifier(name, "dimen", "android");
            if (id > 0) return ctx.getResources().getDimensionPixelSize(id);
        } catch (Throwable ignored) {}
        return fallback;
    }

    private static int sysColor(Context ctx, int resId, int fallback) {
        try {
            return ctx.getColor(resId);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static int withAlpha(int color, float alpha) {
        int a = Math.max(0, Math.min(255, Math.round(alpha * 255f)));
        return (color & 0x00FFFFFF) | (a << 24);
    }

    private static int blend(int c1, int c2, float ratio) {
        float inv = 1f - ratio;
        int r = Math.round(Color.red(c1) * inv + Color.red(c2) * ratio);
        int g = Math.round(Color.green(c1) * inv + Color.green(c2) * ratio);
        int b = Math.round(Color.blue(c1) * inv + Color.blue(c2) * ratio);
        return Color.rgb(r, g, b);
    }

    private static boolean resolveDark(Context ctx) {
        try {
            SharedPreferences ui = ctx.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE);
            String mode = ui.getString("theme_mode", "system");
            if ("dark".equalsIgnoreCase(mode)) return true;
            if ("light".equalsIgnoreCase(mode)) return false;
        } catch (Throwable ignored) {}
        int night = ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return night == Configuration.UI_MODE_NIGHT_YES;
    }

    private static boolean resolveUseMonet(Context ctx) {
        try {
            SharedPreferences ui = ctx.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE);
            return ui.getBoolean("use_monet", true);
        } catch (Throwable ignored) {
            return true;
        }
    }

    public static boolean resolveVietnamese(Context ctx) {
        try {
            SharedPreferences ui = ctx.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE);
            String lang = ui.getString("language", "system");
            if (lang != null) {
                if ("vi".equalsIgnoreCase(lang)) return true;
                if (!"system".equalsIgnoreCase(lang)) return false;
            }
            Locale loc = ctx.getResources().getConfiguration().getLocales().get(0);
            return loc != null && "vi".equalsIgnoreCase(loc.getLanguage());
        } catch (Throwable ignored) {
            return false;
        }
    }
}
