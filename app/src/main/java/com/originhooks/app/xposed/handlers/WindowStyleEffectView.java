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
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;
import java.util.Random;

public final class WindowStyleEffectView extends View implements Choreographer.FrameCallback {
    // Pool sizes (all pre-allocated -> ZERO GC churn during animation!)
    private static final int SNOW_COUNT     = 112;
    private static final int SNOW_BINS      = 56;
    private static final int MAX_SNOW_PUFFS = 64;
    private static final int MAX_ROCKETS    = 5;
    private static final int MAX_SPARKS     = 420;
    private static final int MAX_FLASHES    = 6;
    private static final int SAKURA_COUNT   = 44;
    private static final int FIREFLY_COUNT  = 34;
    private static final int RAIN_COUNT     = 95;
    private static final int AUTUMN_COUNT   = 32;
    private static final int STAR_COUNT     = 45;
    private static final int METEOR_COUNT   = 4;
    private static final int BUBBLE_COUNT   = 26;
    private static final int MATRIX_COLS    = 26;
    private static final int TET_COUNT      = 36;
    private static final int FOG_COUNT      = 6;
    private static final int MAX_RIPPLES    = 14;
    private static final int MAX_TOUCH_PTS  = 90;

    private static final int[] FW_PALETTE = {
        0xFFFFD54F, // Gold
        0xFFFF4D6D, // Ruby Coral
        0xFF38BDF8, // Sky Cyan
        0xFF34D399, // Emerald
        0xFFC084FC, // Violet
        0xFFFB923C, // Tangerine
        0xFFFF80AB, // Sakura Rose
        0xFF67E8F9, // Aqua
        0xFFA3E635, // Lime Spark
        0xFFF43F5E  // Crimson
    };

    private static final int[] SAKURA_COLORS = {0xFFFFE4EF, 0xFFFBCFE8, 0xFFF9A8D4, 0xFFFFF5F8};
    private static final int[] AUTUMN_COLORS = {0xFFF59E0B, 0xFFEA580C, 0xFFDC2626, 0xFFFBBF24, 0xFFD97706};
    private static final String MATRIX_CHARS = "01アイウエオカキクケコサシスセソタチツテトナニヌネノハヒフヘホマミムメモヤユヨラリルレロワヲンABCDEF79";

    private static final class Snowflake {
        float x, y, vx, radius, speedY, swayAmp, swayFreq, phase, rot, rotSpeed, flip, flipSpeed;
        int alpha, layer;
        boolean isCrystal;
    }

    private static final class SnowPuff {
        boolean alive;
        float x, y, vx, vy, radius, age, maxAge;
        int alpha;
    }

    private static final class Rocket {
        boolean alive;
        float x, y, prevX, prevY, vx, vy, targetY;
        int color, secondaryColor, pattern;
    }

    private static final class Spark {
        boolean alive;
        float x, y, p1x, p1y, p2x, p2y;
        float vx, vy, age, maxAge, size, drag, gravity;
        int color, nextColor;
        boolean twinkle, isComet, willSplit;
        float splitTime;
    }

    private static final class DetonationFlash {
        boolean alive;
        float x, y, radius, age, maxAge;
        int color;
    }

    private static final class Petal {
        float x, y, vx, vy, size, swayAmp, swayFreq, phase, rot, rotSpeed, flip, flipSpeed;
        int color, alpha, kind; // kind: 0=sakura, 1=autumn, 2=mai(gold), 3=dao(pink)
    }

    private static final class Firefly {
        float x, y, vx, vy, radius, phase, pulseFreq, wanderPhase;
        int color;
    }

    private static final class Raindrop {
        float x, y, length, speed, width;
        int alpha, layer;
    }

    private static final class Star {
        float x, y, radius, phase, freq;
    }

    private static final class Meteor {
        boolean alive;
        float x, y, vx, vy, length, age, maxAge;
        int color;
    }

    private static final class Bubble {
        float x, y, radius, speedY, wobbleAmp, wobbleFreq, phase, hueShift;
        int alpha;
    }

    private static final class MatrixCol {
        float x, y, speed;
        int length, seed;
        float charTimer;
    }

    private static final class FogWisp {
        float x, y, rx, ry, speedX;
        int alpha;
    }

    private static final class TouchRipple {
        boolean alive;
        float x, y, radius, maxRadius, age, maxAge;
        int color;
    }

    private static final class TouchSpark {
        boolean alive;
        float x, y, vx, vy, age, maxAge, size;
        int color;
    }

    private final Random rng = new Random();
    private final Snowflake[] flakes = new Snowflake[SNOW_COUNT];
    private final Rocket[] rockets = new Rocket[MAX_ROCKETS];
    private final Spark[] sparks = new Spark[MAX_SPARKS];
    private final DetonationFlash[] flashes = new DetonationFlash[MAX_FLASHES];
    private final Petal[] sakuras = new Petal[SAKURA_COUNT];
    private final Firefly[] fireflies = new Firefly[FIREFLY_COUNT];
    private final Raindrop[] raindrops = new Raindrop[RAIN_COUNT];
    private final Petal[] autumns = new Petal[AUTUMN_COUNT];
    private final Star[] stars = new Star[STAR_COUNT];
    private final Meteor[] meteors = new Meteor[METEOR_COUNT];
    private final Bubble[] bubbles = new Bubble[BUBBLE_COUNT];
    private final MatrixCol[] matrixCols = new MatrixCol[MATRIX_COLS];
    private final Petal[] tets = new Petal[TET_COUNT];
    private final FogWisp[] fogWisps = new FogWisp[FOG_COUNT];
    private final TouchRipple[] ripples = new TouchRipple[MAX_RIPPLES];
    private final TouchSpark[] touchSparks = new TouchSpark[MAX_TOUCH_PTS];

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF dstRect = new RectF();
    private final Path sharedPath = new Path();
    private final Path maplePath = new Path();
    private final Path petalPath = new Path();

    private Bitmap softFlakeBmp;
    private Bitmap blurFlakeBmp;
    private Bitmap crystalFlakeBmp;

    // Realistic snow accumulation (1D heightmaps -> <0.15ms GPU, zero GC!)
    private final float[] dockSnow = new float[SNOW_BINS];
    private final float[] groundSnow = new float[SNOW_BINS];
    private final float[] snowTemp = new float[SNOW_BINS];
    private final SnowPuff[] snowPuffs = new SnowPuff[MAX_SNOW_PUFFS];
    private final Path snowPath = new Path();
    private final Path snowShadowPath = new Path();
    private final Path snowCrestPath = new Path();
    private final Paint snowFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint snowCrestPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private boolean hasDockBounds;
    private float dockLeft, dockTop, dockRight, dockBottom;
    private boolean snowAccumulateEnabled = false;
    private boolean snowBrushEnabled = true;
    private boolean snowFrostEnabled = false;
    private int snowMaxDepthDp = 22;

    private float windGustCurrent = 0f;
    private float windGustTarget = 0f;
    private float windGustTimer = 3.5f;
    private float snowRelaxTimer = 0f;
    private float frostLevel = 0f;
    private float snowLastTouchX, snowLastTouchY;
    private boolean snowTouchActive;

    private int effectMask;
    private boolean active = true;
    private boolean running;
    private boolean hideWhenInactive;
    private WindowStyleWeatherHelper.WeatherState weatherState;

    private long lastFrameNs;
    private float elapsedSec;
    private float nextRocketTimer = 0.2f;
    private int salvoRemaining = 0;
    private float nextMeteorTimer = 1.2f;
    private float lightningAlpha = 0f;
    private float nextLightningTimer = 4.5f;

    // Touch wind state
    private float lastTouchX, lastTouchY;
    private float touchWindX, touchWindY, touchWindAtX, touchWindAtY;
    private float touchWindEnergy;

    private final float density;
    private int viewW;
    private int viewH;
    private boolean seeded;

    public WindowStyleEffectView(Context context) {
        super(context);
        this.density = Math.max(1f, context.getResources().getDisplayMetrics().density);
        setClickable(false);
        setFocusable(false);
        setFocusableInTouchMode(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setWillNotDraw(false);

        paint.setStrokeCap(Paint.Cap.ROUND);
        glowPaint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(13f * density);

        for (int i = 0; i < SNOW_COUNT; i++) flakes[i] = new Snowflake();
        for (int i = 0; i < MAX_SNOW_PUFFS; i++) snowPuffs[i] = new SnowPuff();
        snowFillPaint.setStyle(Paint.Style.FILL);
        snowCrestPaint.setStyle(Paint.Style.STROKE);
        snowCrestPaint.setStrokeCap(Paint.Cap.ROUND);
        snowCrestPaint.setStrokeWidth(1.4f * density);
        for (int i = 0; i < MAX_ROCKETS; i++) rockets[i] = new Rocket();
        for (int i = 0; i < MAX_SPARKS; i++) sparks[i] = new Spark();
        for (int i = 0; i < MAX_FLASHES; i++) flashes[i] = new DetonationFlash();
        for (int i = 0; i < SAKURA_COUNT; i++) sakuras[i] = new Petal();
        for (int i = 0; i < FIREFLY_COUNT; i++) fireflies[i] = new Firefly();
        for (int i = 0; i < RAIN_COUNT; i++) raindrops[i] = new Raindrop();
        for (int i = 0; i < AUTUMN_COUNT; i++) autumns[i] = new Petal();
        for (int i = 0; i < STAR_COUNT; i++) stars[i] = new Star();
        for (int i = 0; i < METEOR_COUNT; i++) meteors[i] = new Meteor();
        for (int i = 0; i < BUBBLE_COUNT; i++) bubbles[i] = new Bubble();
        for (int i = 0; i < MATRIX_COLS; i++) matrixCols[i] = new MatrixCol();
        for (int i = 0; i < TET_COUNT; i++) tets[i] = new Petal();
        for (int i = 0; i < FOG_COUNT; i++) fogWisps[i] = new FogWisp();
        for (int i = 0; i < MAX_RIPPLES; i++) ripples[i] = new TouchRipple();
        for (int i = 0; i < MAX_TOUCH_PTS; i++) touchSparks[i] = new TouchSpark();

        initPathsAndSprites();
        setVisibility(GONE);
    }

    private void initPathsAndSprites() {
        // Normalized sakura petal shape (-1..1)
        petalPath.moveTo(0f, -1f);
        petalPath.cubicTo(0.75f, -0.75f, 0.85f, 0.35f, 0f, 1f);
        petalPath.cubicTo(-0.85f, 0.35f, -0.75f, -0.75f, 0f, -1f);
        petalPath.close();

        // Normalized maple leaf shape (-1..1)
        maplePath.moveTo(0f, -1f);
        maplePath.lineTo(0.24f, -0.35f);
        maplePath.lineTo(0.88f, -0.45f);
        maplePath.lineTo(0.48f, 0.05f);
        maplePath.lineTo(0.76f, 0.45f);
        maplePath.lineTo(0.18f, 0.32f);
        maplePath.lineTo(0.06f, 0.92f);
        maplePath.lineTo(-0.06f, 0.92f);
        maplePath.lineTo(-0.18f, 0.32f);
        maplePath.lineTo(-0.76f, 0.45f);
        maplePath.lineTo(-0.48f, 0.05f);
        maplePath.lineTo(-0.88f, -0.45f);
        maplePath.lineTo(-0.24f, -0.35f);
        maplePath.close();

        // Cached soft snowflake bokeh sprite
        int sz = Math.max(32, Math.round(18f * density));
        softFlakeBmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888);
        Canvas sc = new Canvas(softFlakeBmp);
        Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG);
        float half = sz * 0.5f;
        sp.setShader(new RadialGradient(half, half, half,
            new int[]{0xFFFFFFFF, 0xCCFFFFFF, 0x33D8F3FF, 0x00FFFFFF},
            new float[]{0f, 0.42f, 0.78f, 1f}, Shader.TileMode.CLAMP));
        sc.drawCircle(half, half, half, sp);

