package com.koto.companion.ui.glass

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-JVM testable Signed Distance Field (SDF) and liquid morphing mathematics.
 * Used both for conceptual parity with our AGSL fragment shaders and for smooth
 * capsule/circle morphing, navigation pill droplet stretching, and smooth union blending.
 */
object LiquidGlassMorphEngine {

    /**
     * Signed distance from point (px, py) to a rounded rectangle centered at origin
     * with half-extents (bx, by) and corner radius r.
     * Negative values are inside the shape; positive values are outside; 0 is on the boundary.
     */
    fun sdRoundedBox(px: Float, py: Float, bx: Float, by: Float, r: Float): Float {
        val cr = r.coerceIn(0f, min(bx, by).coerceAtLeast(0f))
        val qx = abs(px) - bx + cr
        val qy = abs(py) - by + cr
        val outside = hypot(max(qx, 0f), max(qy, 0f))
        val inside = min(max(qx, qy), 0f)
        return outside + inside - cr
    }

    /**
     * Signed distance from point (px, py) to a circle of radius r centered at origin.
     */
    fun sdCircle(px: Float, py: Float, r: Float): Float = hypot(px, py) - r.coerceAtLeast(0f)

    /**
     * Polynomial smooth minimum (Inigo Quilez formula) combining two SDFs into a liquid union.
     * Larger k produces a wider fluid bridge between adjacent glass elements.
     */
    fun smoothUnion(d1: Float, d2: Float, k: Float): Float {
        if (k <= 0.0001f) return min(d1, d2)
        val h = (0.5f + 0.5f * (d2 - d1) / k).coerceIn(0f, 1f)
        return d2 * (1f - h) + d1 * h - k * h * (1f - h)
    }

    /**
     * Morph factor [0..1] interpolating corner radius between a circle (halfMinDim)
     * and a rounded rectangle (rectCornerRadius).
     */
    fun cornerRadiusMorph(
        halfMinDim: Float,
        rectCornerRadius: Float,
        morphToCircle: Float
    ): Float {
        val t = morphToCircle.coerceIn(0f, 1f)
        return rectCornerRadius * (1f - t) + halfMinDim.coerceAtLeast(0f) * t
    }

    /**
     * Computes dynamic horizontal liquid stretch for the active navigation indicator pill
     * based on normalized travel progress/velocity between two tabs.
     * Returns a multiplier >= 1.0f (peaks mid-transition, settles cleanly to 1.0f).
     */
    fun pillStretchFactor(travelDeltaNormalized: Float, maxStretch: Float = 0.28f): Float {
        val d = abs(travelDeltaNormalized).coerceIn(0f, 1f)
        // Smooth bell curve: peaks at mid-flight, zero at rest
        val wave = 4f * d * (1f - d)
        return 1f + wave * maxStretch.coerceIn(0f, 0.6f)
    }

    /**
     * Computes subtle vertical compression coupled to horizontal droplet stretch
     * (approximate area conservation like a real liquid bead).
     */
    fun pillSquashScaleY(stretchFactorX: Float): Float {
        val sx = stretchFactorX.coerceAtLeast(1f)
        return (1f / (1f + (sx - 1f) * 0.42f)).coerceIn(0.82f, 1f)
    }

    /**
     * Normalized edge refraction factor [0..1]: 0 in the transparent center,
     * ramping smoothly toward 1.0 near the rounded boundary of the glass lens.
     */
    fun edgeRefractionWeight(signedDistance: Float, thicknessPx: Float): Float {
        if (thicknessPx <= 0.001f || signedDistance > 0f) return 0f
        val depth = (-signedDistance / thicknessPx).coerceIn(0f, 1f)
        // Smooth cubic falloff: strong optical bend near border, clear flat center
        val rim = 1f - depth
        return rim * rim * (3f - 2f * rim)
    }
}
