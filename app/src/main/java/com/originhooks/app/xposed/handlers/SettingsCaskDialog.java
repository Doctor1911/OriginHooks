package com.originhooks.app.xposed.handlers;

import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;

public final class SettingsCaskDialog {
    private static final String[] PREVIEW_TITLES_VI = {
        "Wi-Fi", "Bluetooth", "Mạng di động", "Màn hình & Độ sáng",
        "Âm thanh & Rung", "Thông báo & Thanh trạng thái", "Màn hình khóa & Hình nền", "Hiệu ứng động",
        "Pin & Hiệu suất", "RAM & Bộ nhớ", "Ứng dụng & Quyền", "Bảo mật & Riêng tư",
        "Vân tay & Khuôn mặt", "Phím tắt & Trợ năng", "Tùy chọn nhà phát triển", "Giới thiệu điện thoại"
    };
    private static final String[] PREVIEW_SUBS_VI = {
        "Đã kết nối • 5GHz", "Đang bật", "5G • SIM 1", "120Hz • Tự động",
        "Chuông • Rung nhẹ", "Hiển thị tốc độ mạng", "Kiểu cửa sổ • Đồng hồ", "Mở khóa • Sạc pin",
        "87% • Cân bằng", "12 GB + 256 GB", "Quản lý ứng dụng", "Đã bảo vệ",
        "Vân tay trong màn hình", "Đa nhiệm thông minh", "Gỡ lỗi USB • Hoạt ảnh", "OriginOS • Android"
    };
    private static final String[] PREVIEW_TITLES_EN = {
        "Wi-Fi", "Bluetooth", "Mobile Network", "Display & Brightness",
        "Sound & Vibration", "Notifications & Status Bar", "Lock Screen & Wallpaper", "Dynamic Effects",
        "Battery & Performance", "RAM & Storage", "Apps & Permissions", "Security & Privacy",
        "Fingerprint & Face", "Shortcuts & Accessibility", "Developer Options", "About Phone"
    };
    private static final String[] PREVIEW_SUBS_EN = {
        "Connected • 5GHz", "On", "5G • SIM 1", "120Hz • Auto",
        "Ring • Light vibration", "Show network speed", "Window style • Clock", "Unlock • Charging",
        "87% • Balanced", "12 GB + 256 GB", "Manage apps", "Protected",
        "In-display fingerprint", "Smart multi-window", "USB debugging • Animation", "OriginOS • Android"
    };
    private static final int[] PREVIEW_COLORS = {
        0xFF3B82F6, 0xFF2563EB, 0xFF10B981, 0xFFF59E0B,
        0xFFEC4899, 0xFFEF4444, 0xFF8B5CF6, 0xFF06B6D4,
        0xFF22C55E, 0xFF6366F1, 0xFF0EA5E9, 0xFF14B8A6,
        0xFFA855F7, 0xFFF97316, 0xFF64748B, 0xFF3B82F6
    };

    private SettingsCaskDialog() {}

    public static void show(Context rawContext) {
        show(rawContext, null);
    }

