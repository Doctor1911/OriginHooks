package com.originhooks.app.xposed.handlers;

import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Arrays;
import java.util.Collections;

public final class WindowStyleDialog {
    private WindowStyleDialog() {}

    private static boolean isPackageInstalled(Context ctx, String pkg) {
        try {
            return ctx.getPackageManager().getPackageInfo(pkg, 0) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void show(Context rawContext) {
        show(rawContext, null);
    }

    public static void show(Context rawContext, final Runnable onDismiss) {
        final Context ctx = MiuixUiHelper.unwrapActivity(rawContext);
        if (ctx == null) return;

        final boolean isVi = MiuixUiHelper.resolveVietnamese(ctx);
        final MiuixUiHelper.PageScaffold page = MiuixUiHelper.createFullScreenPage(
            ctx,
            isVi ? "Kiểu cửa sổ: 13 Hiệu ứng" : "Window Style: 13 Live FX",
            isVi ? "Màn hình chính, Màn hình khóa & Bảng điều khiển" : "Home, Lock Screen & Control Center"
        );
        final MiuixUiHelper.Palette p = page.p;
        final LinearLayout body = page.body;
        final boolean hasMoodCube = isPackageInstalled(ctx, WindowStyleConfig.PKG_MOODCUBE);

        boolean initLauncher = WindowStyleConfig.readAppBool(ctx, WindowStyleConfig.KEY_WS_LAUNCHER_ENABLED, true);
        boolean initLock = WindowStyleConfig.readAppBool(ctx, WindowStyleConfig.KEY_WS_LOCKSCREEN_ENABLED, true);
        boolean initShade = WindowStyleConfig.readAppBool(ctx, WindowStyleConfig.KEY_WS_SHADE_ENABLED, true);
        boolean initTouch = WindowStyleConfig.readAppBool(ctx, WindowStyleConfig.KEY_WS_LOCKSCREEN_TOUCH, true);
        boolean initBouncer = WindowStyleConfig.readAppBool(ctx, WindowStyleConfig.KEY_WS_LOCKSCREEN_HIDE_BOUNCER, true);
        int initAlpha = Math.max(40, Math.min(100,
            WindowStyleConfig.readAppInt(ctx, WindowStyleConfig.KEY_WS_LOCKSCREEN_ALPHA, 100)));

        // ---- Section 1: Where effects show ----
        MiuixUiHelper.addSectionTitle(ctx, body, p, isVi ? "Vị trí hiển thị" : "Display Locations");
        LinearLayout cardWhere = MiuixUiHelper.addCard(ctx, body, p);

        final MiuixUiHelper.MiuixSwitch swLauncher = MiuixUiHelper.addSwitchRow(
            ctx, cardWhere, p,
            isVi ? "Màn hình chính (Launcher)" : "Home Screen (Launcher)",
            isVi ? "Chạy hiệu ứng trên nền màn hình chính, tự dừng khi mở ứng dụng"
                 : "Render live effects on Home screen, auto-pauses inside apps",
            initLauncher, false,
            new MiuixUiHelper.OnToggleListener() {
                @Override
                public void onToggled(boolean checked) {
                    WindowStyleConfig.writeAppBool(ctx, WindowStyleConfig.KEY_WS_LAUNCHER_ENABLED, checked);
                }
            }
        );

        final MiuixUiHelper.MiuixSwitch swLock = MiuixUiHelper.addSwitchRow(
            ctx, cardWhere, p,
            isVi ? "Màn hình khóa (Lock Screen)" : "Lock Screen",
            isVi ? "Hiển thị hiệu ứng khi bật sáng màn hình khóa, tự tắt khi AOD/tắt màn"
                 : "Display active effects on Lock Screen, auto-pauses on AOD/screen off",
            initLock, true,
            new MiuixUiHelper.OnToggleListener() {
                @Override
                public void onToggled(boolean checked) {
                    WindowStyleConfig.writeAppBool(ctx, WindowStyleConfig.KEY_WS_LOCKSCREEN_ENABLED, checked);
                }
            }
        );

        final MiuixUiHelper.MiuixSwitch swShade = MiuixUiHelper.addSwitchRow(
            ctx, cardWhere, p,
            isVi ? "Bảng điều khiển & Trung tâm thông báo" : "Control Center & Notification Shade",
            isVi ? "Chạy hiệu ứng 120Hz trực tiếp trên nền mờ khi kéo Bảng điều khiển / Thông báo xuống"
                 : "Run live 120Hz effects on the blurred Control Center & Notification Shade",
            initShade, true,
            new MiuixUiHelper.OnToggleListener() {
                @Override
                public void onToggled(boolean checked) {
                    WindowStyleConfig.writeAppBool(ctx, WindowStyleConfig.KEY_WS_SHADE_ENABLED, checked);
                }
            }
        );

        // ---- Section 2: SystemUI Behavior ----
        MiuixUiHelper.addSectionTitle(ctx, body, p, isVi ? "Tùy chỉnh Màn hình khóa & Bảng điều khiển" : "Lock Screen & Shade Behavior");
        LinearLayout cardSysUi = MiuixUiHelper.addCard(ctx, body, p);

        final MiuixUiHelper.MiuixSwitch swTouch = MiuixUiHelper.addSwitchRow(
            ctx, cardSysUi, p,
            isVi ? "Chạm tay tương tác" : "Interactive Touch FX",
            isVi ? "Tia sáng & gợn sóng khi chạm trên Màn hình khóa & Bảng điều khiển (khi bật Chạm tay)"
                 : "Sparkles & ripples on touch when Touch FX is enabled",
            initTouch, false,
            new MiuixUiHelper.OnToggleListener() {
                @Override
                public void onToggled(boolean checked) {
                    WindowStyleConfig.writeAppBool(ctx, WindowStyleConfig.KEY_WS_LOCKSCREEN_TOUCH, checked);
                }
            }
        );

        final MiuixUiHelper.MiuixSwitch swBouncer = MiuixUiHelper.addSwitchRow(
            ctx, cardSysUi, p,
            isVi ? "Ẩn khi mở bảng nhập PIN / Mật khẩu" : "Hide on PIN / Password Bouncer",
            isVi ? "Tạm ẩn hiệu ứng khi nhập mật khẩu mở khóa để nhìn rõ phím số"
                 : "Hide overlay while PIN/pattern pad is visible",
            initBouncer, true,
            new MiuixUiHelper.OnToggleListener() {
                @Override
                public void onToggled(boolean checked) {
                    WindowStyleConfig.writeAppBool(ctx, WindowStyleConfig.KEY_WS_LOCKSCREEN_HIDE_BOUNCER, checked);
                }
            }
        );

        final TextView tvAlphaVal = new TextView(ctx);
        final MiuixUiHelper.MiuixSlider slAlpha = MiuixUiHelper.addSliderRow(
            ctx, cardSysUi, p,
            isVi ? "Độ rõ hiệu ứng (Màn khóa / Bảng ĐK)" : "Overlay Opacity (Lock / Shade)",
            tvAlphaVal, 40, 100, 5, initAlpha, "%", true,
            new MiuixUiHelper.OnSliderListener() {
                @Override
                public void onChanged(int value, boolean finished) {
                    WindowStyleConfig.writeAppInt(ctx, WindowStyleConfig.KEY_WS_LOCKSCREEN_ALPHA, value);
                }
            }
        );

        // ---- Section 3: Active Effects Status & Quick Reset ----
        MiuixUiHelper.addSectionTitle(ctx, body, p, isVi ? "Hiệu ứng đang bật hiện tại" : "Active Effects Status");
        LinearLayout cardStatus = MiuixUiHelper.addCard(ctx, body, p);

        final TextView tvActiveList = new TextView(ctx);
        tvActiveList.setTextSize(14f);
        tvActiveList.setTextColor(p.onSurface);
        tvActiveList.setPadding(0, p.dp(12), 0, p.dp(6));
        cardStatus.addView(tvActiveList);

        final TextView tvSeasonHint = new TextView(ctx);
        tvSeasonHint.setTextSize(12f);
        tvSeasonHint.setTextColor(p.onSurfaceSummary);
        tvSeasonHint.setPadding(0, 0, 0, p.dp(10));
        cardStatus.addView(tvSeasonHint);

        final Runnable updateStatusText = new Runnable() {
            @Override
            public void run() {
                int mask = WindowStyleConfig.readEffectMask(ctx);
                if (mask == 0) {
                    tvActiveList.setText(isVi ? "Không có hiệu ứng nào đang bật." : "No effects currently active.");
                    tvSeasonHint.setVisibility(View.GONE);
                } else {
                    StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < WindowStyleConfig.EFFECT_COUNT; i++) {
                        if ((mask & (1 << i)) != 0) {
                            if (sb.length() > 0) sb.append(" • ");
                            sb.append(WindowStyleConfig.getEffectLabel(ctx, i));
                        }
                    }
                    tvActiveList.setText(sb.toString());
                    if ((mask & WindowStyleConfig.BIT_SEASONS) != 0) {
                        tvSeasonHint.setText(isVi
                            ? "Lưu ý: «4 Mùa» đang bật — vào mùa Đông (tháng 12–2), 4 Mùa sẽ tự động có tuyết rơi kể cả khi tắt riêng Tuyết rơi."
                            : "Note: 4 Seasons is ON — during Winter, it renders snow automatically even if Snowfall is off.");
                        tvSeasonHint.setVisibility(View.VISIBLE);
                    } else {
                        tvSeasonHint.setVisibility(View.GONE);
                    }
                }
            }
        };
        updateStatusText.run();

        MiuixUiHelper.addDivider(ctx, cardStatus, p);
        LinearLayout quickBtns = new LinearLayout(ctx);
        quickBtns.setOrientation(LinearLayout.HORIZONTAL);
        quickBtns.setPadding(0, p.dp(10), 0, p.dp(10));

        TextView btnClearAll = MiuixUiHelper.createTonalButton(
            ctx, p,
            isVi ? "Tắt hết hiệu ứng" : "Clear All FX",
            new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    WindowStyleConfig.writeEffectMask(ctx, 0);
                    WindowStyleConfig.writeAppInt(ctx, WindowStyleConfig.KEY_WS_CLEAR_TS, (int) (System.currentTimeMillis() & 0x7FFFFFFF));
                    tvActiveList.setText(isVi ? "Không có hiệu ứng nào đang bật." : "No effects currently active.");
                    tvSeasonHint.setVisibility(View.GONE);
                    Toast.makeText(ctx, isVi ? "Đã tắt toàn bộ hiệu ứng Kiểu cửa sổ" : "All Window Style effects cleared", Toast.LENGTH_SHORT).show();
                }
            }
        );
        LinearLayout.LayoutParams clrLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        clrLp.rightMargin = p.dp(8);
        btnClearAll.setLayoutParams(clrLp);
        quickBtns.addView(btnClearAll);

