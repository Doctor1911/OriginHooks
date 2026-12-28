package com.originhooks.app.xposed.handlers.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.net.Uri
import android.view.MotionEvent
import android.view.View
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.PathParser
import kotlin.math.min

/**
 * Pixel Launcher-style bottom search pill view with Google Search, Voice Search,
 * Google Lens, and Google AI Mode quick buttons + optional Monet/custom tint.
 *
 * Ported from OriginCeiler (@unvoid).
 */
internal class PixelSearchPillView(
    context: Context,
    private val tintProvider: () -> Int,
) : View(context) {

    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bounds = RectF()
    private val pathMatrix = Matrix()
    private val transformedPath = Path()
    private var glyphColor: Int = Color.WHITE
    private var lastW: Float = 0f
    private var lastH: Float = 0f

    private val googlePath: Path? = runCatching { PathParser.createPathFromPathData(PATH_GOOGLE) }.getOrNull()
    private val micPath: Path? = runCatching { PathParser.createPathFromPathData(PATH_MIC) }.getOrNull()
    private val lensPath: Path? = runCatching { PathParser.createPathFromPathData(PATH_LENS) }.getOrNull()
    private val aiPath: Path? = runCatching { PathParser.createPathFromPathData(PATH_AI) }.getOrNull()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        lastW = w
        lastH = h
        val halfH = h / 2f

        val tint = tintProvider().takeIf { it != 0 }
        glyphColor = if (tint != null) ColorUtils.blendARGB(Color.WHITE, tint, 0.26f) else Color.WHITE

        // Outer pill frame
        val outerBase = Color.rgb(68, 67, 70)
        paint.style = Paint.Style.FILL
        paint.color = if (tint != null) ColorUtils.blendARGB(outerBase, tint, 0.16f) else outerBase
        canvas.drawRoundRect(0f, 0f, w, h, halfH, halfH, paint)

        // Inner search field
        val pad = density * 8f
        bounds.set(pad, pad, w - h - pad, h - pad)
        val innerBase = Color.rgb(35, 34, 37)
        paint.color = if (tint != null) ColorUtils.blendARGB(innerBase, tint, 0.16f) else innerBase
        canvas.drawRoundRect(bounds, bounds.height() / 2f, bounds.height() / 2f, paint)

        // Right circular AI Mode button
        val aiPad = density * 5f
        bounds.set(w - h + aiPad, aiPad, w - aiPad, h - aiPad)
        canvas.drawOval(bounds, paint)

        // Vector icons
        drawGoogleMark(canvas, density * 28f, halfH)
        drawMicrophone(canvas, w - 2.38f * h, halfH)
        drawLens(canvas, w - 1.43f * h - density * 5f, halfH)
        drawAiMode(canvas, w - halfH, halfH)
    }

    private fun drawGoogleMark(canvas: Canvas, x: Float, y: Float) {
        val r = density * 14f
        bounds.set(x - r, y - r, x + r, y + r)
        drawVector(canvas, googlePath, bounds, 24f, glyphColor)
    }

    private fun drawMicrophone(canvas: Canvas, x: Float, y: Float) {
        val rx = density * 14f
        val ry = density * 18f
        bounds.set(x - rx, y - ry, x + rx, y + ry)
        drawVector(canvas, micPath, bounds, 24f, glyphColor)
    }

    private fun drawLens(canvas: Canvas, x: Float, y: Float) {
        val r = density * 16f
        bounds.set(x - r, y - r, x + r, y + r)
        drawVector(canvas, lensPath, bounds, 192f, glyphColor)
        paint.color = glyphColor
        paint.style = Paint.Style.FILL
        canvas.drawCircle(x, y + density, density * 4.2f, paint)
    }

    private fun drawAiMode(canvas: Canvas, x: Float, y: Float) {
        val r = density * 13f
        bounds.set(x - r, y - r, x + r, y + r)
        drawVector(canvas, aiPath, bounds, 24f, glyphColor)
    }

    private fun drawVector(canvas: Canvas, source: Path?, target: RectF, viewport: Float, color: Int) {
        if (source == null) return
        val scale = min(target.width(), target.height()) / viewport
        pathMatrix.reset()
        pathMatrix.setScale(scale, scale)
        val half = (viewport * scale) / 2f
        pathMatrix.postTranslate(target.centerX() - half, target.centerY() - half)
        transformedPath.rewind()
        source.transform(pathMatrix, transformedPath)
        paint.color = color
        paint.style = Paint.Style.FILL
        canvas.drawPath(transformedPath, paint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action != MotionEvent.ACTION_UP) return true
        val w = if (lastW > 0f) lastW else width.toFloat()
        val h = if (lastH > 0f) lastH else height.toFloat()
        if (w <= 0f || h <= 0f) return true
        if (event.x < 0f || event.x > w || event.y < 0f || event.y > h) return true

        val micX = w - 2.38f * h
        val lensX = w - 1.43f * h - density * 5f
        val aiLeft = w - h
        val micLeft = micX - 0.5f * h
        val micLensMid = (micX + lensX) * 0.5f

        when {
            event.x >= aiLeft -> openAiMode()
            event.x >= micLensMid -> openLens()
            event.x >= micLeft -> openVoiceSearch()
            else -> openSearch()
        }
        performClick()
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun openSearch() {
        launchFirst(
            Intent(Intent.ACTION_WEB_SEARCH).setPackage(GOOGLE_APP),
            Intent(Intent.ACTION_VIEW, Uri.parse("googlequicksearchbox://search")),
            Intent(Intent.ACTION_MAIN).setComponent(
                ComponentName(GOOGLE_APP, "com.google.android.apps.gsa.searchnow.SearchNowActivity"),
            ),
            Intent(Intent.ACTION_WEB_SEARCH),
        )
    }

    private fun openVoiceSearch() {
        launchFirst(
            Intent(Intent.ACTION_MAIN).setComponent(
                ComponentName(GOOGLE_APP, "com.google.android.googlequicksearchbox.VoiceSearchActivity"),
            ),
            Intent(Intent.ACTION_VIEW, Uri.parse("googlequicksearchbox://voice-search")),
            Intent(Intent.ACTION_VIEW, Uri.parse("googleapp://voice-search")),
            Intent("android.speech.action.VOICE_SEARCH_HANDS_FREE").setPackage(GOOGLE_APP),
        )
    }

    private fun openLens() {
        launchFirst(
            Intent(Intent.ACTION_MAIN).setComponent(
                ComponentName("com.google.ar.lens", "com.google.vr.apps.ornament.app.lens.LensLauncherActivity"),
            ),
            Intent(Intent.ACTION_VIEW, Uri.parse("googleapp://lens")).setPackage(GOOGLE_APP),
            Intent(Intent.ACTION_VIEW, Uri.parse("google://lens")),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://lens.google/trylens")),
        )
    }

    private fun openAiMode() {
        val aiDeeplink = Intent(Intent.ACTION_VIEW, Uri.parse("googlequicksearchbox://aimode")).apply {
            component = ComponentName(
                GOOGLE_APP,
                "com.google.android.apps.search.googleapp.homescreen.deeplinks.HomescreenDeeplink",
            )
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
        val udm50 = Intent(Intent.ACTION_VIEW, Uri.parse("googlequicksearchbox://search?udm=50")).apply {
            component = ComponentName(
                GOOGLE_APP,
                "com.google.android.apps.search.googleapp.homescreen.deeplinks.HomescreenDeeplink",
            )
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
        launchFirst(aiDeeplink, udm50, Intent(Intent.ACTION_WEB_SEARCH).setPackage(GOOGLE_APP))
    }

    private fun launchFirst(vararg intents: Intent) {
        for (intent in intents) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val ok = runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (ok) return
        }
    }

    companion object {
        private const val GOOGLE_APP = "com.google.android.googlequicksearchbox"
        private const val PATH_GOOGLE =
            "M21.35 11.1H12.18v2.98h5.28c-.49 2.08-2.26 3.63-5.28 3.63-3.22 0-5.83-2.6-5.83-5.81s2.61-5.81 5.83-5.81c1.45 0 2.76.53 3.76 1.41l2.05-2.05C17.73 3.28 15.12 2.29 12.18 2.29 6.89 2.29 2.6 6.58 2.6 11.87s4.29 9.58 9.58 9.58c5.53 0 9.17-3.89 9.17-9.37 0-.63-.07-1.24-.18-1.8z"
        private const val PATH_MIC =
            "M12 14c1.66 0 3-1.34 3-3V5c0-1.66-1.34-3-3-3S9 3.34 9 5v6c0 1.66 1.34 3 3 3zm5.3-3c0 3-2.54 5.1-5.3 5.1S6.7 14 6.7 11H5c0 3.42 2.72 6.23 6 6.72V21h2v-3.28c3.28-.48 6-3.3 6-6.72h-1.7z"
        private const val PATH_LENS =
            "M112,24l-32,0L68,40H56.8C38.69,40,24,54.69,24,72.8V92h16V74c0-9.71,7.2-18,16-18h80L112,24z M24,135.2c0,18.11,14.69,32.8,32.8,32.8H96v-16l-40.1-0.1c-8.8,0-15.9-8.19-15.9-17.9v-18H24V135.2z M168,72.8c0-18.11-14.69-32.8-32.8-32.8H116l20,16c8.8,0,16,8.29,16,18v30h16V72.8z"
        private const val PATH_AI =
            "M15.65 11.58c.18-.5.27-1.03.31-1.58h-2c-.1 1.03-.51 1.93-1.27 2.69-.88.87-1.94 1.31-3.19 1.31C7.03 14 5 12.07 5 9.5 5 7.03 6.93 5 9.5 5c.46 0 .89.08 1.3.2l1.56-1.56C11.5 3.22 10.55 3 9.5 3 5.85 3 3 5.85 3 9.5S5.85 16 9.5 16c.56 0 2.26-.06 3.8-1.3l6.3 6.3 1.4-1.4-6.3-6.3c.4-.5.72-1.08.95-1.72z M17.5 12c0-3.04 2.46-5.5 5.5-5.5-3.04 0-5.5-2.46-5.5-5.5 0 3.04-2.46 5.5-5.5 5.5 3.04 0 5.5 2.46 5.5 5.5z"
    }
}