        // Cached soft foreground depth-of-field bokeh snowflake sprite
        int bsz = Math.max(48, Math.round(28f * density));
        blurFlakeBmp = Bitmap.createBitmap(bsz, bsz, Bitmap.Config.ARGB_8888);
        Canvas bc = new Canvas(blurFlakeBmp);
        Paint bp = new Paint(Paint.ANTI_ALIAS_FLAG);
        float bh = bsz * 0.5f;
        bp.setShader(new RadialGradient(bh, bh, bh,
            new int[]{0xDDFFFFFF, 0x99F0F9FF, 0x33CFEAFF, 0x00FFFFFF},
            new float[]{0f, 0.36f, 0.72f, 1f}, Shader.TileMode.CLAMP));
        bc.drawCircle(bh, bh, bh, bp);

        // Cached 6-branch crystal snowflake sprite
        int csz = Math.max(48, Math.round(24f * density));
        crystalFlakeBmp = Bitmap.createBitmap(csz, csz, Bitmap.Config.ARGB_8888);
        Canvas cc = new Canvas(crystalFlakeBmp);
        float ch = csz * 0.5f;
        Paint cg = new Paint(Paint.ANTI_ALIAS_FLAG);
        cg.setShader(new RadialGradient(ch, ch, ch,
            new int[]{0x88FFFFFF, 0x22BCE6FF, 0x00FFFFFF},
            new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        cc.drawCircle(ch, ch, ch, cg);

        Paint cp = new Paint(Paint.ANTI_ALIAS_FLAG);
        cp.setColor(Color.WHITE);
        cp.setStrokeCap(Paint.Cap.ROUND);
        cp.setStrokeWidth(Math.max(1.5f, csz * 0.065f));
        float r = ch * 0.76f;
        cc.save();
        cc.translate(ch, ch);
        for (int i = 0; i < 6; i++) {
            cc.save();
            cc.rotate(i * 60f);
            cc.drawLine(0f, 0f, 0f, -r, cp);
            float b1 = r * 0.48f, l1 = r * 0.28f;
            cc.drawLine(0f, -b1, -l1 * 0.72f, -b1 - l1 * 0.72f, cp);
            cc.drawLine(0f, -b1, l1 * 0.72f, -b1 - l1 * 0.72f, cp);
            float b2 = r * 0.76f, l2 = r * 0.19f;
            cc.drawLine(0f, -b2, -l2 * 0.72f, -b2 - l2 * 0.72f, cp);
            cc.drawLine(0f, -b2, l2 * 0.72f, -b2 - l2 * 0.72f, cp);
            cc.restore();
        }
        cc.restore();
    }

    public void setEffectMask(int mask) {
        int prev = this.effectMask;
        this.effectMask = mask & WindowStyleConfig.ALL_MASK;
        if ((this.effectMask & WindowStyleConfig.BIT_FIREWORKS) == 0) {
            clearFireworks();
        } else if ((prev & WindowStyleConfig.BIT_FIREWORKS) == 0) {
            nextRocketTimer = 0.08f;
            salvoRemaining = 1;
        }
        if ((this.effectMask & WindowStyleConfig.BIT_TOUCH) == 0) {
            for (int i = 0; i < MAX_RIPPLES; i++) ripples[i].alive = false;
            for (int i = 0; i < MAX_TOUCH_PTS; i++) touchSparks[i].alive = false;
        }
        if (!seeded && viewW > 0 && viewH > 0) {
            seedAll();
        }
        updateRunningState();
    }

    public void setDockBounds(float left, float top, float right, float bottom) {
        if (right > left + 60f && top > 60f) {
            this.dockLeft = left;
            this.dockTop = top;
            this.dockRight = right;
            this.dockBottom = bottom;
            this.hasDockBounds = true;
        }
    }

    public void setSnowOptions(boolean accumulate, boolean brush, boolean frost, int maxDepthDp) {
        this.snowAccumulateEnabled = false;
        this.snowBrushEnabled = brush;
        this.snowFrostEnabled = false;
        this.snowMaxDepthDp = 0;
        this.frostLevel = 0f;
    }

    public void clearAccumulatedSnow() {
        for (int i = 0; i < SNOW_BINS; i++) {
            dockSnow[i] = 0f;
            groundSnow[i] = 0f;
        }
        frostLevel = 0f;
        for (int i = 0; i < MAX_SNOW_PUFFS; i++) {
            snowPuffs[i].alive = false;
        }
        invalidate();
    }

    public void onSnowTouchEvent(MotionEvent ev) {
        if (!snowBrushEnabled || !active || !wantSnow() || ev == null) return;
        float x = ev.getRawX();
        float y = ev.getRawY();
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            snowLastTouchX = x;
            snowLastTouchY = y;
            snowTouchActive = true;
            brushSnowAt(x, y, 0f, -65f * density);
        } else if (action == MotionEvent.ACTION_MOVE && snowTouchActive) {
            float dx = x - snowLastTouchX;
            float dy = y - snowLastTouchY;
            float dist = (float) Math.hypot(dx, dy);
            if (dist > 5f * density) {
                // Stir nearby falling flakes gently even if Touch FX is off
                touchWindAtX = x;
                touchWindAtY = y;
                touchWindX = Math.max(-420f * density, Math.min(420f * density, dx * 16f));
                touchWindY = Math.max(-420f * density, Math.min(420f * density, dy * 16f));
                touchWindEnergy = Math.max(touchWindEnergy, 0.85f);
                brushSnowAt(x, y, dx * 12f, Math.min(-35f * density, dy * 8f - 45f * density));
                snowLastTouchX = x;
                snowLastTouchY = y;
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            snowTouchActive = false;
        }
    }

    private void brushSnowAt(float x, float y, float swipeVx, float swipeVy) {
        if (!snowAccumulateEnabled || viewW <= 0 || viewH <= 0) return;
        float radius = 42f * density;
        // 1) Brush Dock snowdrift
        if (hasDockBounds && Math.abs(y - (dockTop - 8f * density)) < 54f * density) {
            float left = dockLeft + 26f * density;
            float right = dockRight - 26f * density;
            if (x >= left - radius && x <= right + radius && right > left + 20f) {
                scoopHeightmap(dockSnow, left, right, dockTop + 2f * density, x, radius, swipeVx, swipeVy);
            }
        }
        // 2) Brush bottom screen snowdrift
        if (y > viewH - 72f * density) {
            scoopHeightmap(groundSnow, 0f, viewW, viewH, x, radius, swipeVx, swipeVy);
        }
    }

    private void scoopHeightmap(float[] map, float x0, float x1, float baseY,
                                float touchX, float radius, float swipeVx, float swipeVy) {
        float span = x1 - x0;
        if (span <= 1f) return;
        int spawned = 0;
        for (int i = 0; i < SNOW_BINS; i++) {
            float bx = x0 + (i / (float) (SNOW_BINS - 1)) * span;
            float dist = Math.abs(bx - touchX);
            if (dist < radius && map[i] > 1.2f * density) {
                float k = 1f - (dist / radius);
                float removed = map[i] * (0.42f + 0.48f * k * k);
                map[i] = Math.max(0f, map[i] - removed);
                if (spawned < 7 && removed > 1.0f * density && rng.nextFloat() < 0.72f) {
                    spawnSnowPuff(bx, baseY - map[i] - 2f * density, swipeVx, swipeVy);
                    spawned++;
                }
            }
        }
    }

    private void spawnSnowPuff(float x, float y, float baseVx, float baseVy) {
        for (int i = 0; i < MAX_SNOW_PUFFS; i++) {
            SnowPuff p = snowPuffs[i];
            if (!p.alive) {
                p.alive = true;
                p.x = x + (rng.nextFloat() - 0.5f) * 14f * density;
                p.y = y + (rng.nextFloat() - 0.5f) * 6f * density;
                p.vx = baseVx * (0.25f + rng.nextFloat() * 0.45f) + (rng.nextFloat() - 0.5f) * 95f * density;
                p.vy = baseVy * (0.35f + rng.nextFloat() * 0.55f) - (35f + rng.nextFloat() * 85f) * density;
                p.radius = (2.2f + rng.nextFloat() * 3.8f) * density;
                p.age = 0f;
                p.maxAge = 0.55f + rng.nextFloat() * 0.55f;
                p.alpha = 185 + rng.nextInt(65);
                return;
            }
        }
    }

    public void setWeatherState(WindowStyleWeatherHelper.WeatherState state) {
        this.weatherState = state;
    }

    public void setHideWhenInactive(boolean hide) {
        this.hideWhenInactive = hide;
        updateRunningState();
    }

    public void setActive(boolean active) {
        this.active = active;
        updateRunningState();
    }

    public void onLauncherTouchEvent(MotionEvent ev) {
        if ((effectMask & WindowStyleConfig.BIT_TOUCH) == 0 || !active || ev == null) return;
        float x = ev.getRawX();
        float y = ev.getRawY();
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            lastTouchX = x;
            lastTouchY = y;
            spawnRipple(x, y, 68f * density);
            for (int i = 0; i < 10; i++) {
                spawnTouchSpark(x, y, 0f, 0f, true);
            }
        } else if (action == MotionEvent.ACTION_MOVE) {
            float dx = x - lastTouchX;
            float dy = y - lastTouchY;
            float dist = (float) Math.hypot(dx, dy);
            if (dist > 6f * density) {
                touchWindAtX = x;
                touchWindAtY = y;
                touchWindX = Math.max(-450f * density, Math.min(450f * density, dx * 18f));
                touchWindY = Math.max(-450f * density, Math.min(450f * density, dy * 18f));
                touchWindEnergy = 1.0f;
                int emit = Math.min(4, Math.max(1, (int) (dist / (10f * density))));
                for (int i = 0; i < emit; i++) {
                    float t = (float) i / emit;
                    spawnTouchSpark(lastTouchX + dx * t, lastTouchY + dy * t, dx * 2.2f, dy * 2.2f, false);
                }
                if (dist > 34f * density && rng.nextFloat() < 0.35f) {
                    spawnRipple(x, y, 42f * density);
                }
                lastTouchX = x;
                lastTouchY = y;
            }
        }
    }

    private void spawnRipple(float x, float y, float maxR) {
        for (int i = 0; i < MAX_RIPPLES; i++) {
            TouchRipple r = ripples[i];
            if (!r.alive) {
                r.alive = true;
                r.x = x;
                r.y = y;
                r.radius = 6f * density;
                r.maxRadius = maxR;
                r.age = 0f;
                r.maxAge = 0.62f;
                r.color = FW_PALETTE[rng.nextInt(FW_PALETTE.length)];
                return;
            }
        }
    }

