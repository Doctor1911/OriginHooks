package com.originhooks.app.xposed.handlers

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi

/**
 * 1-pass GPU AGSL RuntimeShaders for Lockscreen Liquid Theme (API 33+ / OriginOS 5, 6, 7).
 *
 * Both shaders accept `uViewOrigin` (the target View's screen-space top-left offset) so
 * `KeyguardWallpaperContainer`, `TemplateWallpaperView`, and `StaticWallpaperDOFView` deform
 * with 0px phase mismatch while keeping the Depth-of-Field clock crisp in between.
 *
 * Uses explicit `uZ0..uZ3` / `uD0..uD3` / `uR0..uR3` uniforms instead of uniform arrays to
 * guarantee zero per-frame array allocations and 100% driver compatibility across Adreno/Mali.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
class LockscreenLiquidShader {

    private var squishyShader: RuntimeShader? = null
    private var waterShader: RuntimeShader? = null

    private fun getOrCreateSquishy(): RuntimeShader {
        squishyShader?.let { return it }
        return RuntimeShader(SQUISHY_AGSL).also { squishyShader = it }
    }

    private fun getOrCreateWater(): RuntimeShader {
        waterShader?.let { return it }
        return RuntimeShader(WATER_AGSL).also { waterShader = it }
    }

    /**
     * Builds a RenderEffect for the current frame and target View bounds.
     *
     * @param viewWidth target view width in px
     * @param viewHeight target view height in px
     * @param viewOriginX target view left on screen in px
     * @param viewOriginY target view top on screen in px
     * @param clampEdges true for opaque background views, false for transparent DOF cutout views
     */
    fun buildRenderEffect(
        physics: LockscreenLiquidPhysics,
        mode: String,
        viewWidth: Float,
        viewHeight: Float,
        viewOriginX: Float,
        viewOriginY: Float,
        clampEdges: Boolean,
    ): RenderEffect? {
        if (viewWidth < 2f || viewHeight < 2f) return null
        return if (mode == LockscreenLiquidConfig.MODE_WATER) {
            buildWaterEffect(physics, viewWidth, viewHeight, viewOriginX, viewOriginY, clampEdges)
        } else {
            buildSquishyEffect(physics, viewWidth, viewHeight, viewOriginX, viewOriginY, clampEdges)
        }
    }

    private fun buildSquishyEffect(
        physics: LockscreenLiquidPhysics,
        viewWidth: Float,
        viewHeight: Float,
        viewOriginX: Float,
        viewOriginY: Float,
        clampEdges: Boolean,
    ): RenderEffect? {
        val shader = runCatching { getOrCreateSquishy() }.getOrNull() ?: return null
        shader.setFloatUniform("uViewSize", viewWidth, viewHeight)
        shader.setFloatUniform("uViewOrigin", viewOriginX, viewOriginY)
        shader.setFloatUniform("uClampEdge", if (clampEdges) 1f else 0f)

        val count = physics.activeZoneCount()
        for (i in 0 until LockscreenLiquidConfig.MAX_ZONES) {
            val zName = ZONE_UNIFORMS[i]
            val dName = DISP_UNIFORMS[i]
            if (i < count) {
                val z = physics.zoneAt(i)
                shader.setFloatUniform(zName, z.cx, z.cy, z.rx.coerceAtLeast(16f), z.ry.coerceAtLeast(16f))
                shader.setFloatUniform(dName, z.dx, z.dy, z.sq, 1f)
            } else {
                shader.setFloatUniform(zName, 0f, 0f, 100f, 100f)
                shader.setFloatUniform(dName, 0f, 0f, 0f, 0f)
            }
        }
        return RenderEffect.createRuntimeShaderEffect(shader, "contents")
    }

    private fun buildWaterEffect(
        physics: LockscreenLiquidPhysics,
        viewWidth: Float,
        viewHeight: Float,
        viewOriginX: Float,
        viewOriginY: Float,
        clampEdges: Boolean,
    ): RenderEffect? {
        val shader = runCatching { getOrCreateWater() }.getOrNull() ?: return null
        shader.setFloatUniform("uViewSize", viewWidth, viewHeight)
        shader.setFloatUniform("uViewOrigin", viewOriginX, viewOriginY)
        shader.setFloatUniform("uClampEdge", if (clampEdges) 1f else 0f)
        shader.setFloatUniform(
            "uWaveParams",
            physics.waterWavelengthPx,
            physics.waterSpeedPx,
            physics.waterDecay,
            physics.waterRefractPx,
        )
        shader.setFloatUniform("uMaskMode", if (physics.isZonesMode()) 1f else 0f)

        val zCount = physics.activeZoneCount()
        for (i in 0 until LockscreenLiquidConfig.MAX_ZONES) {
            val zName = ZONE_UNIFORMS[i]
            if (i < zCount && physics.isZonesMode()) {
                val z = physics.zoneAt(i)
                shader.setFloatUniform(zName, z.cx, z.cy, z.rx.coerceAtLeast(16f), z.ry.coerceAtLeast(16f))
            } else {
                shader.setFloatUniform(zName, 0f, 0f, 0f, 0f)
            }
            val r = physics.rippleAt(i)
            shader.setFloatUniform(RIPPLE_UNIFORMS[i], r.cx, r.cy, r.ageSec, r.amp)
        }
        return RenderEffect.createRuntimeShaderEffect(shader, "contents")
    }

    fun release() {
        squishyShader = null
        waterShader = null
    }

    companion object {
        private val ZONE_UNIFORMS = arrayOf("uZ0", "uZ1", "uZ2", "uZ3")
        private val DISP_UNIFORMS = arrayOf("uD0", "uD1", "uD2", "uD3")
        private val RIPPLE_UNIFORMS = arrayOf("uR0", "uR1", "uR2", "uR3")

        private const val SQUISHY_AGSL = """
            uniform shader contents;
            uniform float2 uViewSize;
            uniform float2 uViewOrigin;
            uniform float uClampEdge;
            uniform float4 uZ0;
            uniform float4 uZ1;
            uniform float4 uZ2;
            uniform float4 uZ3;
            uniform float4 uD0;
            uniform float4 uD1;
            uniform float4 uD2;
            uniform float4 uD3;

            float3 evalZone(float2 screenPos, float4 zone, float4 disp) {
                if (disp.w < 0.5) {
                    return float3(0.0);
                }
                float2 r = max(zone.zw, float2(16.0));
                float2 p = (screenPos - zone.xy) / r;
                float dist2 = dot(p, p);
                // Smooth C2-continuous compact bell kernel (radius = 1.55x zone radius)
                float t = clamp(1.0 - dist2 * 0.416, 0.0, 1.0);
                if (t <= 0.0) {
                    return float3(0.0);
                }
                float w = t * t * t;
                float2 d = disp.xy;
                float dLen = length(d);

                // Base elastic translation
                float2 offset = -d * w;

                // Volume-preserving squash & stretch along motion axis
                if (dLen > 0.25) {
                    float2 dir = d / dLen;
                    float2 perp = float2(-dir.y, dir.x);
                    float minR = min(r.x, r.y);
                    float stretch = clamp(dLen / minR, 0.0, 0.72);
                    float proj = dot(p, dir);
                    float side = dot(p, perp);
                    float2 ss = (-dir * (proj * stretch * 0.24) + perp * (side * stretch * 0.16)) * r * w;
                    offset += ss;
                }

                // Radial poke/press bulge (sq < 0 compresses, sq > 0 rebounds outward)
                float sq = disp.z;
                if (abs(sq) > 0.001) {
                    offset += p * r * (-sq * 0.30 * w);
                }

                // Subtle 3D soft-body lighting cue proportional to deformation slope
                float sheen = (dot(p, d) / max(r.x + r.y, 32.0) * 0.22 + sq * 0.09) * w;
                return float3(offset.x, offset.y, sheen);
            }

            half4 main(float2 fragCoord) {
                float2 screenPos = fragCoord + uViewOrigin;
                float3 acc = float3(0.0);
                acc += evalZone(screenPos, uZ0, uD0);
                acc += evalZone(screenPos, uZ1, uD1);
                acc += evalZone(screenPos, uZ2, uD2);
                acc += evalZone(screenPos, uZ3, uD3);

                float2 sampleCoord = fragCoord + acc.xy;
                if (uClampEdge > 0.5) {
                    sampleCoord = clamp(sampleCoord, float2(0.5), uViewSize - float2(0.5));
                }
                half4 col = contents.eval(sampleCoord);
                // Keep premultiplied alpha valid for transparent DOF foreground cutouts
                float light = clamp(acc.z, -0.06, 0.075);
                col.rgb = clamp(col.rgb + half3(light) * col.a, half3(0.0), half3(col.a));
                return col;
            }
        """

        private const val WATER_AGSL = """
            uniform shader contents;
            uniform float2 uViewSize;
            uniform float2 uViewOrigin;
            uniform float uClampEdge;
            uniform float4 uWaveParams; // x=wavelengthPx, y=speedPx, z=decay, w=refractPx
            uniform float uMaskMode;    // 0=full, 1=zones mask
            uniform float4 uZ0;
            uniform float4 uZ1;
            uniform float4 uZ2;
            uniform float4 uZ3;
            uniform float4 uR0; // x=cx, y=cy, z=ageSec, w=amp
            uniform float4 uR1;
            uniform float4 uR2;
            uniform float4 uR3;

            float zoneMask(float2 screenPos, float4 zone) {
                if (zone.z <= 1.0 || zone.w <= 1.0) {
                    return 0.0;
                }
                float2 p = (screenPos - zone.xy) / max(zone.zw, float2(16.0));
                float t = clamp(1.0 - dot(p, p) * 0.42, 0.0, 1.0);
                return t * t;
            }

            float3 evalRipple(float2 screenPos, float4 rip) {
                if (rip.w <= 0.002) {
                    return float3(0.0);
                }
                float2 delta = screenPos - rip.xy;
                float dist = length(delta);
                float wavelength = max(uWaveParams.x, 32.0);
                float front = rip.z * uWaveParams.y;
                float ringDist = dist - front;
                float bandWidth = wavelength * (1.15 + rip.z * 0.85);
                float env = exp(-(ringDist * ringDist) / max(2.0 * bandWidth * bandWidth, 1.0));
                env *= exp(-rip.z * uWaveParams.z) * exp(-dist / (wavelength * 9.0));
                if (env <= 0.002) {
                    return float3(0.0);
                }
                float phase = ringDist * (6.2831853 / wavelength);
                float slope = cos(phase) * env * rip.w;
                float2 dir = delta / max(dist, 1.0);
                float2 offset = dir * (slope * uWaveParams.w);
                float spec = slope * (dir.x * 0.65 - dir.y * 0.75);
                return float3(offset.x, offset.y, spec);
            }

            half4 main(float2 fragCoord) {
                float2 screenPos = fragCoord + uViewOrigin;
                float mask = 1.0;
                if (uMaskMode > 0.5) {
                    mask = max(
                        max(zoneMask(screenPos, uZ0), zoneMask(screenPos, uZ1)),
                        max(zoneMask(screenPos, uZ2), zoneMask(screenPos, uZ3))
                    );
                    if (mask <= 0.002) {
                        return contents.eval(fragCoord);
                    }
                }

                float3 acc = float3(0.0);
                acc += evalRipple(screenPos, uR0);
                acc += evalRipple(screenPos, uR1);
                acc += evalRipple(screenPos, uR2);
                acc += evalRipple(screenPos, uR3);
                acc *= mask;

                float2 sampleCoord = fragCoord + acc.xy;
                if (uClampEdge > 0.5) {
                    sampleCoord = clamp(sampleCoord, float2(0.5), uViewSize - float2(0.5));
                }
                half4 col = contents.eval(sampleCoord);
                float spec = clamp(acc.z * 0.14, -0.05, 0.12);
                col.rgb = clamp(col.rgb + half3(spec) * col.a, half3(0.0), half3(col.a));
                return col;
            }
        """
    }
}