        TextView btnReset = MiuixUiHelper.createTonalButton(
            ctx, p,
            isVi ? "Đặt lại mặc định" : "Reset Defaults",
            new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    swLauncher.setChecked(true);
                    swLock.setChecked(true);
                    swShade.setChecked(true);
                    swTouch.setChecked(true);
                    swBouncer.setChecked(true);
                    slAlpha.setValue(100);
                    tvAlphaVal.setText("100%");
                    WindowStyleConfig.writeAppBool(ctx, WindowStyleConfig.KEY_WS_LAUNCHER_ENABLED, true);
                    WindowStyleConfig.writeAppBool(ctx, WindowStyleConfig.KEY_WS_LOCKSCREEN_ENABLED, true);
                    WindowStyleConfig.writeAppBool(ctx, WindowStyleConfig.KEY_WS_SHADE_ENABLED, true);
                    WindowStyleConfig.writeAppBool(ctx, WindowStyleConfig.KEY_WS_LOCKSCREEN_TOUCH, true);
                    WindowStyleConfig.writeAppBool(ctx, WindowStyleConfig.KEY_WS_LOCKSCREEN_HIDE_BOUNCER, true);
                    WindowStyleConfig.writeAppInt(ctx, WindowStyleConfig.KEY_WS_LOCKSCREEN_ALPHA, 100);
                }
            }
        );
        btnReset.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        quickBtns.addView(btnReset);
        cardStatus.addView(quickBtns);

        // ---- Section 4: LSPosed Scope Info Card ----
        MiuixUiHelper.addSectionTitle(ctx, body, p, isVi ? "Phạm vi LSPosed cần bật" : "Required LSPosed Scope");
        LinearLayout cardNote = MiuixUiHelper.addCard(ctx, body, p);
        TextView tvNote = new TextView(ctx);
        if (hasMoodCube) {
            tvNote.setText(isVi
                ? "• Khối tâm trạng (com.vivo.moodcube)\n• Trình khởi chạy (com.bbk.launcher2)\n• Giao diện hệ thống (com.android.systemui)"
                : "• Mood Cube (com.vivo.moodcube)\n• Launcher (com.bbk.launcher2)\n• System UI (com.android.systemui)");
        } else {
            tvNote.setText(isVi
                ? "• Trình khởi chạy (com.bbk.launcher2)\n• Giao diện hệ thống (com.android.systemui)\nKhông tìm thấy Khối tâm trạng (com.vivo.moodcube) — vẫn có thể bật/tắt hiệu ứng tại đây."
                : "• Launcher (com.bbk.launcher2)\n• System UI (com.android.systemui)\nMood Cube (com.vivo.moodcube) not found — you can still control effects from this dialog.");
        }
        tvNote.setTextSize(13f);
        tvNote.setLineSpacing(p.dp(3), 1f);
        tvNote.setTextColor(p.onSurfaceSummary);
        tvNote.setPadding(0, p.dp(12), 0, p.dp(12));
        cardNote.addView(tvNote);

        // ---- Sticky Native OriginHooks Bottom Force-Stop Bar ----
        TextView btnForceAll = MiuixUiHelper.createPrimaryButton(
            ctx, p,
            isVi
                ? (hasMoodCube ? "Buộc dừng tất cả (Launcher + Khối tâm trạng + SystemUI)" : "Buộc dừng tất cả (Launcher + SystemUI)")
                : (hasMoodCube ? "Force Stop All (Launcher + MoodCube + SystemUI)" : "Force Stop All (Launcher + SystemUI)"),
            new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    MiuixUiHelper.triggerForceStop(
                        ctx,
                        hasMoodCube
                            ? Arrays.asList(
                                WindowStyleConfig.PKG_MOODCUBE,
                                WindowStyleConfig.PKG_BBK_LAUNCHER,
                                WindowStyleConfig.PKG_SYSTEMUI
                            )
                            : Arrays.asList(
                                WindowStyleConfig.PKG_BBK_LAUNCHER,
                                WindowStyleConfig.PKG_SYSTEMUI
                            ),
                        hasMoodCube ? "Launcher, Khối tâm trạng & SystemUI" : "Launcher & SystemUI",
                        hasMoodCube ? "Launcher, MoodCube & SystemUI" : "Launcher & SystemUI"
                    );
                }
            }
        );
        LinearLayout.LayoutParams b1Lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        b1Lp.bottomMargin = p.dp(8);
        btnForceAll.setLayoutParams(b1Lp);
        page.bottomBar.addView(btnForceAll);

        TextView btnForceLauncher = MiuixUiHelper.createTonalButton(
            ctx, p,
            isVi
                ? (hasMoodCube ? "Chỉ buộc dừng Launcher & Khối tâm trạng" : "Chỉ buộc dừng Launcher")
                : (hasMoodCube ? "Force Stop Launcher & MoodCube Only" : "Force Stop Launcher Only"),
            new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    MiuixUiHelper.triggerForceStop(
                        ctx,
                        hasMoodCube
                            ? Arrays.asList(WindowStyleConfig.PKG_MOODCUBE, WindowStyleConfig.PKG_BBK_LAUNCHER)
                            : Arrays.asList(WindowStyleConfig.PKG_BBK_LAUNCHER),
                        hasMoodCube ? "Khối tâm trạng & Launcher" : "Launcher",
                        hasMoodCube ? "MoodCube & Launcher" : "Launcher"
                    );
                }
            }
        );
        btnForceLauncher.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        page.bottomBar.addView(btnForceLauncher);

        if (onDismiss != null) {
            page.dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
                @Override
                public void onDismiss(DialogInterface dialog) {
                    onDismiss.run();
                }
            });
        }
        page.dialog.show();
    }
}