    private void spawnTouchSpark(float x, float y, float baseVx, float baseVy, boolean burst) {
        for (int i = 0; i < MAX_TOUCH_PTS; i++) {
            TouchSpark s = touchSparks[i];
            if (!s.alive) {
                s.alive = true;
                s.x = x + (rng.nextFloat() - 0.5f) * 8f * density;
                s.y = y + (rng.nextFloat() - 0.5f) * 8f * density;
                double ang = rng.nextFloat() * Math.PI * 2.0;
                float spd = (burst ? (35f + rng.nextFloat() * 85f) : (12f + rng.nextFloat() * 38f)) * density;
                s.vx = baseVx * 0.35f + (float) Math.cos(ang) * spd;
                s.vy = baseVy * 0.35f + (float) Math.sin(ang) * spd;
                s.age = 0f;
                s.maxAge = 0.45f + rng.nextFloat() * 0.45f;
                s.size = (1.8f + rng.nextFloat() * 2.2f) * density;
                s.color = FW_PALETTE[rng.nextInt(FW_PALETTE.length)];
                return;
            }
        }
    }

    private void clearFireworks() {
        for (int i = 0; i < MAX_ROCKETS; i++) rockets[i].alive = false;
        for (int i = 0; i < MAX_SPARKS; i++) sparks[i].alive = false;
        for (int i = 0; i < MAX_FLASHES; i++) flashes[i].alive = false;
    }

