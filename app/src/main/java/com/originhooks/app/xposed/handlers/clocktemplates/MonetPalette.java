package com.originhooks.app.xposed.handlers.clocktemplates;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Color;

final class MonetPalette {
    final int accentFill;
    final int accentRaw;
    final int lightFill;
    final int outlineDark;
    final int softFill;

    private static float hue2rgb(float f, float f2, float f3) {
        float f4;
        if (f3 < 0.0f) {
            f3 += 1.0f;
        }
        if (f3 > 1.0f) {
            f3 -= 1.0f;
        }
        if (f3 < 0.16666667f) {
            f4 = (f2 - f) * 6.0f * f3;
        } else {
            if (f3 < 0.5f) {
                return f2;
            }
            if (f3 >= 0.6666667f) {
                return f;
            }
            f4 = (f2 - f) * (0.6666667f - f3) * 6.0f;
        }
        return f + f4;
    }

    private MonetPalette(int i, int i2, int i3, int i4, int i5) {
        this.lightFill = i;
        this.accentFill = i2;
        this.softFill = i3;
        this.outlineDark = i4;
        this.accentRaw = i5;
    }

    static MonetPalette resolve(Context context, int i) {
        int iEnsureLightnessRange;
        float f;
        int iSysColor = sysColor(context, "system_accent1_50", -854273);
        int iSysColor2 = sysColor(context, "system_accent1_100", -2496769);
        int iSysColor3 = sysColor(context, "system_accent1_200", -5321729);
        int iSysColor4 = sysColor(context, "system_accent1_300", -8146954);
        int iSysColor5 = sysColor(context, "system_accent1_400", -10251032);
        int iEnsureLightnessRange2 = ensureLightnessRange(blend(sysColor(context, "system_neutral1_10", -460033), iSysColor, 0.35f), 0.9f, 0.97f, 0.0f, 0.35f);
        if (i == 1) {
            iEnsureLightnessRange = boostSaturation(iSysColor4, 1.35f, 0.66f);
        } else if (i == 2) {
            iEnsureLightnessRange = ensureLightnessRange(blend(iSysColor2, iSysColor3, 0.45f), 0.74f, 0.86f, 0.25f, 0.58f);
        } else if (i == 3) {
            iEnsureLightnessRange = ensureLightnessRange(boostSaturation(iSysColor5, 1.25f, 0.6f), 0.5f, 0.64f, 0.52f, 0.9f);
            iEnsureLightnessRange2 = -131329;
        } else {
            iEnsureLightnessRange = ensureLightnessRange(blend(iSysColor3, iSysColor4, 0.55f), 0.64f, 0.77f, 0.42f, 0.78f);
        }
        if (i == 1) {
            f = 0.14f;
        } else {
            f = i == 3 ? 0.05f : 0.3f;
        }
        return new MonetPalette(iEnsureLightnessRange2 | (-16777216), iEnsureLightnessRange | (-16777216), ensureLightnessRange(blend(iSysColor2, -1, f), i != 3 ? 0.82f : 0.78f, 0.94f, 0.18f, 0.55f) | (-16777216), -15986664, iSysColor5 | (-16777216));
    }

    static int resolveGlassTint(Context context, int i) {
        if (i == 1) {
            return 16120060;
        }
        if (i == 2) {
            return blend(sysColor(context, "system_accent1_200", -4205320), -1, 0.38f) & 16777215;
        }
        return i == 3 ? 16248804 : 15266042;
    }

    private static int sysColor(Context context, String str, int i) {
        if (context == null) {
            return i;
        }
        try {
            Resources resources = context.getResources();
            int identifier = resources.getIdentifier(str, "color", "android");
            if (identifier != 0) {
                return resources.getColor(identifier, context.getTheme());
            }
        } catch (Throwable unused) {
        }
        return i;
    }

    static int blend(int i, int i2, float f) {
        float f2 = 1.0f - f;
        return Color.argb(255, TemplateConfig.clampInt(Math.round((Color.red(i) * f2) + (Color.red(i2) * f)), 0, 255), TemplateConfig.clampInt(Math.round((Color.green(i) * f2) + (Color.green(i2) * f)), 0, 255), TemplateConfig.clampInt(Math.round((Color.blue(i) * f2) + (Color.blue(i2) * f)), 0, 255));
    }

    private static int boostSaturation(int i, float f, float f2) {
        float[] fArr = new float[3];
        Color.colorToHSV(i, fArr);
        fArr[1] = TemplateConfig.clampF(Math.max(0.32f, fArr[1] * f), 0.25f, 0.88f);
        fArr[2] = TemplateConfig.clampF(Math.max(f2, fArr[2]), 0.68f, 0.96f);
        return Color.HSVToColor(255, fArr);
    }

    private static int ensureLightnessRange(int i, float f, float f2, float f3, float f4) {
        float f5;
        float f6;
        float f7;
        float f8;
        float fRed = Color.red(i) / 255.0f;
        float fGreen = Color.green(i) / 255.0f;
        float fBlue = Color.blue(i) / 255.0f;
        float fMax = Math.max(fRed, Math.max(fGreen, fBlue));
        float fMin = Math.min(fRed, Math.min(fGreen, fBlue));
        float f9 = fMax + fMin;
        float f10 = f9 * 0.5f;
        float f11 = fMax - fMin;
        if (f11 > 1.0E-5f) {
            if (f10 > 0.5f) {
                f9 = (2.0f - fMax) - fMin;
            }
            f6 = f11 / f9;
            if (fMax == fRed) {
                f7 = (fGreen - fBlue) / f11;
                f8 = fGreen < fBlue ? 6.0f : 0.0f;
                f5 = (f7 + f8) / 6.0f;
            } else if (fMax == fGreen) {
                f5 = (((fBlue - fRed) / f11) + 2.0f) / 6.0f;
            } else {
                f7 = (fRed - fGreen) / f11;
                f8 = 4.0f;
                f5 = (f7 + f8) / 6.0f;
            }
        } else {
            f5 = 0.0f;
            f6 = 0.0f;
        }
        float fClampF = TemplateConfig.clampF(f10, f, f2);
        if (f3 <= 0.0f || f6 >= f3) {
            f3 = f6;
        }
        if (f3 <= f4) {
            f4 = f3;
        }
        return hslToColor(f5, f4, fClampF);
    }

    private static int hslToColor(float f, float f2, float f3) {
        float f4 = f3 < 0.5f ? (f2 + 1.0f) * f3 : (f3 + f2) - (f2 * f3);
        float f5 = (f3 * 2.0f) - f4;
        return Color.argb(255, Math.round(hue2rgb(f5, f4, f + 0.33333334f) * 255.0f), Math.round(hue2rgb(f5, f4, f) * 255.0f), Math.round(hue2rgb(f5, f4, f - 0.33333334f) * 255.0f));
    }
}