    public static void show(Context rawContext, final Runnable onDismiss) {
        final Context ctx = MiuixUiHelper.unwrapActivity(rawContext);
        if (ctx == null) return;

        final boolean isVi = MiuixUiHelper.resolveVietnamese(ctx);
        SettingsCaskConfig.Snapshot init = SettingsCaskConfig.readFromApp(ctx);
        final String[] stateStyle = { init.style };
        final int[] stateDuration = { init.durationMs };
        final int[] stateIntensity = { init.intensity };
        final String[] stateCurve = { init.curve };
        final String[] stateDir = { init.direction };
        final boolean[] stateFade = { init.fade };
        final boolean[] stateAllContainers = { init.allContainers };
        final boolean[] stateAlwaysAnimate = { init.alwaysAnimate };
        final int[] stateStagger = { init.staggerMs };

        final MiuixUiHelper.PageScaffold page = MiuixUiHelper.createFullScreenPage(
            ctx,
            isVi ? "Cuộn Cài đặt (iPhone Cask)" : "Settings Cask Scroll",
            SettingsCaskConfig.styleLabel(init.style, isVi) + " • " + init.durationMs + "ms • " + init.intensity + "%"
        );
        final MiuixUiHelper.Palette p = page.p;
        final LinearLayout body = page.body;

        final ArrayList<TextView> styleButtons = new ArrayList<>();
        final ArrayList<TextView> curveButtons = new ArrayList<>();
        final ArrayList<TextView> dirButtons = new ArrayList<>();

        // ---- Section 1: Live Interactive Preview Card ----
        MiuixUiHelper.addSectionTitle(ctx, body, p, isVi ? "Xem thử trực tiếp (Vuốt khung bên dưới)" : "Live Preview (Swipe Below)");
        LinearLayout previewCard = MiuixUiHelper.addCard(ctx, body, p);
        previewCard.setPadding(p.dp(10), p.dp(8), p.dp(10), p.dp(8));

        LinearLayout prevTop = new LinearLayout(ctx);
        prevTop.setOrientation(LinearLayout.HORIZONTAL);
        prevTop.setGravity(Gravity.CENTER_VERTICAL);
        prevTop.setPadding(p.dp(4), 0, p.dp(4), p.dp(6));

        TextView tvHint = new TextView(ctx);
        tvHint.setText(isVi ? "Thử vuốt lên / xuống để kiểm tra độ mượt" : "Swipe up / down to test feel");
        tvHint.setTextSize(12.5f);
        tvHint.setTextColor(p.onSurfaceSummary);
        tvHint.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        prevTop.addView(tvHint);

        TextView btnReplay = new TextView(ctx);
        btnReplay.setText(isVi ? "Chạy thử" : "Replay");
        btnReplay.setTextSize(12.5f);
        btnReplay.setTypeface(Typeface.DEFAULT_BOLD);
        btnReplay.setTextColor(p.onPrimaryContainer);
        btnReplay.setBackground(MiuixUiHelper.roundRect(p.primaryContainer, p.dp(12)));
        btnReplay.setPadding(p.dp(12), p.dp(6), p.dp(12), p.dp(6));
        prevTop.addView(btnReplay);
        previewCard.addView(prevTop);

        final ListView previewList = new ListView(ctx);
        previewList.setDivider(new ColorDrawable(p.divider));
        previewList.setDividerHeight(Math.max(1, Math.round(p.d * 0.6f)));
        previewList.setVerticalScrollBarEnabled(false);
        previewList.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, p.dp(170)
        ));
        previewList.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(true);
                return false;
            }
        });
        previewList.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return PREVIEW_TITLES_VI.length; }
            @Override public Object getItem(int pos) { return isVi ? PREVIEW_TITLES_VI[pos] : PREVIEW_TITLES_EN[pos]; }
            @Override public long getItemId(int pos) { return pos; }

            @Override
            public View getView(int pos, View convertView, ViewGroup parent) {
                LinearLayout row;
                TextView icon;
                TextView t1;
                TextView t2;
                if (convertView instanceof LinearLayout) {
                    row = (LinearLayout) convertView;
                    icon = (TextView) row.getChildAt(0);
                    LinearLayout col = (LinearLayout) row.getChildAt(1);
                    t1 = (TextView) col.getChildAt(0);
                    t2 = (TextView) col.getChildAt(1);
                } else {
                    row = new LinearLayout(ctx);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(p.dp(6), p.dp(8), p.dp(6), p.dp(8));

                    icon = new TextView(ctx);
                    icon.setGravity(Gravity.CENTER);
                    icon.setTextColor(Color.WHITE);
                    icon.setTextSize(12f);
                    icon.setTypeface(Typeface.DEFAULT_BOLD);
                    LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(p.dp(32), p.dp(32));
                    icLp.rightMargin = p.dp(12);
                    icon.setLayoutParams(icLp);
                    row.addView(icon);

                    LinearLayout col = new LinearLayout(ctx);
                    col.setOrientation(LinearLayout.VERTICAL);
                    col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                    t1 = new TextView(ctx);
                    t1.setTextSize(14f);
                    t1.setTypeface(Typeface.DEFAULT_BOLD);
                    t1.setTextColor(p.onSurface);
                    col.addView(t1);

                    t2 = new TextView(ctx);
                    t2.setTextSize(11.5f);
                    t2.setTextColor(p.onSurfaceSummary);
                    col.addView(t2);

                    row.addView(col);

                    TextView arrow = new TextView(ctx);
                    arrow.setText("›");
                    arrow.setTextSize(18f);
                    arrow.setTextColor(p.onSurfaceSummary);
                    row.addView(arrow);
                }
                SettingsCaskAnimator.reset(row);
                String title = isVi
                    ? PREVIEW_TITLES_VI[pos % PREVIEW_TITLES_VI.length]
                    : PREVIEW_TITLES_EN[pos % PREVIEW_TITLES_EN.length];
                icon.setText(title.substring(0, 1));
                icon.setBackground(MiuixUiHelper.roundRect(PREVIEW_COLORS[pos % PREVIEW_COLORS.length], p.dp(10)));
                t1.setText(title);
                t2.setText(isVi
                    ? PREVIEW_SUBS_VI[pos % PREVIEW_SUBS_VI.length]
                    : PREVIEW_SUBS_EN[pos % PREVIEW_SUBS_EN.length]);
                return row;
            }
        });

        final int[] prevWindow = { -1, -1 };
        previewList.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView view, int scrollState) {}

            @Override
            public void onScroll(AbsListView view, int firstVisibleItem, int visibleItemCount, int totalItemCount) {
                if (visibleItemCount <= 0) return;
                int lastVisibleItem = firstVisibleItem + visibleItemCount - 1;
                if (prevWindow[0] < 0) {
                    prevWindow[0] = firstVisibleItem;
                    prevWindow[1] = lastVisibleItem;
                    return;
                }
                SettingsCaskConfig.Snapshot snap = new SettingsCaskConfig.Snapshot(
                    stateStyle[0], stateDuration[0], stateIntensity[0], stateCurve[0],
                    stateDir[0], stateFade[0], stateAllContainers[0], stateAlwaysAnimate[0], stateStagger[0]
                );
                if (lastVisibleItem > prevWindow[1]) {
                    int start = Math.max(firstVisibleItem, prevWindow[1] + 1);
                    int b = 0;
                    for (int idx = start; idx <= lastVisibleItem; idx++) {
                        View c = view.getChildAt(idx - firstVisibleItem);
                        if (c != null) {
                            SettingsCaskAnimator.animate(view, c, true, idx, (long) b * snap.staggerMs, snap);
                            b++;
                        }
                    }
                }
                if (firstVisibleItem < prevWindow[0]) {
                    int end = Math.min(lastVisibleItem, prevWindow[0] - 1);
                    int b = 0;
                    for (int idx = end; idx >= firstVisibleItem; idx--) {
                        View c = view.getChildAt(idx - firstVisibleItem);
                        if (c != null) {
                            SettingsCaskAnimator.animate(view, c, false, idx, (long) b * snap.staggerMs, snap);
                            b++;
                        }
                    }
                }
                prevWindow[0] = firstVisibleItem;
                prevWindow[1] = lastVisibleItem;
            }
        });
        previewCard.addView(previewList);

        final Runnable replayPreview = new Runnable() {
            @Override
            public void run() {
                SettingsCaskConfig.Snapshot snap = new SettingsCaskConfig.Snapshot(
                    stateStyle[0], stateDuration[0], stateIntensity[0], stateCurve[0],
                    stateDir[0], stateFade[0], stateAllContainers[0], stateAlwaysAnimate[0], stateStagger[0]
                );
                boolean down = !SettingsCaskConfig.DIR_UP.equals(snap.direction);
                int cnt = previewList.getChildCount();
                int stagger = Math.max(snap.staggerMs, 35);
                for (int i = 0; i < cnt; i++) {
                    View c = previewList.getChildAt(i);
                    if (c != null) {
                        SettingsCaskAnimator.animate(previewList, c, down, i, (long) i * stagger, snap);
                    }
                }
            }
        };

        final Runnable syncAndRefresh = new Runnable() {
            @Override
            public void run() {
                SettingsCaskConfig.Snapshot snap = new SettingsCaskConfig.Snapshot(
                    stateStyle[0], stateDuration[0], stateIntensity[0], stateCurve[0],
                    stateDir[0], stateFade[0], stateAllContainers[0], stateAlwaysAnimate[0], stateStagger[0]
                );
                SettingsCaskConfig.writeFromApp(ctx, snap);
                page.subtitleView.setText(
                    SettingsCaskConfig.styleLabel(snap.style, isVi)
                        + " • " + snap.durationMs + "ms • " + snap.intensity + "%"
                );
                for (int i = 0; i < styleButtons.size(); i++) {
                    MiuixUiHelper.styleChip(styleButtons.get(i), p, SettingsCaskConfig.ALL_STYLE_IDS[i].equals(snap.style));
                }
                for (int i = 0; i < curveButtons.size(); i++) {
                    MiuixUiHelper.styleChip(curveButtons.get(i), p, SettingsCaskConfig.ALL_CURVE_IDS[i].equals(snap.curve));
                }
                for (int i = 0; i < dirButtons.size(); i++) {
                    MiuixUiHelper.styleChip(dirButtons.get(i), p, SettingsCaskConfig.ALL_DIR_IDS[i].equals(snap.direction));
                }
            }
        };

        btnReplay.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                replayPreview.run();
            }
        });

        // ---- Section 2: 14 Styles ----
        MiuixUiHelper.addSectionTitle(ctx, body, p, isVi ? "Kiểu hiệu ứng (14 kiểu)" : "Animation Style (14 Styles)");
        LinearLayout cardStyles = MiuixUiHelper.addCard(ctx, body, p);
        cardStyles.setPadding(p.dp(12), p.dp(12), p.dp(12), p.dp(12));
        for (int i = 0; i < SettingsCaskConfig.ALL_STYLE_IDS.length; i += 2) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            if (i + 2 < SettingsCaskConfig.ALL_STYLE_IDS.length) rlp.bottomMargin = p.dp(8);
            row.setLayoutParams(rlp);

            for (int col = 0; col < 2; col++) {
                final int idx = i + col;
                if (idx >= SettingsCaskConfig.ALL_STYLE_IDS.length) break;
                TextView chip = new TextView(ctx);
                chip.setText((idx + 1) + ". " + (isVi ? SettingsCaskConfig.STYLE_NAMES_VI[idx] : SettingsCaskConfig.STYLE_NAMES_EN[idx]));
                chip.setTextSize(13f);
                chip.setSingleLine(true);
                chip.setGravity(Gravity.CENTER_VERTICAL);
                chip.setPadding(p.dp(12), p.dp(10), p.dp(10), p.dp(10));
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (col == 0) clp.rightMargin = p.dp(8);
                chip.setLayoutParams(clp);
                chip.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        stateStyle[0] = SettingsCaskConfig.ALL_STYLE_IDS[idx];
                        syncAndRefresh.run();
                        replayPreview.run();
                    }
                });
                styleButtons.add(chip);
                row.addView(chip);
            }
            cardStyles.addView(row);
        }

        // ---- Section 3: Fine Tuning (Miuix Capsule Sliders) ----
        MiuixUiHelper.addSectionTitle(ctx, body, p, isVi ? "Tinh chỉnh tốc độ & độ mạnh" : "Speed & Intensity");
        LinearLayout cardSliders = MiuixUiHelper.addCard(ctx, body, p);

        final TextView tvDur = new TextView(ctx);
        final MiuixUiHelper.MiuixSlider slDur = MiuixUiHelper.addSliderRow(
            ctx, cardSliders, p,
            isVi ? "Thời lượng hiệu ứng" : "Animation Duration",
            tvDur, 150, 800, 10, stateDuration[0], " ms", false,
            new MiuixUiHelper.OnSliderListener() {
                @Override
                public void onChanged(int value, boolean finished) {
                    stateDuration[0] = value;
                    syncAndRefresh.run();
                    if (finished) replayPreview.run();
                }
            }
        );

        final TextView tvInt = new TextView(ctx);
        final MiuixUiHelper.MiuixSlider slInt = MiuixUiHelper.addSliderRow(
            ctx, cardSliders, p,
            isVi ? "Độ mạnh hiệu ứng" : "Effect Intensity",
            tvInt, 30, 150, 5, stateIntensity[0], "%", true,
            new MiuixUiHelper.OnSliderListener() {
                @Override
                public void onChanged(int value, boolean finished) {
                    stateIntensity[0] = value;
                    syncAndRefresh.run();
                    if (finished) replayPreview.run();
                }
            }
        );

        final TextView tvStag = new TextView(ctx);
        final MiuixUiHelper.MiuixSlider slStag = MiuixUiHelper.addSliderRow(
            ctx, cardSliders, p,
            isVi ? "Độ trễ nối đuôi (Stagger)" : "Cascade Stagger Delay",
            tvStag, 0, 60, 5, stateStagger[0], " ms", true,
            new MiuixUiHelper.OnSliderListener() {
                @Override
                public void onChanged(int value, boolean finished) {
                    stateStagger[0] = value;
                    syncAndRefresh.run();
                    if (finished) replayPreview.run();
                }
            }
        );

        // ---- Section 4: Curve & Direction ----
        MiuixUiHelper.addSectionTitle(ctx, body, p, isVi ? "Đường cong chuyển động & Hướng vuốt" : "Motion Curve & Direction");
        LinearLayout cardMotion = MiuixUiHelper.addCard(ctx, body, p);
        cardMotion.setPadding(p.dp(12), p.dp(12), p.dp(12), p.dp(12));

        addChipGrid(
            ctx, cardMotion, p,
            isVi ? SettingsCaskConfig.CURVE_NAMES_VI : SettingsCaskConfig.CURVE_NAMES_EN,
            SettingsCaskConfig.ALL_CURVE_IDS, 3, curveButtons,
            new OnPickId() {
                @Override
                public void onPick(String id) {
                    stateCurve[0] = id;
                    syncAndRefresh.run();
                    replayPreview.run();
                }
            }
        );

        View spacer = new View(ctx);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, p.dp(10)));
        cardMotion.addView(spacer);
        MiuixUiHelper.addDivider(ctx, cardMotion, p);
        View spacer2 = new View(ctx);
        spacer2.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, p.dp(10)));
        cardMotion.addView(spacer2);

        addChipGrid(
            ctx, cardMotion, p,
            isVi ? SettingsCaskConfig.DIR_NAMES_VI : SettingsCaskConfig.DIR_NAMES_EN,
            SettingsCaskConfig.ALL_DIR_IDS, 3, dirButtons,
            new OnPickId() {
                @Override
                public void onPick(String id) {
                    stateDir[0] = id;
                    syncAndRefresh.run();
                    replayPreview.run();
                }
            }
        );

        // ---- Section 5: Scope & Toggles ----
        MiuixUiHelper.addSectionTitle(ctx, body, p, isVi ? "Phạm vi & Hành vi" : "Scope & Behavior");
        LinearLayout cardOpts = MiuixUiHelper.addCard(ctx, body, p);

        final MiuixUiHelper.MiuixSwitch swFade = MiuixUiHelper.addSwitchRow(
            ctx, cardOpts, p,
            isVi ? "Kết hợp mờ dần (Fade-in)" : "Fade-in Opacity",
            isVi ? "Mục mới hiện ra từ mờ sang rõ" : "Fade items smoothly while animating",
            stateFade[0], false,
            new MiuixUiHelper.OnToggleListener() {
                @Override
                public void onToggled(boolean checked) {
                    stateFade[0] = checked;
                    syncAndRefresh.run();
                    replayPreview.run();
                }
            }
        );

        final MiuixUiHelper.MiuixSwitch swAll = MiuixUiHelper.addSwitchRow(
            ctx, cardOpts, p,
            isVi ? "Hoạt động ở mọi trang Cài đặt" : "All Settings Sub-Pages",
            isVi ? "Bật cho cả trang ScrollView & NestedScrollView (Màn hình, Âm thanh, Giới thiệu...)"
                 : "Animate ScrollView / NestedScrollView pages in addition to ListView & RecyclerView",
            stateAllContainers[0], true,
            new MiuixUiHelper.OnToggleListener() {
                @Override
                public void onToggled(boolean checked) {
                    stateAllContainers[0] = checked;
                    syncAndRefresh.run();
                }
            }
        );

        final MiuixUiHelper.MiuixSwitch swAlways = MiuixUiHelper.addSwitchRow(
            ctx, cardOpts, p,
            isVi ? "Chạy lại khi vuốt ngược" : "Re-animate on Scroll Back",
            isVi ? "Tắt nếu chỉ muốn mỗi dòng chạy hiệu ứng 1 lần" : "Disable to animate each row only once",
            stateAlwaysAnimate[0], true,
            new MiuixUiHelper.OnToggleListener() {
                @Override
                public void onToggled(boolean checked) {
                    stateAlwaysAnimate[0] = checked;
                    syncAndRefresh.run();
                }
            }
        );

        MiuixUiHelper.addDivider(ctx, cardOpts, p);
        LinearLayout resetWrap = new LinearLayout(ctx);
        resetWrap.setPadding(0, p.dp(10), 0, p.dp(10));
        TextView btnReset = MiuixUiHelper.createTonalButton(
            ctx, p,
            isVi ? "Khôi phục thông số mặc định" : "Reset to Defaults",
            new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    SettingsCaskConfig.Snapshot def = SettingsCaskConfig.Snapshot.defaults();
                    stateStyle[0] = def.style;
                    stateDuration[0] = def.durationMs;
                    stateIntensity[0] = def.intensity;
                    stateCurve[0] = def.curve;
                    stateDir[0] = def.direction;
                    stateFade[0] = def.fade;
                    stateAllContainers[0] = def.allContainers;
                    stateAlwaysAnimate[0] = def.alwaysAnimate;
                    stateStagger[0] = def.staggerMs;

                    slDur.setValue(def.durationMs);
                    tvDur.setText(def.durationMs + " ms");
                    slInt.setValue(def.intensity);
                    tvInt.setText(def.intensity + "%");
                    slStag.setValue(def.staggerMs);
                    tvStag.setText(def.staggerMs + " ms");
                    swFade.setChecked(def.fade);
                    swAll.setChecked(def.allContainers);
                    swAlways.setChecked(def.alwaysAnimate);

                    syncAndRefresh.run();
                    replayPreview.run();
                }
            }
        );
        btnReset.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        resetWrap.addView(btnReset);
        cardOpts.addView(resetWrap);

        // ---- Section 6: LSPosed Scope Note ----
        MiuixUiHelper.addSectionTitle(ctx, body, p, isVi ? "Ghi chú phạm vi LSPosed" : "LSPosed Scope Tip");
        LinearLayout cardTip = MiuixUiHelper.addCard(ctx, body, p);
        TextView tvTip = new TextView(ctx);
        tvTip.setText(isVi
            ? "Bắt buộc tích «Cài đặt (com.android.settings)». Nếu muốn hiệu ứng chạy luôn ở các trang mở sang app riêng như Pin (com.iqoo.powersaving), Quyền (com.vivo.permissionmanager), Hiệu ứng động (com.vivo.nightpearl), Trợ năng (com.vivo.accessibility), iManager (com.iqoo.secure) thì tích thêm chúng trong LSPosed."
            : "Enable Settings (com.android.settings). You can also tick Vivo companion apps (com.iqoo.powersaving, com.vivo.permissionmanager, com.vivo.nightpearl, com.vivo.accessibility, com.iqoo.secure) in LSPosed scope.");
        tvTip.setTextSize(12.5f);
        tvTip.setLineSpacing(p.dp(2), 1f);
        tvTip.setTextColor(p.onSurfaceSummary);
        tvTip.setPadding(0, p.dp(12), 0, p.dp(12));
        cardTip.addView(tvTip);

        // ---- Sticky Native OriginHooks Bottom Force-Stop Bar ----
        TextView btnForceSettings = MiuixUiHelper.createPrimaryButton(
            ctx, p,
            isVi ? "Buộc dừng Cài đặt (com.android.settings)" : "Force Stop Settings",
            new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    MiuixUiHelper.triggerForceStop(
                        ctx,
                        Collections.singletonList(SettingsCaskConfig.PKG_SETTINGS),
                        "Cài đặt (Settings)",
                        "Settings"
                    );
                }
            }
        );
        btnForceSettings.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        page.bottomBar.addView(btnForceSettings);

        syncAndRefresh.run();
        if (onDismiss != null) {
            page.dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
                @Override
                public void onDismiss(DialogInterface dialog) {
                    onDismiss.run();
                }
            });
        }
        page.dialog.show();
        previewList.postDelayed(replayPreview, 120L);
    }

    private interface OnPickId {
        void onPick(String id);
    }

    private static void addChipGrid(Context ctx, LinearLayout parent, MiuixUiHelper.Palette p,
                                    String[] labels, final String[] ids, int perRow,
                                    ArrayList<TextView> bucket, final OnPickId listener) {
        for (int i = 0; i < ids.length; i += perRow) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            if (i + perRow < ids.length) rlp.bottomMargin = p.dp(8);
            row.setLayoutParams(rlp);

            for (int col = 0; col < perRow; col++) {
                final int idx = i + col;
                if (idx >= ids.length) break;
                TextView chip = new TextView(ctx);
                chip.setText(labels[idx]);
                chip.setTextSize(12.5f);
                chip.setSingleLine(true);
                chip.setGravity(Gravity.CENTER);
                chip.setPadding(p.dp(8), p.dp(10), p.dp(8), p.dp(10));
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (col + 1 < perRow && idx + 1 < ids.length) clp.rightMargin = p.dp(8);
                chip.setLayoutParams(clp);
                chip.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        listener.onPick(ids[idx]);
                    }
                });
                bucket.add(chip);
                row.addView(chip);
            }
            parent.addView(row);
        }
    }
}