    private void updateRunningState() {
        boolean shouldRun = active && effectMask != 0 && isAttachedToWindow();
        if (shouldRun) {
            if (getVisibility() != VISIBLE) setVisibility(VISIBLE);
            if (!running) {
                running = true;
                lastFrameNs = 0L;
                Choreographer.getInstance().postFrameCallback(this);
            }
        } else {
            if (running) {
                running = false;
                Choreographer.getInstance().removeFrameCallback(this);
            }
            if ((effectMask == 0 || hideWhenInactive) && getVisibility() != GONE) {
                setVisibility(GONE);
            }
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        updateRunningState();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (running) {
            running = false;
            Choreographer.getInstance().removeFrameCallback(this);
        }
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        this.viewW = w;
        this.viewH = h;
        if (w > 0 && h > 0 && (!seeded || oldw == 0 || oldh == 0)) {
            seedAll();
        }
    }

    private void seedAll() {
        if (viewW <= 0 || viewH <= 0) return;
        for (int i = 0; i < SNOW_COUNT; i++) resetSnowflake(flakes[i], i, true);
        for (int i = 0; i < SAKURA_COUNT; i++) resetPetal(sakuras[i], 0, true);
        for (int i = 0; i < AUTUMN_COUNT; i++) resetPetal(autumns[i], 1, true);
        for (int i = 0; i < TET_COUNT; i++) resetPetal(tets[i], (i % 2 == 0) ? 2 : 3, true);
        for (int i = 0; i < FIREFLY_COUNT; i++) resetFirefly(fireflies[i]);
        for (int i = 0; i < RAIN_COUNT; i++) resetRaindrop(raindrops[i], i, true);
        for (int i = 0; i < STAR_COUNT; i++) {
            stars[i].x = rng.nextFloat() * viewW;
            stars[i].y = rng.nextFloat() * viewH * 0.65f;
            stars[i].radius = (0.9f + rng.nextFloat() * 1.4f) * density;
            stars[i].phase = rng.nextFloat() * 6.283f;
            stars[i].freq = 1.4f + rng.nextFloat() * 2.5f;
        }
        for (int i = 0; i < BUBBLE_COUNT; i++) resetBubble(bubbles[i], true);
        float colStep = (float) viewW / MATRIX_COLS;
        for (int i = 0; i < MATRIX_COLS; i++) {
            matrixCols[i].x = colStep * (i + 0.5f);
            matrixCols[i].y = -rng.nextFloat() * viewH;
            matrixCols[i].speed = (120f + rng.nextFloat() * 165f) * density;
            matrixCols[i].length = 8 + rng.nextInt(14);
            matrixCols[i].seed = rng.nextInt(10000);
        }
        for (int i = 0; i < FOG_COUNT; i++) {
            fogWisps[i].x = rng.nextFloat() * viewW;
            fogWisps[i].y = viewH * (0.10f + rng.nextFloat() * 0.65f);
            fogWisps[i].rx = viewW * (0.38f + rng.nextFloat() * 0.30f);
            fogWisps[i].ry = viewH * (0.07f + rng.nextFloat() * 0.06f);
            fogWisps[i].speedX = (rng.nextBoolean() ? 1f : -1f) * (8f + rng.nextFloat() * 12f) * density;
            fogWisps[i].alpha = 26 + rng.nextInt(24);
        }
        seeded = true;
    }

    private void resetSnowflake(Snowflake f, int idx, boolean randomY) {
        int layer = idx < 44 ? 0 : (idx < 88 ? 1 : 2);
        f.layer = layer;
        f.x = rng.nextFloat() * viewW;
        f.y = randomY ? rng.nextFloat() * viewH : (-18f * density - rng.nextFloat() * 54f * density);
        f.vx = 0f;
        f.phase = rng.nextFloat() * 6.283f;
        f.rot = rng.nextFloat() * 360f;
        f.flip = rng.nextFloat() * 6.283f;
        if (layer == 0) {
            f.radius = (1.5f + rng.nextFloat() * 1.5f) * density;
            f.speedY = (24f + rng.nextFloat() * 20f) * density;
            f.swayAmp = (7f + rng.nextFloat() * 10f) * density;
            f.swayFreq = 0.52f + rng.nextFloat() * 0.45f;
            f.rotSpeed = 0f;
            f.flipSpeed = 0f;
            f.isCrystal = false;
            f.alpha = 90 + rng.nextInt(58);
        } else if (layer == 1) {
            f.radius = (2.8f + rng.nextFloat() * 2.5f) * density;
            f.speedY = (42f + rng.nextFloat() * 28f) * density;
            f.swayAmp = (14f + rng.nextFloat() * 16f) * density;
            f.swayFreq = 0.68f + rng.nextFloat() * 0.55f;
            f.rotSpeed = (rng.nextBoolean() ? 1f : -1f) * (14f + rng.nextFloat() * 26f);
            f.flipSpeed = 0.9f + rng.nextFloat() * 1.3f;
            f.isCrystal = (idx % 3 != 0);
            f.alpha = 155 + rng.nextInt(65);
        } else {
            f.isCrystal = (idx % 2 == 0);
            f.radius = (f.isCrystal ? (5.2f + rng.nextFloat() * 3.2f) : (7.5f + rng.nextFloat() * 5.0f)) * density;
            f.speedY = (64f + rng.nextFloat() * 38f) * density;
            f.swayAmp = (20f + rng.nextFloat() * 22f) * density;
            f.swayFreq = 0.82f + rng.nextFloat() * 0.6f;
            f.rotSpeed = (rng.nextBoolean() ? 1f : -1f) * (18f + rng.nextFloat() * 34f);
            f.flipSpeed = 1.1f + rng.nextFloat() * 1.5f;
            f.alpha = f.isCrystal ? (195 + rng.nextInt(55)) : (125 + rng.nextInt(55));
        }
    }

    private void resetPetal(Petal p, int kind, boolean randomY) {
        p.kind = kind;
        p.x = rng.nextFloat() * (viewW + 120f * density) - 60f * density;
        p.y = randomY ? rng.nextFloat() * viewH : (-24f * density - rng.nextFloat() * 70f * density);
        p.phase = rng.nextFloat() * 6.283f;
        p.rot = rng.nextFloat() * 360f;
        p.flip = rng.nextFloat() * 6.283f;
        if (kind == 0) { // Sakura
            p.size = (5.5f + rng.nextFloat() * 5.0f) * density;
            p.vy = (34f + rng.nextFloat() * 32f) * density;
            p.vx = -(18f + rng.nextFloat() * 24f) * density;
            p.swayAmp = (18f + rng.nextFloat() * 24f) * density;
            p.swayFreq = 0.9f + rng.nextFloat() * 0.7f;
            p.rotSpeed = (rng.nextBoolean() ? 1f : -1f) * (25f + rng.nextFloat() * 45f);
            p.flipSpeed = 1.6f + rng.nextFloat() * 1.8f;
            p.color = SAKURA_COLORS[rng.nextInt(SAKURA_COLORS.length)];
            p.alpha = 185 + rng.nextInt(60);
        } else if (kind == 1) { // Autumn maple
            p.size = (9.5f + rng.nextFloat() * 7.5f) * density;
            p.vy = (38f + rng.nextFloat() * 34f) * density;
            p.vx = (10f + rng.nextFloat() * 22f) * density;
            p.swayAmp = (28f + rng.nextFloat() * 30f) * density;
            p.swayFreq = 0.75f + rng.nextFloat() * 0.6f;
            p.rotSpeed = (rng.nextBoolean() ? 1f : -1f) * (22f + rng.nextFloat() * 42f);
            p.flipSpeed = 1.2f + rng.nextFloat() * 1.6f;
            p.color = AUTUMN_COLORS[rng.nextInt(AUTUMN_COLORS.length)];
            p.alpha = 195 + rng.nextInt(55);
        } else { // Tet: 2=Hoa Mai (gold), 3=Hoa Dao (pink)
            p.size = (7.0f + rng.nextFloat() * 5.2f) * density;
            p.vy = (30f + rng.nextFloat() * 28f) * density;
            p.vx = (rng.nextFloat() - 0.5f) * 20f * density;
            p.swayAmp = (16f + rng.nextFloat() * 20f) * density;
            p.swayFreq = 0.8f + rng.nextFloat() * 0.6f;
            p.rotSpeed = (rng.nextBoolean() ? 1f : -1f) * (20f + rng.nextFloat() * 38f);
            p.flipSpeed = 1.3f + rng.nextFloat() * 1.2f;
            p.color = (kind == 2) ? (rng.nextBoolean() ? 0xFFFDE047 : 0xFFFACC15) : (rng.nextBoolean() ? 0xFFF472B6 : 0xFFFF80AB);
            p.alpha = 205 + rng.nextInt(45);
        }
    }

    private void resetFirefly(Firefly ff) {
        ff.x = rng.nextFloat() * viewW;
        ff.y = viewH * (0.12f + rng.nextFloat() * 0.78f);
        double ang = rng.nextFloat() * Math.PI * 2.0;
        float spd = (10f + rng.nextFloat() * 18f) * density;
        ff.vx = (float) Math.cos(ang) * spd;
        ff.vy = (float) Math.sin(ang) * spd;
        ff.radius = (4.2f + rng.nextFloat() * 4.5f) * density;
        ff.phase = rng.nextFloat() * 6.283f;
        ff.pulseFreq = 0.8f + rng.nextFloat() * 1.4f;
        ff.wanderPhase = rng.nextFloat() * 6.283f;
        ff.color = rng.nextFloat() < 0.75f ? 0xFFD9F99D : 0xFFFDE047;
    }

    private void resetRaindrop(Raindrop r, int idx, boolean randomY) {
        int layer = idx < 40 ? 0 : (idx < 75 ? 1 : 2);
        r.layer = layer;
        r.x = rng.nextFloat() * (viewW + 180f * density);
        r.y = randomY ? rng.nextFloat() * viewH : (-40f * density - rng.nextFloat() * 120f * density);
        if (layer == 0) {
            r.length = (14f + rng.nextFloat() * 10f) * density;
            r.speed = (480f + rng.nextFloat() * 140f) * density;
            r.width = 0.85f * density;
            r.alpha = 70 + rng.nextInt(45);
        } else if (layer == 1) {
            r.length = (22f + rng.nextFloat() * 14f) * density;
            r.speed = (660f + rng.nextFloat() * 180f) * density;
            r.width = 1.2f * density;
            r.alpha = 115 + rng.nextInt(55);
        } else {
            r.length = (32f + rng.nextFloat() * 18f) * density;
            r.speed = (840f + rng.nextFloat() * 200f) * density;
            r.width = 1.6f * density;
            r.alpha = 165 + rng.nextInt(55);
        }
    }

    private void resetBubble(Bubble b, boolean randomY) {
        b.radius = (9f + rng.nextFloat() * 17f) * density;
        b.x = rng.nextFloat() * viewW;
        b.y = randomY ? rng.nextFloat() * viewH : (viewH + b.radius + rng.nextFloat() * 60f * density);
        b.speedY = (22f + rng.nextFloat() * 34f) * density;
        b.wobbleAmp = (10f + rng.nextFloat() * 18f) * density;
        b.wobbleFreq = 0.7f + rng.nextFloat() * 0.9f;
        b.phase = rng.nextFloat() * 6.283f;
        b.hueShift = rng.nextFloat();
        b.alpha = 115 + rng.nextInt(70);
    }

    // Compute effective flags: 4-Seasons purely switches seasonal particles (no weather overlays)
    private boolean wantSnow() {
        if ((effectMask & WindowStyleConfig.BIT_SNOW) != 0) return true;
        if ((effectMask & WindowStyleConfig.BIT_SEASONS) != 0) {
            WindowStyleWeatherHelper.WeatherState ws = weatherState;
            return ws == null || ws.season == WindowStyleWeatherHelper.SEASON_WINTER;
        }
        return false;
    }

    private boolean wantSakura() {
        if ((effectMask & WindowStyleConfig.BIT_SAKURA) != 0) return true;
        return (effectMask & WindowStyleConfig.BIT_SEASONS) != 0 && weatherState != null
            && weatherState.season == WindowStyleWeatherHelper.SEASON_SPRING;
    }

    private boolean wantAutumn() {
        if ((effectMask & WindowStyleConfig.BIT_AUTUMN) != 0) return true;
        return (effectMask & WindowStyleConfig.BIT_SEASONS) != 0 && weatherState != null
            && weatherState.season == WindowStyleWeatherHelper.SEASON_AUTUMN;
    }

    private boolean wantFireflies() {
        if ((effectMask & WindowStyleConfig.BIT_FIREFLIES) != 0) return true;
        return (effectMask & WindowStyleConfig.BIT_SEASONS) != 0 && weatherState != null
            && weatherState.season == WindowStyleWeatherHelper.SEASON_SUMMER;
    }

    private boolean wantRain() {
        return (effectMask & WindowStyleConfig.BIT_RAIN) != 0;
    }

    private boolean wantLightning() {
        return (effectMask & WindowStyleConfig.BIT_RAIN) != 0;
    }

    private boolean wantMeteors() {
        return (effectMask & WindowStyleConfig.BIT_METEOR) != 0;
    }

    private boolean wantSunbeams() {
        return (effectMask & WindowStyleConfig.BIT_SEASONS) != 0 && weatherState != null
            && weatherState.season == WindowStyleWeatherHelper.SEASON_SUMMER && !weatherState.isNight;
    }

    private boolean wantFog() {
        return false;
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        if (!running) return;
        float dt;
        if (lastFrameNs == 0L) {
            dt = 0.016f;
        } else {
            dt = (frameTimeNanos - lastFrameNs) * 1e-9f;
            if (dt < 0.001f) dt = 0.001f;
            if (dt > 0.05f) dt = 0.05f;
        }
        lastFrameNs = frameTimeNanos;
        elapsedSec += dt;

        if (touchWindEnergy > 0f) {
            touchWindEnergy = Math.max(0f, touchWindEnergy - dt * 2.5f);
        }

        if (viewW > 0 && viewH > 0) {
            if (!seeded) seedAll();
            if (wantSnow()) {
                stepSnow(dt);
            } else {
                stepSnowMelt(dt);
            }
            stepSnowPuffs(dt);
            if ((effectMask & WindowStyleConfig.BIT_FIREWORKS) != 0) stepFireworks(dt);
            if (wantSakura()) stepPetals(sakuras, dt);
            if (wantAutumn()) stepPetals(autumns, dt);
            if ((effectMask & WindowStyleConfig.BIT_TET) != 0) stepPetals(tets, dt);
            if (wantFireflies()) stepFireflies(dt);
            if (wantRain()) stepRain(dt);
            if (wantMeteors()) stepMeteors(dt);
            if ((effectMask & WindowStyleConfig.BIT_BUBBLES) != 0) stepBubbles(dt);
            if ((effectMask & WindowStyleConfig.BIT_MATRIX) != 0) stepMatrix(dt);
            if (wantFog()) stepFog(dt);
            if ((effectMask & WindowStyleConfig.BIT_TOUCH) != 0) stepTouch(dt);
        }

        invalidate();
        if (running) {
            Choreographer.getInstance().postFrameCallback(this);
        }
    }

    // ==================== PHYSICS STEPS ====================

    private void stepSnow(float dt) {
        // Organic winter wind gusts (calm breeze + occasional diagonal flurries)
        windGustTimer -= dt;
        if (windGustTimer <= 0f) {
            if (rng.nextFloat() < 0.42f) {
                windGustTarget = (rng.nextBoolean() ? 1f : -1f) * (24f + rng.nextFloat() * 32f) * density;
                windGustTimer = 2.2f + rng.nextFloat() * 2.8f;
            } else {
                windGustTarget = (rng.nextFloat() - 0.5f) * 14f * density;
                windGustTimer = 3.5f + rng.nextFloat() * 4.5f;
            }
        }
        windGustCurrent += (windGustTarget - windGustCurrent) * Math.min(1f, dt * 1.15f);

        float windBase = ((float) Math.sin(elapsedSec * 0.27f) * 12f
                        + (float) Math.sin(elapsedSec * 0.71f) * 6f) * density + windGustCurrent;

        float dockSpanLeft = hasDockBounds ? (dockLeft + 26f * density) : 0f;
        float dockSpanRight = hasDockBounds ? (dockRight - 26f * density) : 0f;
        float dockSpanW = dockSpanRight - dockSpanLeft;
        float maxDockH = snowMaxDepthDp * density;
        float maxGroundH = (hasDockBounds ? (snowMaxDepthDp * 0.46f) : (snowMaxDepthDp * 1.15f)) * density;

        for (int i = 0; i < SNOW_COUNT; i++) {
            Snowflake f = flakes[i];
            if (touchWindEnergy > 0.05f) {
                float dx = f.x - touchWindAtX;
                float dy = f.y - touchWindAtY;
                float d2 = dx * dx + dy * dy;
                float rMax = 150f * density;
                if (d2 < rMax * rMax) {
                    float falloff = (1f - (float) Math.sqrt(d2) / rMax) * touchWindEnergy;
                    f.vx += touchWindX * falloff * dt * 2.8f;
                }
            }
            f.vx *= (float) Math.pow(0.92f, dt * 60f);
            f.y += f.speedY * dt;
            float sway = (float) Math.cos(elapsedSec * f.swayFreq + f.phase) * f.swayAmp;
            f.x += (windBase * (0.42f + f.layer * 0.34f) + sway + f.vx) * dt;
            f.rot += f.rotSpeed * dt;
            f.flip += f.flipSpeed * dt;

            // Check landing on Dock top edge (Home Screen)
            if (snowAccumulateEnabled && hasDockBounds && dockSpanW > 40f
                    && f.x >= dockSpanLeft && f.x <= dockSpanRight && (i & 1) == 0) {
                float u = (f.x - dockSpanLeft) / dockSpanW;
                int bin = Math.max(0, Math.min(SNOW_BINS - 1, Math.round(u * (SNOW_BINS - 1))));
                float surfaceY = dockTop - dockSnow[bin];
                if (f.y >= surfaceY && f.y <= dockTop + 14f * density) {
                    float taper = (float) Math.pow(Math.max(0f, Math.sin(u * Math.PI)), 0.42);
                    float cap = maxDockH * taper;
                    float add = (0.58f + f.layer * 0.38f) * density;
                    depositSnow(dockSnow, bin, add, cap);
                    resetSnowflake(f, i, false);
                    continue;
                }
            }

            // Check landing on Bottom Screen edge (Lock Screen primary / Home Screen subtle lower rim)
            if (snowAccumulateEnabled && f.x >= 0f && f.x <= viewW) {
                float u = f.x / Math.max(1f, viewW);
                int bin = Math.max(0, Math.min(SNOW_BINS - 1, Math.round(u * (SNOW_BINS - 1))));
                float surfaceY = viewH - groundSnow[bin];
                if (f.y >= surfaceY) {
                    float edge = (2f * u - 1f);
                    float cap = maxGroundH * (hasDockBounds ? 1.0f : (0.88f + 0.28f * edge * edge));
                    float add = (hasDockBounds ? (0.32f + f.layer * 0.20f) : (0.68f + f.layer * 0.42f)) * density;
                    depositSnow(groundSnow, bin, add, cap);
                    resetSnowflake(f, i, false);
                    continue;
                }
            }

            float pad = f.radius * 2.5f;
            if (f.y > viewH + pad) resetSnowflake(f, i, false);
            else if (f.x < -pad) f.x = viewW + pad;
            else if (f.x > viewW + pad) f.x = -pad;
        }

        // Smooth wind-sculpted settling pass + gentle melt if toggle turned off
        if (snowAccumulateEnabled) {
            snowRelaxTimer += dt;
            if (snowRelaxTimer >= 0.22f) {
                snowRelaxTimer = 0f;
                relaxHeightmap(dockSnow, true);
                relaxHeightmap(groundSnow, false);
            }
        } else {
            meltHeightmap(dockSnow, dt * 10f * density);
            meltHeightmap(groundSnow, dt * 10f * density);
        }

        // Gradual corner frost vignette build-up
        if (snowFrostEnabled) {
            frostLevel = Math.min(1.0f, frostLevel + dt / 42f);
        } else {
            frostLevel = Math.max(0f, frostLevel - dt * 0.45f);
        }
    }

    private void stepSnowMelt(float dt) {
        meltHeightmap(dockSnow, dt * 7f * density);
        meltHeightmap(groundSnow, dt * 7f * density);
        if (frostLevel > 0f) {
            frostLevel = Math.max(0f, frostLevel - dt * 0.35f);
        }
    }

    private void stepSnowPuffs(float dt) {
        for (int i = 0; i < MAX_SNOW_PUFFS; i++) {
            SnowPuff p = snowPuffs[i];
            if (!p.alive) continue;
            p.age += dt;
            if (p.age >= p.maxAge) {
                p.alive = false;
                continue;
            }
            p.vx *= (float) Math.pow(0.94f, dt * 60f);
            p.vy += 170f * density * dt;
            p.x += p.vx * dt;
            p.y += p.vy * dt;
        }
    }

    private static void depositSnow(float[] map, int bin, float amount, float cap) {
        if (cap <= 0.1f) return;
        map[bin] = Math.min(cap, map[bin] + amount * 0.56f);
        if (bin > 0) map[bin - 1] = Math.min(cap, map[bin - 1] + amount * 0.22f);
        if (bin < SNOW_BINS - 1) map[bin + 1] = Math.min(cap, map[bin + 1] + amount * 0.22f);
    }

    private void relaxHeightmap(float[] map, boolean taperEnds) {
        snowTemp[0] = taperEnds ? 0f : (map[0] * 0.72f + map[1] * 0.28f);
        snowTemp[SNOW_BINS - 1] = taperEnds ? 0f : (map[SNOW_BINS - 1] * 0.72f + map[SNOW_BINS - 2] * 0.28f);
        for (int i = 1; i < SNOW_BINS - 1; i++) {
            snowTemp[i] = map[i - 1] * 0.18f + map[i] * 0.64f + map[i + 1] * 0.18f;
        }
        System.arraycopy(snowTemp, 0, map, 0, SNOW_BINS);
    }

    private static void meltHeightmap(float[] map, float amount) {
        for (int i = 0; i < SNOW_BINS; i++) {
            if (map[i] > 0f) {
                map[i] = Math.max(0f, map[i] - amount);
            }
        }
    }

    private void stepPetals(Petal[] arr, float dt) {
        float wind = (float) Math.sin(elapsedSec * 0.45f) * 14f * density;
        for (int i = 0; i < arr.length; i++) {
            Petal p = arr[i];
            float extraVx = 0f;
            if (touchWindEnergy > 0.05f) {
                float dx = p.x - touchWindAtX;
                float dy = p.y - touchWindAtY;
                float d2 = dx * dx + dy * dy;
                float rMax = 150f * density;
                if (d2 < rMax * rMax) {
                    float falloff = (1f - (float) Math.sqrt(d2) / rMax) * touchWindEnergy;
                    extraVx = touchWindX * falloff * 0.6f;
                }
            }
            p.y += p.vy * dt;
            float sway = (float) Math.sin(elapsedSec * p.swayFreq + p.phase) * p.swayAmp;
            p.x += (p.vx + wind + sway + extraVx) * dt;
            p.rot += p.rotSpeed * dt;
            p.flip += p.flipSpeed * dt;

            float pad = p.size * 2.5f;
            if (p.y > viewH + pad) {
                resetPetal(p, p.kind, false);
            } else if (p.x < -pad * 2f) {
                p.x = viewW + pad;
            } else if (p.x > viewW + pad * 2f) {
                p.x = -pad;
            }
        }
    }

    private void stepFireflies(float dt) {
        for (int i = 0; i < FIREFLY_COUNT; i++) {
            Firefly ff = fireflies[i];
            ff.wanderPhase += dt * (0.8f + (i % 5) * 0.25f);
            ff.vx += (float) Math.cos(ff.wanderPhase) * 18f * density * dt;
            ff.vy += (float) Math.sin(ff.wanderPhase * 1.3f) * 18f * density * dt;
            float maxSpd = 28f * density;
            float spd = (float) Math.hypot(ff.vx, ff.vy);
            if (spd > maxSpd) {
                ff.vx = ff.vx / spd * maxSpd;
                ff.vy = ff.vy / spd * maxSpd;
            }
            ff.x += ff.vx * dt;
            ff.y += ff.vy * dt;
            if (ff.x < -20f) ff.x = viewW + 20f;
            if (ff.x > viewW + 20f) ff.x = -20f;
            if (ff.y < viewH * 0.08f) ff.vy = Math.abs(ff.vy);
            if (ff.y > viewH * 0.92f) ff.vy = -Math.abs(ff.vy);
        }
    }

    private void stepRain(float dt) {
        for (int i = 0; i < RAIN_COUNT; i++) {
            Raindrop r = raindrops[i];
            r.y += r.speed * dt;
            r.x -= r.speed * 0.16f * dt;
            if (r.y > viewH + r.length || r.x < -40f * density) {
                resetRaindrop(r, i, false);
            }
        }
        if (wantLightning()) {
            if (lightningAlpha > 0f) {
                lightningAlpha = Math.max(0f, lightningAlpha - dt * 3.8f);
            }
            nextLightningTimer -= dt;
            if (nextLightningTimer <= 0f) {
                lightningAlpha = 0.26f + rng.nextFloat() * 0.18f;
                nextLightningTimer = 4.5f + rng.nextFloat() * 7.5f;
            }
        } else {
            lightningAlpha = 0f;
        }
    }

    private void stepMeteors(float dt) {
        nextMeteorTimer -= dt;
        if (nextMeteorTimer <= 0f) {
            for (int i = 0; i < METEOR_COUNT; i++) {
                Meteor m = meteors[i];
                if (!m.alive) {
                    m.alive = true;
                    m.x = viewW * (0.28f + rng.nextFloat() * 0.80f);
                    m.y = viewH * (0.04f + rng.nextFloat() * 0.30f);
                    float spd = (460f + rng.nextFloat() * 260f) * density;
                    double ang = Math.toRadians(132 + rng.nextFloat() * 18);
                    m.vx = (float) Math.cos(ang) * spd;
                    m.vy = (float) Math.sin(ang) * spd;
                    m.length = (65f + rng.nextFloat() * 70f) * density;
                    m.age = 0f;
                    m.maxAge = 0.55f + rng.nextFloat() * 0.45f;
                    m.color = rng.nextBoolean() ? 0xFFE0F2FE : 0xFFFEF9C3;
                    break;
                }
            }
            nextMeteorTimer = 1.2f + rng.nextFloat() * 2.6f;
        }
        for (int i = 0; i < METEOR_COUNT; i++) {
            Meteor m = meteors[i];
            if (!m.alive) continue;
            m.age += dt;
            if (m.age >= m.maxAge) {
                m.alive = false;
                continue;
            }
            m.x += m.vx * dt;
            m.y += m.vy * dt;
        }
    }

    private void stepBubbles(float dt) {
        for (int i = 0; i < BUBBLE_COUNT; i++) {
            Bubble b = bubbles[i];
            b.y -= b.speedY * dt;
            b.x += (float) Math.sin(elapsedSec * b.wobbleFreq + b.phase) * b.wobbleAmp * dt;
            if (b.y < -b.radius * 2f) {
                resetBubble(b, false);
            }
        }
    }

    private void stepMatrix(float dt) {
        for (int i = 0; i < MATRIX_COLS; i++) {
            MatrixCol c = matrixCols[i];
            c.y += c.speed * dt;
            c.charTimer += dt;
            if (c.charTimer > 0.09f) {
                c.charTimer = 0f;
                c.seed += 7;
            }
            float totalH = c.length * 14f * density;
            if (c.y - totalH > viewH) {
                c.y = -rng.nextFloat() * 180f * density;
                c.speed = (120f + rng.nextFloat() * 170f) * density;
                c.length = 8 + rng.nextInt(14);
            }
        }
    }

    private void stepFog(float dt) {
        for (int i = 0; i < FOG_COUNT; i++) {
            FogWisp f = fogWisps[i];
            f.x += f.speedX * dt;
            if (f.x - f.rx > viewW) f.x = -f.rx;
            if (f.x + f.rx < 0) f.x = viewW + f.rx;
        }
    }

    private void stepTouch(float dt) {
        for (int i = 0; i < MAX_RIPPLES; i++) {
            TouchRipple r = ripples[i];
            if (!r.alive) continue;
            r.age += dt;
            if (r.age >= r.maxAge) {
                r.alive = false;
                continue;
            }
            float t = r.age / r.maxAge;
            float ease = 1f - (1f - t) * (1f - t);
            r.radius = 6f * density + (r.maxRadius - 6f * density) * ease;
        }
        for (int i = 0; i < MAX_TOUCH_PTS; i++) {
            TouchSpark s = touchSparks[i];
            if (!s.alive) continue;
            s.age += dt;
            if (s.age >= s.maxAge) {
                s.alive = false;
                continue;
            }
            s.vx *= (float) Math.pow(0.94f, dt * 60f);
            s.vy = s.vy * (float) Math.pow(0.94f, dt * 60f) + 55f * density * dt;
            s.x += s.vx * dt;
            s.y += s.vy * dt;
        }
    }

    // ==================== UPGRADED CINEMATIC FIREWORKS ====================

    private void stepFireworks(float dt) {
        nextRocketTimer -= dt;
        if (nextRocketTimer <= 0f) {
            spawnRocket();
            if (salvoRemaining > 0) {
                salvoRemaining--;
                nextRocketTimer = 0.22f + rng.nextFloat() * 0.22f;
            } else {
                // 35% chance to trigger a festive 2-3 rocket salvo!
                if (rng.nextFloat() < 0.35f) {
                    salvoRemaining = 1 + rng.nextInt(2);
                }
                nextRocketTimer = 0.85f + rng.nextFloat() * 1.15f;
            }
        }

        // Update rockets
        for (int i = 0; i < MAX_ROCKETS; i++) {
            Rocket r = rockets[i];
            if (!r.alive) continue;
            r.prevX = r.x;
            r.prevY = r.y;
            r.vy += 260f * density * dt;
            r.x += r.vx * dt;
            r.y += r.vy * dt;

            if (rng.nextFloat() < 0.78f) {
                spawnTrailSpark(r.x, r.y, 0xFFFFE57F, 1.4f * density);
            }
            if (r.y <= r.targetY || r.vy >= -35f * density) {
                r.alive = false;
                explodeRocket(r);
            }
        }

        // Update flashes
        for (int i = 0; i < MAX_FLASHES; i++) {
            DetonationFlash fl = flashes[i];
            if (!fl.alive) continue;
            fl.age += dt;
            if (fl.age >= fl.maxAge) fl.alive = false;
        }

        // Update sparks (with 3-point curved trail + mid-air Crossette split + Comet trails!)
        for (int i = 0; i < MAX_SPARKS; i++) {
            Spark s = sparks[i];
            if (!s.alive) continue;
            s.age += dt;
            if (s.age >= s.maxAge) {
                s.alive = false;
                continue;
            }
            // Crossette 2nd-stage mid-air split!
            if (s.willSplit && s.age >= s.splitTime) {
                s.willSplit = false;
                s.alive = false;
                explodeCrossetteSubBurst(s.x, s.y, s.nextColor);
                continue;
            }
            // Palm comet shedding golden micro-sparks
            if (s.isComet && rng.nextFloat() < 0.55f) {
                spawnTrailSpark(s.x, s.y, s.nextColor, 1.3f * density);
            }

            s.p2x = s.p1x;
            s.p2y = s.p1y;
            s.p1x = s.x;
            s.p1y = s.y;
            float dragFactor = (float) Math.pow(s.drag, dt * 60f);
            s.vx *= dragFactor;
            s.vy = s.vy * dragFactor + s.gravity * dt;
            s.x += s.vx * dt;
            s.y += s.vy * dt;
        }
    }

    private void spawnRocket() {
        for (int i = 0; i < MAX_ROCKETS; i++) {
            Rocket r = rockets[i];
            if (!r.alive) {
                r.alive = true;
                r.x = viewW * (0.14f + rng.nextFloat() * 0.72f);
                r.y = viewH * (0.86f + rng.nextFloat() * 0.10f);
                r.prevX = r.x;
                r.prevY = r.y;
                r.targetY = viewH * (0.12f + rng.nextFloat() * 0.34f);
                float riseDist = Math.max(130f * density, r.y - r.targetY);
                r.vy = -(float) Math.sqrt(2.0 * 260f * density * riseDist + 18000f * density * density);
                r.vx = (rng.nextFloat() - 0.5f) * 52f * density;
                int c1 = rng.nextInt(FW_PALETTE.length);
                int c2 = (c1 + 1 + rng.nextInt(FW_PALETTE.length - 1)) % FW_PALETTE.length;
                r.color = FW_PALETTE[c1];
                r.secondaryColor = FW_PALETTE[c2];
                r.pattern = rng.nextInt(7); // 7 diverse cinematic patterns!
                return;
            }
        }
    }

    private void spawnFlash(float x, float y, float radius, int color) {
        for (int i = 0; i < MAX_FLASHES; i++) {
            DetonationFlash fl = flashes[i];
            if (!fl.alive) {
                fl.alive = true;
                fl.x = x;
                fl.y = y;
                fl.radius = radius;
                fl.age = 0f;
                fl.maxAge = 0.28f;
                fl.color = color;
                return;
            }
        }
    }

    private Spark allocSpark() {
        for (int i = 0; i < MAX_SPARKS; i++) {
            if (!sparks[i].alive) return sparks[i];
        }
        return null;
    }

    private void initSparkPos(Spark s, float x, float y) {
        s.alive = true;
        s.x = x; s.y = y;
        s.p1x = x; s.p1y = y;
        s.p2x = x; s.p2y = y;
        s.age = 0f;
        s.isComet = false;
        s.willSplit = false;
        s.twinkle = false;
    }

    private void spawnTrailSpark(float x, float y, int color, float sz) {
        Spark s = allocSpark();
        if (s == null) return;
        initSparkPos(s, x, y);
        s.vx = (rng.nextFloat() - 0.5f) * 28f * density;
        s.vy = (18f + rng.nextFloat() * 42f) * density;
        s.maxAge = 0.22f + rng.nextFloat() * 0.24f;
        s.size = sz;
        s.drag = 0.93f;
        s.gravity = 135f * density;
        s.color = color;
        s.nextColor = color;
    }

    private void explodeCrossetteSubBurst(float x, float y, int col) {
        spawnFlash(x, y, 42f * density, col);
        int subCount = 12;
        float spdBase = (58f + rng.nextFloat() * 34f) * density;
        for (int i = 0; i < subCount; i++) {
            Spark s = allocSpark();
            if (s == null) break;
            initSparkPos(s, x, y);
            double ang = (i * Math.PI * 2.0 / subCount) + (rng.nextFloat() - 0.5f) * 0.22;
            float spd = spdBase * (0.7f + rng.nextFloat() * 0.5f);
            s.vx = (float) Math.cos(ang) * spd;
            s.vy = (float) Math.sin(ang) * spd;
            s.maxAge = 0.65f + rng.nextFloat() * 0.40f;
            s.size = (1.7f + rng.nextFloat() * 1.1f) * density;
            s.drag = 0.955f;
            s.gravity = 110f * density;
            s.color = col;
            s.nextColor = 0xFFFFF8DC;
            s.twinkle = true;
        }
    }

    private void explodeRocket(Rocket r) {
        float baseSpeed = (115f + rng.nextFloat() * 82f) * density;
        spawnFlash(r.x, r.y, (85f + rng.nextFloat() * 35f) * density, r.color);

        switch (r.pattern) {
            case 0: { // 3D Spherical Chrysanthemum
                int count = 72;
                for (int i = 0; i < count; i++) {
                    Spark s = allocSpark();
                    if (s == null) break;
                    initSparkPos(s, r.x, r.y);
                    double theta = rng.nextFloat() * Math.PI * 2.0;
                    float z = rng.nextFloat() * 2f - 1f;
                    float radial = (float) Math.sqrt(Math.max(0.05f, 1f - z * z));
                    float spd = baseSpeed * (0.65f + 0.45f * radial);
                    s.vx = (float) Math.cos(theta) * spd;
                    s.vy = (float) Math.sin(theta) * spd;
                    s.maxAge = 1.15f + rng.nextFloat() * 0.60f;
                    s.size = (2.1f + rng.nextFloat() * 1.5f) * density;
                    s.drag = 0.962f;
                    s.gravity = 105f * density;
                    s.color = (i % 3 == 0) ? r.secondaryColor : r.color;
                    s.nextColor = 0xFFFFF3B0;
                    s.twinkle = (i % 4 == 0);
                }
                break;
            }
            case 1: { // Golden Brocade Willow (Liễu rủ vàng kim)
                int count = 64;
                for (int i = 0; i < count; i++) {
                    Spark s = allocSpark();
                    if (s == null) break;
                    initSparkPos(s, r.x, r.y);
                    double ang = (i * Math.PI * 2.0 / count) + (rng.nextFloat() - 0.5f) * 0.16;
                    float spd = baseSpeed * (0.35f + rng.nextFloat() * 0.78f);
                    s.vx = (float) Math.cos(ang) * spd;
                    s.vy = (float) Math.sin(ang) * spd - 22f * density;
                    s.maxAge = 1.65f + rng.nextFloat() * 0.75f;
                    s.size = (1.9f + rng.nextFloat() * 1.3f) * density;
                    s.drag = 0.956f;
                    s.gravity = 175f * density;
                    s.color = (i % 4 == 0) ? 0xFFFFF8DC : 0xFFFFD54F;
                    s.nextColor = 0xFFFF9E2C;
                    s.twinkle = true;
                }
                break;
            }
            case 2: { // Tilted 3D Double Concentric Ring + Pistil
                int count = 68;
                double tilt = (rng.nextFloat() - 0.5f) * 0.75;
                float squash = 0.55f + rng.nextFloat() * 0.35f;
                float cosT = (float) Math.cos(tilt), sinT = (float) Math.sin(tilt);
                for (int i = 0; i < count; i++) {
                    Spark s = allocSpark();
                    if (s == null) break;
                    initSparkPos(s, r.x, r.y);
                    boolean inner = (i >= 44);
                    int idx = inner ? (i - 44) : i;
                    int tot = inner ? 24 : 44;
                    double ang = idx * Math.PI * 2.0 / tot;
                    float ringSpd = baseSpeed * (inner ? 0.50f : 0.98f);
                    float lx = (float) Math.cos(ang) * ringSpd;
                    float ly = (float) Math.sin(ang) * ringSpd * squash;
                    s.vx = lx * cosT - ly * sinT;
                    s.vy = lx * sinT + ly * cosT;
                    s.maxAge = 1.15f + rng.nextFloat() * 0.45f;
                    s.size = (inner ? 2.0f : 2.5f) * density;
                    s.drag = 0.964f;
                    s.gravity = 88f * density;
                    s.color = inner ? r.secondaryColor : r.color;
                    s.nextColor = Color.WHITE;
                    s.twinkle = !inner && (i % 3 == 0);
                }
                break;
            }
            case 3: { // Romantic Glowing Heart Burst!
                int count = 52;
                float scale = (5.2f + rng.nextFloat() * 2.4f) * density;
                int heartCol = rng.nextBoolean() ? 0xFFFF4D6D : 0xFFFF80AB;
                for (int i = 0; i < count; i++) {
                    Spark s = allocSpark();
                    if (s == null) break;
                    initSparkPos(s, r.x, r.y);
                    double t = i * Math.PI * 2.0 / count;
                    float sinT = (float) Math.sin(t);
                    float hx = 16f * sinT * sinT * sinT;
                    float hy = -(13f * (float) Math.cos(t) - 5f * (float) Math.cos(2 * t)
                               - 2f * (float) Math.cos(3 * t) - (float) Math.cos(4 * t));
                    s.vx = hx * scale;
                    s.vy = hy * scale;
                    s.maxAge = 1.35f + rng.nextFloat() * 0.40f;
                    s.size = (2.3f + rng.nextFloat() * 1.1f) * density;
                    s.drag = 0.955f;
                    s.gravity = 68f * density;
                    s.color = (i % 5 == 0) ? 0xFFFFE082 : heartCol;
                    s.nextColor = 0xFFFFCCD5;
                    s.twinkle = (i % 2 == 0);
                }
                break;
            }
            case 4: { // Sweeping Palm Comets (Cọ xòe)
                int branches = 8 + rng.nextInt(3);
                for (int i = 0; i < branches; i++) {
                    Spark s = allocSpark();
                    if (s == null) break;
                    initSparkPos(s, r.x, r.y);
                    double ang = (i * Math.PI * 2.0 / branches) + (rng.nextFloat() - 0.5f) * 0.25;
                    float spd = baseSpeed * (0.85f + rng.nextFloat() * 0.35f);
                    s.vx = (float) Math.cos(ang) * spd;
                    s.vy = (float) Math.sin(ang) * spd - 30f * density;
                    s.maxAge = 1.25f + rng.nextFloat() * 0.45f;
                    s.size = 3.4f * density;
                    s.drag = 0.966f;
                    s.gravity = 165f * density;
                    s.color = 0xFFFFF3B0;
                    s.nextColor = r.color;
                    s.isComet = true;
                }
                break;
            }
            case 5: { // 2-Stage Crossette Split (Pháo hoa Nổ 2 tầng!)
                int starsCount = 7 + rng.nextInt(3);
                for (int i = 0; i < starsCount; i++) {
                    Spark s = allocSpark();
                    if (s == null) break;
                    initSparkPos(s, r.x, r.y);
                    double ang = (i * Math.PI * 2.0 / starsCount) + (rng.nextFloat() - 0.5f) * 0.18;
                    float spd = baseSpeed * (0.82f + rng.nextFloat() * 0.25f);
                    s.vx = (float) Math.cos(ang) * spd;
                    s.vy = (float) Math.sin(ang) * spd;
                    s.maxAge = 0.70f;
                    s.splitTime = 0.38f + rng.nextFloat() * 0.14f;
                    s.willSplit = true;
                    s.size = 3.6f * density;
                    s.drag = 0.968f;
                    s.gravity = 90f * density;
                    s.color = r.color;
                    s.nextColor = FW_PALETTE[(i + rng.nextInt(FW_PALETTE.length)) % FW_PALETTE.length];
                }
                break;
            }
            default: { // Grand Finale Multicolor Crackle Peony
                int count = 76;
                for (int i = 0; i < count; i++) {
                    Spark s = allocSpark();
                    if (s == null) break;
                    initSparkPos(s, r.x, r.y);
                    double ang = (i * Math.PI * 2.0 / count) + (rng.nextFloat() - 0.5f) * 0.20;
                    float spd = baseSpeed * (0.28f + rng.nextFloat() * 0.88f);
                    s.vx = (float) Math.cos(ang) * spd;
                    s.vy = (float) Math.sin(ang) * spd;
                    s.maxAge = 1.05f + rng.nextFloat() * 0.65f;
                    s.size = (2.0f + rng.nextFloat() * 1.6f) * density;
                    s.drag = 0.958f;
                    s.gravity = 120f * density;
                    s.color = FW_PALETTE[(i + rng.nextInt(4)) % FW_PALETTE.length];
                    s.nextColor = 0xFFFFFFFF;
                    s.twinkle = true;
                }
                break;
            }
        }
    }

    // ==================== RENDERING ====================

    @Override
    protected void onDraw(Canvas canvas) {
        if (!seeded) return;

        // Atmospheric backdrops first
        if ((effectMask & WindowStyleConfig.BIT_AURORA) != 0) drawAurora(canvas);
        if (wantSunbeams()) drawSunbeams(canvas);
        if (wantFog()) drawFog(canvas);
        if (wantMeteors()) drawMeteors(canvas);
        if ((effectMask & WindowStyleConfig.BIT_MATRIX) != 0) drawMatrix(canvas);

        // Ambient particles
        if (wantRain()) drawRain(canvas);
        if (wantSnow()) drawSnow(canvas);
        if (wantSakura()) drawPetals(canvas, sakuras);
        if (wantAutumn()) drawPetals(canvas, autumns);
        if ((effectMask & WindowStyleConfig.BIT_TET) != 0) drawPetals(canvas, tets);
        if (wantFireflies()) drawFireflies(canvas);
        if ((effectMask & WindowStyleConfig.BIT_BUBBLES) != 0) drawBubbles(canvas);

        // Luminous hero effects on top
        if ((effectMask & WindowStyleConfig.BIT_FIREWORKS) != 0) drawFireworks(canvas);
        if ((effectMask & WindowStyleConfig.BIT_TOUCH) != 0) drawTouch(canvas);
    }

    private void drawAurora(Canvas canvas) {
        float topH = viewH * 0.44f;
        int[][] ribbons = {
            {0x002DD4BF, 0x552DD4BF, 0x2238BDF8, 0x0038BDF8},
            {0x00818CF8, 0x4CA855F7, 0x28F472B6, 0x00F472B6},
            {0x0034D399, 0x4434D399, 0x2067E8F9, 0x0067E8F9}
        };
        for (int r = 0; r < 3; r++) {
            sharedPath.reset();
            float baseY = topH * (0.28f + r * 0.22f);
            float amp = topH * (0.14f + r * 0.04f);
            float freq = 0.55f + r * 0.22f;
            float phase = elapsedSec * (0.42f + r * 0.14f) + r * 2.1f;

            sharedPath.moveTo(0f, 0f);
            int segs = 14;
            for (int i = 0; i <= segs; i++) {
                float u = (float) i / segs;
                float x = u * viewW;
                float y = baseY + (float) Math.sin(u * Math.PI * 2.0 * freq + phase) * amp
                                + (float) Math.cos(u * Math.PI * 3.0 - phase * 0.7f) * (amp * 0.45f);
                sharedPath.lineTo(x, y);
            }
            sharedPath.lineTo(viewW, 0f);
            sharedPath.close();

            glowPaint.setShader(new LinearGradient(0f, 0f, 0f, baseY + amp * 1.4f,
                ribbons[r], new float[]{0f, 0.42f, 0.75f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawPath(sharedPath, glowPaint);
        }
        glowPaint.setShader(null);
    }

    private void drawSunbeams(Canvas canvas) {
        float pulse = 0.75f + 0.25f * (float) Math.sin(elapsedSec * 0.7f);
        glowPaint.setShader(new RadialGradient(viewW * 0.85f, viewH * 0.06f, viewW * 0.85f,
            new int[]{((int) (55 * pulse) << 24) | 0xFFF3B0, ((int) (22 * pulse) << 24) | 0xFDE047, 0x00FDE047},
            new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, viewW, viewH * 0.55f, glowPaint);
        glowPaint.setShader(null);
    }

    private void drawFog(Canvas canvas) {
        for (int i = 0; i < FOG_COUNT; i++) {
            FogWisp f = fogWisps[i];
            int cCenter = (f.alpha << 24) | 0xE2E8F0;
            glowPaint.setShader(new RadialGradient(f.x, f.y, f.rx,
                new int[]{cCenter, 0x00E2E8F0}, null, Shader.TileMode.CLAMP));
            canvas.save();
            canvas.translate(f.x, f.y);
            canvas.scale(1f, f.ry / Math.max(1f, f.rx));
            canvas.translate(-f.x, -f.y);
            canvas.drawCircle(f.x, f.y, f.rx, glowPaint);
            canvas.restore();
        }
        glowPaint.setShader(null);
    }

    private void drawMeteors(Canvas canvas) {
        // Twinkling ambient stars
        glowPaint.setShader(null);
        for (int i = 0; i < STAR_COUNT; i++) {
            Star st = stars[i];
            float tw = 0.35f + 0.65f * (0.5f + 0.5f * (float) Math.sin(elapsedSec * st.freq + st.phase));
            glowPaint.setColor(Color.WHITE);
            glowPaint.setAlpha((int) (tw * 185f));
            canvas.drawCircle(st.x, st.y, st.radius, glowPaint);
        }
        // Shooting stars
        for (int i = 0; i < METEOR_COUNT; i++) {
            Meteor m = meteors[i];
            if (!m.alive) continue;
            float t = m.age / m.maxAge;
            float fade = (t < 0.2f) ? (t / 0.2f) : (1f - (t - 0.2f) / 0.8f);
            int a = Math.max(0, Math.min(255, (int) (fade * 240f)));
            float spd = (float) Math.hypot(m.vx, m.vy);
            if (spd < 1f) continue;
            float tx = m.x - (m.vx / spd) * m.length;
            float ty = m.y - (m.vy / spd) * m.length;
            paint.setShader(new LinearGradient(tx, ty, m.x, m.y,
                (m.color & 0x00FFFFFF), (a << 24) | (m.color & 0x00FFFFFF), Shader.TileMode.CLAMP));
            paint.setStrokeWidth(2.4f * density);
            canvas.drawLine(tx, ty, m.x, m.y, paint);
            paint.setShader(null);

            glowPaint.setColor(Color.WHITE);
            glowPaint.setAlpha(a);
            canvas.drawCircle(m.x, m.y, 2.6f * density, glowPaint);
        }
    }

    private void drawMatrix(Canvas canvas) {
        float stepY = 14f * density;
        int len = MATRIX_CHARS.length();
        for (int i = 0; i < MATRIX_COLS; i++) {
            MatrixCol col = matrixCols[i];
            for (int k = 0; k < col.length; k++) {
                float cy = col.y - k * stepY;
                if (cy < -stepY || cy > viewH + stepY) continue;
                char ch = MATRIX_CHARS.charAt((col.seed + k * 13 + i * 7) % len);
                if (k == 0) {
                    textPaint.setColor(0xFFE0FFE8);
                    textPaint.setAlpha(220);
                } else {
                    float fade = 1f - ((float) k / col.length);
                    textPaint.setColor(k < 3 ? 0xFF4ADE80 : 0xFF16A34A);
                    textPaint.setAlpha((int) (fade * fade * 175f));
                }
                canvas.drawText(String.valueOf(ch), col.x, cy, textPaint);
            }
        }
    }

    private void drawRain(Canvas canvas) {
        if (lightningAlpha > 0.01f) {
            glowPaint.setColor(0xFFE0F2FE);
            glowPaint.setAlpha((int) (lightningAlpha * 255f));
            canvas.drawRect(0f, 0f, viewW, viewH, glowPaint);
        }
        paint.setShader(null);
        paint.setColor(0xFFDCEEFF);
        for (int i = 0; i < RAIN_COUNT; i++) {
            Raindrop r = raindrops[i];
            paint.setAlpha(r.alpha);
            paint.setStrokeWidth(r.width);
            canvas.drawLine(r.x, r.y, r.x - r.length * 0.16f, r.y + r.length, paint);
        }
    }

    private void drawSnow(Canvas canvas) {
        for (int i = 0; i < SNOW_COUNT; i++) {
            Snowflake f = flakes[i];
            if (f.isCrystal && crystalFlakeBmp != null) {
                float tumble = 0.55f + 0.45f * Math.abs((float) Math.cos(f.flip));
                float glint = (tumble > 0.96f) ? 1.18f : 1.0f;
                bmpPaint.setAlpha(Math.min(255, (int) (f.alpha * glint)));
                canvas.save();
                canvas.translate(f.x, f.y);
                canvas.rotate(f.rot);
                canvas.scale(tumble, 1f);
                dstRect.set(-f.radius, -f.radius, f.radius, f.radius);
                canvas.drawBitmap(crystalFlakeBmp, null, dstRect, bmpPaint);
                canvas.restore();
            } else if (f.layer == 2 && blurFlakeBmp != null) {
                bmpPaint.setAlpha(f.alpha);
                dstRect.set(f.x - f.radius, f.y - f.radius, f.x + f.radius, f.y + f.radius);
                canvas.drawBitmap(blurFlakeBmp, null, dstRect, bmpPaint);
            } else if (softFlakeBmp != null) {
                bmpPaint.setAlpha(f.alpha);
                dstRect.set(f.x - f.radius, f.y - f.radius, f.x + f.radius, f.y + f.radius);
                canvas.drawBitmap(softFlakeBmp, null, dstRect, bmpPaint);
            }
        }
    }

    private void drawSnowAccumulation(Canvas canvas) {
        if (hasDockBounds) {
            float left = dockLeft + 26f * density;
            float right = dockRight - 26f * density;
            if (right > left + 30f) {
                drawSnowDrift(canvas, dockSnow, left, right, dockTop + 2f * density, true);
            }
        }
        drawSnowDrift(canvas, groundSnow, 0f, viewW, viewH, false);
    }

    private void drawSnowDrift(Canvas canvas, float[] map, float x0, float x1, float baseY, boolean overhang) {
        float maxH = 0f;
        for (int i = 0; i < SNOW_BINS; i++) {
            if (map[i] > maxH) maxH = map[i];
        }
        if (maxH < 1.2f * density) return;

        float span = x1 - x0;
        float step = span / (SNOW_BINS - 1);
        float bottomY = overhang ? (baseY + 2.0f * density) : (baseY + 2.0f * density);

        snowPath.reset();
        snowCrestPath.reset();
        snowPath.moveTo(x0, bottomY);
        float firstY = baseY - map[0];
        snowPath.lineTo(x0, firstY);
        snowCrestPath.moveTo(x0, firstY);

        for (int i = 0; i < SNOW_BINS - 1; i++) {
            float cx = x0 + i * step;
            float cy = baseY - map[i];
            float nx = x0 + (i + 1) * step;
            float ny = baseY - map[i + 1];
            float mx = (cx + nx) * 0.5f;
            float my = (cy + ny) * 0.5f;
            snowPath.quadTo(cx, cy, mx, my);
            snowCrestPath.quadTo(cx, cy, mx, my);
        }
        float lastY = baseY - map[SNOW_BINS - 1];
        snowPath.lineTo(x1, lastY);
        snowCrestPath.lineTo(x1, lastY);
        snowPath.lineTo(x1, bottomY);
        snowPath.close();

        // 1) Soft icy underside shadow (scales smoothly with pile thickness so thin snow never looks like a hard bar)
        float alphaScale = Math.min(1f, maxH / (5f * density));
        snowShadowPath.set(snowPath);
        snowShadowPath.offset(0f, 1.8f * density);
        snowFillPaint.setShader(null);
        snowFillPaint.setColor(((int) (58f * alphaScale) << 24) | 0x88BCE6);
        canvas.drawPath(snowShadowPath, snowFillPaint);

        // 2) Main sunlit-white -> glacial-blue snow drift fill
        int aTop = (int) (242f * alphaScale);
        int aMid = (int) (228f * alphaScale);
        int aBot = (int) (198f * alphaScale);
        snowFillPaint.setShader(new LinearGradient(
            0f, baseY - maxH - 2f * density, 0f, bottomY,
            new int[]{(aTop << 24) | 0xFFFFFF, (aMid << 24) | 0xEAF6FF, (aBot << 24) | 0xCBE5FA},
            new float[]{0f, 0.58f, 1f},
            Shader.TileMode.CLAMP
        ));
        canvas.drawPath(snowPath, snowFillPaint);
        snowFillPaint.setShader(null);

        // 3) Soft bright snow crest highlight
        snowCrestPaint.setColor(((int) (215f * alphaScale) << 24) | 0xFFFFFF);
        canvas.drawPath(snowCrestPath, snowCrestPaint);

        // 4) Delicate twinkling snow-crystal glints embedded in the drift
        glowPaint.setShader(null);
        glowPaint.setColor(Color.WHITE);
        for (int i = 3; i < SNOW_BINS - 3; i += 6) {
            if (map[i] < 4.5f * density) continue;
            float tw = (float) Math.sin(elapsedSec * (2.1f + (i % 5) * 0.4f) + i * 1.7f);
            if (tw > 0.72f) {
                float sx = x0 + i * step;
                float sy = baseY - map[i] * 0.52f;
                glowPaint.setAlpha((int) ((tw - 0.72f) / 0.28f * 230f));
                canvas.drawCircle(sx, sy, 1.55f * density, glowPaint);
            }
        }
    }

    private void drawSnowPuffs(Canvas canvas) {
        if (softFlakeBmp == null) return;
        for (int i = 0; i < MAX_SNOW_PUFFS; i++) {
            SnowPuff p = snowPuffs[i];
            if (!p.alive) continue;
            float fade = 1f - (p.age / p.maxAge);
            bmpPaint.setAlpha(Math.max(0, Math.min(255, (int) (p.alpha * fade))));
            float r = p.radius * (0.75f + 0.45f * (1f - fade));
            dstRect.set(p.x - r, p.y - r, p.x + r, p.y + r);
            canvas.drawBitmap(softFlakeBmp, null, dstRect, bmpPaint);
        }
    }

    private void drawCornerFrost(Canvas canvas) {
        // Ultra-delicate corner rime frost (never clouds folders or status bar!)
        int a1 = Math.max(0, Math.min(38, (int) (frostLevel * 34f)));
        int a2 = Math.max(0, Math.min(18, (int) (frostLevel * 14f)));
        if (a1 <= 1) return;
        float r = Math.min(viewW, viewH) * 0.24f;
        int c0 = (a1 << 24) | 0xF0F9FF;
        int c1 = (a2 << 24) | 0xD6EEFF;
        int c2 = 0x00D6EEFF;
        int[] cols = {c0, c1, c2};
        float[] stops = {0f, 0.45f, 1f};

        float[][] corners = {
            {0f, 0f}, {viewW, 0f}, {0f, viewH}, {viewW, viewH}
        };
        for (int i = 0; i < 4; i++) {
            float cx = corners[i][0];
            float cy = corners[i][1];
            glowPaint.setShader(new RadialGradient(cx, cy, r, cols, stops, Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, r, glowPaint);
        }
        glowPaint.setShader(null);
    }

    private void drawPetals(Canvas canvas, Petal[] arr) {
        glowPaint.setShader(null);
        for (int i = 0; i < arr.length; i++) {
            Petal p = arr[i];
            float sx = (float) Math.cos(p.flip);
            if (Math.abs(sx) < 0.18f) sx = sx < 0 ? -0.18f : 0.18f;

            canvas.save();
            canvas.translate(p.x, p.y);
            canvas.rotate(p.rot);
            canvas.scale(p.size * sx, p.size);
            glowPaint.setColor(p.color);
            glowPaint.setAlpha(p.alpha);
            if (p.kind == 0) {
                canvas.drawPath(petalPath, glowPaint);
            } else if (p.kind == 1) {
                canvas.drawPath(maplePath, glowPaint);
            } else {
                // 5-petal Vietnamese Tet flower (Mai vàng / Đào hồng)
                for (int k = 0; k < 5; k++) {
                    canvas.save();
                    canvas.rotate(k * 72f);
                    canvas.drawOval(-0.32f, -1.0f, 0.32f, -0.12f, glowPaint);
                    canvas.restore();
                }
                glowPaint.setColor(p.kind == 2 ? 0xFFEA580C : 0xFFFEF08A);
                glowPaint.setAlpha(p.alpha);
                canvas.drawCircle(0f, 0f, 0.24f, glowPaint);
            }
            canvas.restore();
        }
    }

    private void drawFireflies(Canvas canvas) {
        for (int i = 0; i < FIREFLY_COUNT; i++) {
            Firefly ff = fireflies[i];
            float pulse = 0.25f + 0.75f * (0.5f + 0.5f * (float) Math.sin(elapsedSec * ff.pulseFreq + ff.phase));
            float r = ff.radius * (0.75f + 0.45f * pulse);
            int aOuter = (int) (pulse * 115f);
            int aCore = (int) (pulse * 245f);
            glowPaint.setShader(new RadialGradient(ff.x, ff.y, r * 2.2f,
                new int[]{(aCore << 24) | 0xFFFFFF, (aOuter << 24) | (ff.color & 0x00FFFFFF), 0x00BEF264},
                new float[]{0f, 0.38f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(ff.x, ff.y, r * 2.2f, glowPaint);
        }
        glowPaint.setShader(null);
    }

    private void drawBubbles(Canvas canvas) {
        for (int i = 0; i < BUBBLE_COUNT; i++) {
            Bubble b = bubbles[i];
            // Translucent soap fill
            glowPaint.setShader(new RadialGradient(b.x - b.radius * 0.3f, b.y - b.radius * 0.3f, b.radius * 1.1f,
                new int[]{((b.alpha / 2) << 24) | 0xFFFFFF, ((b.alpha / 5) << 24) | 0x67E8F9, ((b.alpha / 3) << 24) | 0xF472B6},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(b.x, b.y, b.radius, glowPaint);
            glowPaint.setShader(null);

            // Iridescent rim
            strokePaint.setShader(new LinearGradient(b.x - b.radius, b.y - b.radius, b.x + b.radius, b.y + b.radius,
                new int[]{(b.alpha << 24) | 0x67E8F9, (b.alpha << 24) | 0xFFFFFF, (b.alpha << 24) | 0xF472B6},
                null, Shader.TileMode.CLAMP));
            strokePaint.setStrokeWidth(1.3f * density);
            canvas.drawCircle(b.x, b.y, b.radius, strokePaint);
            strokePaint.setShader(null);

            // Crisp specular highlight
            glowPaint.setColor(Color.WHITE);
            glowPaint.setAlpha(Math.min(240, b.alpha + 55));
            canvas.drawCircle(b.x - b.radius * 0.34f, b.y - b.radius * 0.34f, b.radius * 0.19f, glowPaint);
        }
    }

    private void drawFireworks(Canvas canvas) {
        // 1) Sky-flash illumination bloom
        for (int i = 0; i < MAX_FLASHES; i++) {
            DetonationFlash fl = flashes[i];
            if (!fl.alive) continue;
            float t = fl.age / fl.maxAge;
            float fade = (1f - t) * (1f - t);
            float rad = fl.radius * (0.45f + 0.75f * t);
            int a = (int) (fade * 105f);
            glowPaint.setShader(new RadialGradient(fl.x, fl.y, rad,
                new int[]{(a << 24) | 0xFFFFFF, ((a / 2) << 24) | (fl.color & 0x00FFFFFF), fl.color & 0x00FFFFFF},
                new float[]{0f, 0.35f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(fl.x, fl.y, rad, glowPaint);
        }
        glowPaint.setShader(null);

        // 2) Ascending rockets
        paint.setShader(null);
        for (int i = 0; i < MAX_ROCKETS; i++) {
            Rocket r = rockets[i];
            if (!r.alive) continue;
            paint.setColor(0xFFFFE57F);
            paint.setAlpha(235);
            paint.setStrokeWidth(2.6f * density);
            canvas.drawLine(r.prevX, r.prevY, r.x, r.y, paint);

            glowPaint.setColor(r.color);
            glowPaint.setAlpha(135);
            canvas.drawCircle(r.x, r.y, 6.0f * density, glowPaint);

            glowPaint.setColor(Color.WHITE);
            glowPaint.setAlpha(250);
            canvas.drawCircle(r.x, r.y, 2.2f * density, glowPaint);
        }

        // 3) Explosion sparks with 3-point curved comet trails & color-shifting glow!
        for (int i = 0; i < MAX_SPARKS; i++) {
            Spark s = sparks[i];
            if (!s.alive) continue;
            float life = 1f - (s.age / s.maxAge);
            if (life <= 0f) continue;

            float alphaF = life * life;
            if (s.twinkle && life < 0.55f) {
                float flick = (float) Math.sin((elapsedSec * 44f) + i * 2.1f);
                if (flick < 0f) alphaF *= 0.20f;
            }
            int a = Math.max(0, Math.min(255, (int) (alphaF * 255f)));
            if (a < 4) continue;

            int activeCol = (life > 0.45f) ? s.color : s.nextColor;

            // Outer atmospheric glow halo
            glowPaint.setColor(activeCol);
            glowPaint.setAlpha(a / 3);
            canvas.drawCircle(s.x, s.y, s.size * (2.0f + (1f - life) * 0.7f), glowPaint);

            // 2-segment curved fading trail (p2 -> p1 -> cur)
            paint.setColor(activeCol);
            paint.setAlpha(a / 2);
            paint.setStrokeWidth(s.size * 0.50f);
            canvas.drawLine(s.p2x, s.p2y, s.p1x, s.p1y, paint);

            paint.setAlpha(a);
            paint.setStrokeWidth(s.size * (0.72f + 0.35f * life));
            canvas.drawLine(s.p1x, s.p1y, s.x, s.y, paint);

            // White-hot incandescent core
            if (life > 0.30f) {
                glowPaint.setColor(Color.WHITE);
                glowPaint.setAlpha((int) (a * 0.90f));
                canvas.drawCircle(s.x, s.y, s.size * 0.52f, glowPaint);
            }
        }
    }

    private void drawTouch(Canvas canvas) {
        // Expanding water/light ripples
        strokePaint.setShader(null);
        for (int i = 0; i < MAX_RIPPLES; i++) {
            TouchRipple r = ripples[i];
            if (!r.alive) continue;
            float life = 1f - (r.age / r.maxAge);
            int a = (int) (life * life * 180f);
            strokePaint.setColor(r.color);
            strokePaint.setAlpha(a);
            strokePaint.setStrokeWidth((1.2f + 2.0f * life) * density);
            canvas.drawCircle(r.x, r.y, r.radius, strokePaint);
        }
        // Star-dust trail
        glowPaint.setShader(null);
        for (int i = 0; i < MAX_TOUCH_PTS; i++) {
            TouchSpark s = touchSparks[i];
            if (!s.alive) continue;
            float life = 1f - (s.age / s.maxAge);
            int a = (int) (life * life * 240f);
            glowPaint.setColor(s.color);
            glowPaint.setAlpha(a / 2);
            canvas.drawCircle(s.x, s.y, s.size * 1.9f, glowPaint);
            glowPaint.setColor(Color.WHITE);
            glowPaint.setAlpha(a);
            canvas.drawCircle(s.x, s.y, s.size * 0.65f, glowPaint);
        }
    }
}
