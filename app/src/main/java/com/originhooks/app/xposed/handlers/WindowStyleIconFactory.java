package com.originhooks.app.xposed.handlers;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

public final class WindowStyleIconFactory {
    private static final int ANIM_FRAME_COUNT = 4;

    private WindowStyleIconFactory() {}

    public static Drawable createNormalDrawable(Context ctx, int idx) {
        return new BitmapDrawable(ctx.getResources(), renderIcon(ctx, idx, 0.25f, false));
    }

    public static Drawable[] createAnimDrawables(Context ctx, int idx) {
        Drawable[] frames = new Drawable[ANIM_FRAME_COUNT];
        for (int i = 0; i < ANIM_FRAME_COUNT; i++) {
            float phase = (float) i / (float) ANIM_FRAME_COUNT;
            frames[i] = new BitmapDrawable(ctx.getResources(), renderIcon(ctx, idx, phase, true));
        }
        return frames;
    }

    private static Bitmap renderIcon(Context ctx, int idx, float phase, boolean active) {
        float d = Math.min(2.5f, Math.max(1.5f, ctx.getResources().getDisplayMetrics().density));
        int w = Math.round(56f * d);
        int h = Math.round(42f * d);
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);

        float cx = w * 0.5f;
        float cy = h * 0.52f;
        float rx = Math.min(w * 0.31f, h * 0.44f);
        float ry = rx * 0.54f;
        float ch = rx * 0.94f;

        int[] pal = paletteFor(idx, active);
        // pal: [glow, top1, top2, left1, left2, right1, right2, rim]
        if (active) {
            Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
            glow.setShader(new RadialGradient(cx, cy, rx * 1.45f,
                new int[]{pal[0], pal[0] & 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, rx * 1.45f, glow);
        }

        float topY = cy - ch * 0.52f - ry * 0.48f;
        float midY = topY + ry;
        float frontY = topY + ry * 2f;
        float botLeftY = midY + ch;
        float botFrontY = frontY + ch;

        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.FILL);

        // Left face
        Path leftFace = new Path();
        leftFace.moveTo(cx - rx, midY);
        leftFace.lineTo(cx, frontY);
        leftFace.lineTo(cx, botFrontY);
        leftFace.lineTo(cx - rx, botLeftY);
        leftFace.close();
        p.setShader(new LinearGradient(cx - rx, midY, cx, botFrontY, pal[3], pal[4], Shader.TileMode.CLAMP));
        c.drawPath(leftFace, p);

        // Right face
        Path rightFace = new Path();
        rightFace.moveTo(cx, frontY);
        rightFace.lineTo(cx + rx, midY);
        rightFace.lineTo(cx + rx, botLeftY);
        rightFace.lineTo(cx, botFrontY);
        rightFace.close();
        p.setShader(new LinearGradient(cx, frontY, cx + rx, botLeftY, pal[5], pal[6], Shader.TileMode.CLAMP));
        c.drawPath(rightFace, p);

        // Top face
        Path topFace = new Path();
        topFace.moveTo(cx, topY);
        topFace.lineTo(cx + rx, midY);
        topFace.lineTo(cx, frontY);
        topFace.lineTo(cx - rx, midY);
        topFace.close();
        p.setShader(new LinearGradient(cx, topY, cx, frontY, pal[1], pal[2], Shader.TileMode.CLAMP));
        c.drawPath(topFace, p);

        // Glass rim highlights
        Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(Math.max(1.1f, d * 0.75f));
        rim.setColor(pal[7]);
        c.drawPath(topFace, rim);
        rim.setColor(0x55FFFFFF);
        c.drawLine(cx, frontY, cx, botFrontY, rim);

        // Bespoke artwork per effect
        drawEmblem(c, idx, cx, cy, rx, ch, d, phase, active);
        return bmp;
    }

    private static int[] paletteFor(int idx, boolean a) {
        switch (idx) {
            case WindowStyleConfig.IDX_SNOW:
                return new int[]{0x6680D8FF, 0xF5FFFFFF, a ? 0xE6B9E9FF : 0xDDD5F1FF,
                    a ? 0xE67AD4FF : 0xCC9AD8FA, a ? 0xEE3586E8 : 0xD85DA7E8,
                    a ? 0xE652B4FA : 0xCC7AC2F4, a ? 0xEE2267C8 : 0xD84289D6, 0xCCFFFFFF};
            case WindowStyleConfig.IDX_FIREWORKS:
                return new int[]{0x66FF80AB, a ? 0xF0D8B4FE : 0xE2C4B5FD, a ? 0xE67C3AED : 0xD87E5BEF,
                    a ? 0xEB6B3FD0 : 0xD85E45A8, a ? 0xF22D156A : 0xDF2D1E5E,
                    a ? 0xEB4E27A6 : 0xD848318B, a ? 0xF21B0C45 : 0xDF1D1245, 0xAAFFE082};
            case WindowStyleConfig.IDX_SEASONS: // 4-color seasonal prism!
                return new int[]{0x664ADE80, 0xF0FFD6E8, 0xE6F472B6, // Spring pink top
                    0xE8FACC15, 0xE816A34A, // Summer gold -> lush green left
                    0xE8FB923C, 0xE838BDF8, 0xCCFFFFFF}; // Autumn orange -> Winter frost blue right
            case WindowStyleConfig.IDX_SAKURA:
                return new int[]{0x66F9A8D4, 0xF5FFF1F5, 0xE6FBCFE8,
                    0xE6F9A8D4, 0xE8EC4899, 0xE6F472B6, 0xE8DB2777, 0xDDFFFFFF};
            case WindowStyleConfig.IDX_FIREFLIES:
                return new int[]{0x66BEF264, 0xE634D399, 0xE6065F46,
                    0xEB047857, 0xF2022C22, 0xEB064E3B, 0xF2021C16, 0xAAD9F99D};
            case WindowStyleConfig.IDX_RAIN:
                return new int[]{0x6660A5FA, 0xE8DBEAFE, 0xE093C5FD,
                    0xE664748B, 0xEE334155, 0xE6475569, 0xEE1E293B, 0xBBBAE6FD};
            case WindowStyleConfig.IDX_AUTUMN:
                return new int[]{0x66FB923C, 0xF5FEF3C7, 0xE8FDBA74,
                    0xE8F59E0B, 0xEEB45309, 0xE8EA580C, 0xEE991B1B, 0xCCFEF08A};
            case WindowStyleConfig.IDX_METEOR:
                return new int[]{0x66818CF8, 0xE8312E81, 0xE81E1B4B,
                    0xEB1E3A8A, 0xF40F172A, 0xEB172554, 0xF4090E1A, 0xBB93C5FD};
            case WindowStyleConfig.IDX_AURORA:
                return new int[]{0x662DD4BF, 0xE85EEAD4, 0xE6818CF8,
                    0xE814B8A6, 0xEE1E1B4B, 0xE87C3AED, 0xEE0F172A, 0xCC99F6E4};
            case WindowStyleConfig.IDX_BUBBLES:
                return new int[]{0x6667E8F9, 0xF0ECFEFF, 0xE4E0E7FF,
                    0xDD93C5FD, 0xE4C084FC, 0xDD67E8F9, 0xE4F472B6, 0xEEFFFFFF};
            case WindowStyleConfig.IDX_MATRIX:
                return new int[]{0x6622C55E, 0xE814532D, 0xEE052E16,
                    0xF00A2E1A, 0xF5020A06, 0xF0062112, 0xF5010704, 0xCC4ADE80};
            case WindowStyleConfig.IDX_TET:
                return new int[]{0x66FBBF24, 0xF5FEF08A, 0xE8F59E0B,
                    0xEEEF4444, 0xF2991B1B, 0xEEDC2626, 0xF27F1D1D, 0xDDFFE082};
            default: // IDX_TOUCH
                return new int[]{0x6638BDF8, 0xF2E0F2FE, 0xE6C4B5FD,
                    0xE638BDF8, 0xEE6366F1, 0xE6818CF8, 0xEE4F46E5, 0xDDFFFFFF};
        }
    }

    private static void drawEmblem(Canvas c, int idx, float cx, float cy, float rx, float ch, float d, float phase, boolean active) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStrokeCap(Paint.Cap.ROUND);
        float shift = (float) Math.sin(phase * Math.PI * 2.0);

        switch (idx) {
            case WindowStyleConfig.IDX_SNOW: {
                p.setColor(Color.WHITE);
                p.setStrokeWidth(Math.max(1.2f, d * 0.85f));
                drawSnowflake(c, cx, cy + ch * 0.12f + shift * d * 1.3f, rx * 0.42f, phase * 60f, p);
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(cx - rx * 0.55f, cy - ch * 0.1f + shift * d, d * 1.1f, p);
                c.drawCircle(cx + rx * 0.52f, cy + ch * 0.25f - shift * d, d * 1.2f, p);
                break;
            }
            case WindowStyleConfig.IDX_FIREWORKS: {
                int[] cols = {0xFFFFD54F, 0xFFFF4D6D, 0xFF40E0FF, 0xFFFFAB40, 0xFF69F0AE, 0xFFFF80AB};
                float ex = active ? (0.62f + 0.38f * (float) Math.sin(phase * Math.PI)) : 0.86f;
                for (int i = 0; i < 12; i++) {
                    double ang = i * Math.PI / 6.0 + phase * 0.4;
                    float rOut = rx * (i % 2 == 0 ? 0.72f : 0.48f) * ex;
                    p.setStyle(Paint.Style.STROKE);
                    p.setColor(cols[i % cols.length]);
                    p.setStrokeWidth(Math.max(1.1f, d * 0.85f));
                    float x2 = cx + (float) Math.cos(ang) * rOut;
                    float y2 = cy + (float) Math.sin(ang) * rOut;
                    c.drawLine(cx + (float) Math.cos(ang) * rOut * 0.25f,
                               cy + (float) Math.sin(ang) * rOut * 0.25f, x2, y2, p);
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(Color.WHITE);
                    c.drawCircle(x2, y2, d * 0.85f, p);
                }
                break;
            }
            case WindowStyleConfig.IDX_SEASONS: {
                // Sun (top-left), snowflake (right), leaf/petal (bottom)
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFFFFF59D);
                c.drawCircle(cx - rx * 0.28f, cy - ch * 0.18f, rx * 0.22f, p);
                p.setColor(Color.WHITE);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(1.0f, d * 0.7f));
                drawSnowflake(c, cx + rx * 0.30f, cy + ch * 0.12f, rx * 0.24f, phase * 45f, p);
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFFFFE4E6);
                c.drawOval(new RectF(cx - rx * 0.42f, cy + ch * 0.16f, cx - rx * 0.10f, cy + ch * 0.36f), p);
                break;
            }
            case WindowStyleConfig.IDX_SAKURA: {
                p.setStyle(Paint.Style.FILL);
                drawFlower(c, cx, cy + ch * 0.10f, rx * 0.36f, phase * 50f, 0xFFFFF0F6, 0xFFF472B6, p);
                p.setColor(0xFFFFE4EE);
                c.drawOval(new RectF(cx + rx * 0.28f, cy - ch * 0.32f + shift * d, cx + rx * 0.55f, cy - ch * 0.16f + shift * d), p);
                break;
            }
            case WindowStyleConfig.IDX_FIREFLIES: {
                float[][] pts = {{-0.35f, -0.05f, 1.0f}, {0.28f, 0.15f, 1.2f}, {-0.05f, 0.32f, 0.9f}, {0.38f, -0.25f, 0.85f}};
                for (int i = 0; i < pts.length; i++) {
                    float fx = cx + pts[i][0] * rx + shift * (i % 2 == 0 ? d : -d);
                    float fy = cy + pts[i][1] * ch + shift * (i % 2 == 0 ? -d : d);
                    float rad = rx * 0.26f * pts[i][2];
                    p.setStyle(Paint.Style.FILL);
                    p.setShader(new RadialGradient(fx, fy, rad,
                        new int[]{0xFFFFFFFF, 0xDDECFCCB, 0x66BEF264, 0x00BEF264}, null, Shader.TileMode.CLAMP));
                    c.drawCircle(fx, fy, rad, p);
                }
                break;
            }
            case WindowStyleConfig.IDX_RAIN: {
                p.setStyle(Paint.Style.STROKE);
                p.setColor(0xFFE0F2FE);
                p.setStrokeWidth(Math.max(1.2f, d * 0.85f));
                for (int i = -2; i <= 2; i++) {
                    float off = ((phase + i * 0.23f + 2f) % 1f) * ch * 0.3f;
                    float x1 = cx + i * rx * 0.26f;
                    float y1 = cy - ch * 0.26f + off;
                    c.drawLine(x1, y1, x1 - rx * 0.14f, y1 + ch * 0.42f, p);
                }
                break;
            }
            case WindowStyleConfig.IDX_AUTUMN: {
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFFFEF08A);
                c.save();
                c.translate(cx, cy + ch * 0.10f);
                c.rotate(shift * 14f);
                Path leaf = new Path();
                float s = rx * 0.42f;
                leaf.moveTo(0, -s);
                leaf.lineTo(s * 0.28f, -s * 0.35f);
                leaf.lineTo(s * 0.85f, -s * 0.45f);
                leaf.lineTo(s * 0.45f, s * 0.05f);
                leaf.lineTo(s * 0.72f, s * 0.42f);
                leaf.lineTo(0, s * 0.25f);
                leaf.lineTo(-s * 0.72f, s * 0.42f);
                leaf.lineTo(-s * 0.45f, s * 0.05f);
                leaf.lineTo(-s * 0.85f, -s * 0.45f);
                leaf.lineTo(-s * 0.28f, -s * 0.35f);
                leaf.close();
                c.drawPath(leaf, p);
                c.restore();
                break;
            }
            case WindowStyleConfig.IDX_METEOR: {
                float dx = shift * rx * 0.15f;
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(1.4f, d * 1.1f));
                p.setShader(new LinearGradient(cx + rx * 0.5f + dx, cy - ch * 0.35f, cx - rx * 0.42f + dx, cy + ch * 0.32f,
                    0x0038BDF8, 0xFFFFFFFF, Shader.TileMode.CLAMP));
                c.drawLine(cx + rx * 0.5f + dx, cy - ch * 0.35f, cx - rx * 0.42f + dx, cy + ch * 0.32f, p);
                p.setShader(null);
                p.setStyle(Paint.Style.FILL);
                p.setColor(Color.WHITE);
                c.drawCircle(cx - rx * 0.42f + dx, cy + ch * 0.32f, d * 1.4f, p);
                c.drawCircle(cx + rx * 0.3f, cy + ch * 0.15f, d * 0.8f, p);
                c.drawCircle(cx - rx * 0.35f, cy - ch * 0.22f, d * 0.9f, p);
                break;
            }
            case WindowStyleConfig.IDX_AURORA: {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(2.2f, d * 1.9f));
                Path wave = new Path();
                wave.moveTo(cx - rx * 0.7f, cy + ch * 0.15f);
                wave.cubicTo(cx - rx * 0.25f, cy - ch * 0.45f + shift * d * 2f,
                             cx + rx * 0.25f, cy + ch * 0.45f - shift * d * 2f,
                             cx + rx * 0.7f, cy - ch * 0.15f);
                p.setShader(new LinearGradient(cx - rx * 0.7f, cy, cx + rx * 0.7f, cy,
                    new int[]{0xDD34D399, 0xEE38BDF8, 0xDDDF73FF}, null, Shader.TileMode.CLAMP));
                c.drawPath(wave, p);
                break;
            }
            case WindowStyleConfig.IDX_BUBBLES: {
                drawBubbleIcon(c, cx - rx * 0.15f, cy + ch * 0.08f - shift * d, rx * 0.32f, d);
                drawBubbleIcon(c, cx + rx * 0.34f, cy - ch * 0.15f + shift * d, rx * 0.20f, d);
                drawBubbleIcon(c, cx + rx * 0.18f, cy + ch * 0.34f, rx * 0.14f, d);
                break;
            }
            case WindowStyleConfig.IDX_MATRIX: {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(1.3f, d * 1.0f));
                for (int i = -2; i <= 2; i++) {
                    float x = cx + i * rx * 0.25f;
                    float yBot = cy + ch * 0.36f - (((i + 2) * 0.22f + phase) % 0.6f) * ch * 0.45f;
                    p.setColor(0xAA22C55E);
                    c.drawLine(x, yBot - ch * 0.55f, x, yBot, p);
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(0xFFDCFCE7);
                    c.drawCircle(x, yBot, d * 0.9f, p);
                    p.setStyle(Paint.Style.STROKE);
                }
                break;
            }
            case WindowStyleConfig.IDX_TET: {
                p.setStyle(Paint.Style.FILL);
                drawFlower(c, cx, cy + ch * 0.10f, rx * 0.40f, phase * 45f, 0xFFFDE047, 0xFFEA580C, p);
                break;
            }
            default: { // IDX_TOUCH
                p.setStyle(Paint.Style.STROKE);
                p.setColor(0xEEFFFFFF);
                p.setStrokeWidth(Math.max(1.1f, d * 0.85f));
                float r1 = rx * (0.24f + 0.10f * (1f + shift));
                c.drawCircle(cx, cy + ch * 0.08f, r1, p);
                p.setAlpha(130);
                c.drawCircle(cx, cy + ch * 0.08f, r1 * 1.65f, p);
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFFFFF59D);
                c.drawCircle(cx, cy + ch * 0.08f, d * 1.5f, p);
                break;
            }
        }
    }

    private static void drawBubbleIcon(Canvas c, float x, float y, float r, float d) {
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setShader(new RadialGradient(x - r * 0.3f, y - r * 0.3f, r * 1.15f,
            new int[]{0xBBFFFFFF, 0x4467E8F9, 0x66F472B6}, null, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, fill);
        Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(Math.max(1f, d * 0.7f));
        rim.setColor(0xDDFFFFFF);
        c.drawCircle(x, y, r, rim);
    }

    private static void drawFlower(Canvas c, float cx, float cy, float r, float rotDeg, int petalCol, int centerCol, Paint p) {
        c.save();
        c.translate(cx, cy);
        c.rotate(rotDeg);
        p.setColor(petalCol);
        RectF oval = new RectF(-r * 0.36f, -r, r * 0.36f, -r * 0.14f);
        for (int i = 0; i < 5; i++) {
            c.save();
            c.rotate(i * 72f);
            c.drawOval(oval, p);
            c.restore();
        }
        p.setColor(centerCol);
        c.drawCircle(0f, 0f, r * 0.24f, p);
        c.restore();
    }

    private static void drawSnowflake(Canvas c, float cx, float cy, float r, float rotDeg, Paint p) {
        c.save();
        c.translate(cx, cy);
        c.rotate(rotDeg);
        for (int i = 0; i < 6; i++) {
            c.save();
            c.rotate(i * 60f);
            c.drawLine(0f, 0f, 0f, -r, p);
            float b = r * 0.58f;
            float bl = r * 0.32f;
            c.drawLine(0f, -b, -bl * 0.7f, -b - bl * 0.7f, p);
            c.drawLine(0f, -b, bl * 0.7f, -b - bl * 0.7f, p);
            c.restore();
        }
        c.restore();
    }
}
