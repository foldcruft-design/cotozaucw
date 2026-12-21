package com.koto.companion.ui.glass

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import java.util.concurrent.ConcurrentHashMap

/**
 * AGSL (Android Graphics Shading Language) optical shaders for Koto Liquid Glass.
 *
 * Uses analytical Signed Distance Fields (SDF) for rounded rectangles and capsules to compute:
 * - Surface normals and Snell-inspired edge lens refraction from the live in-app backdrop shader
 * - Clearer transparent center transitioning into optically distorted thicker edges
 * - Subtle chromatic dispersion (R/G/B wavelength-offset backdrop sampling)
 * - Inner thickness shadow and Fresnel edge specular rim
 * - Touch/drag-driven dynamic specular highlight
 * - Smooth-union liquid morphing between adjacent capsules/circles
 *
 * Compiled once and cached in [LiquidGlassShaderCache] — never recompiled per frame.
 */
object LiquidGlassShader {

    /**
     * Core optical refraction shader applied via RenderEffect.createRuntimeShaderEffect(shader, "content")
     * on API 33+ (Android 13+). Samples ONLY the app's own backdrop RenderNode/GraphicsLayer.
     */
    const val REFRACTION_AGSL = """
        uniform shader content;
        uniform float2 uSize;
        uniform float uCornerRadius;
        uniform float uThickness;
        uniform float uRefraction;
        uniform float uDispersion;
        uniform float uSaturation;
        uniform float uOpacity;
        uniform float uSpecular;
        uniform float uInnerShadow;
        uniform float uEdgeHighlight;
        uniform float uIsDark;
        uniform float2 uTouch;
        uniform float uTouchStrength;
        uniform half4 uTint;

        float sdRoundedBox(float2 p, float2 b, float r) {
            float cr = clamp(r, 0.0, min(b.x, b.y));
            float2 q = abs(p) - b + float2(cr);
            return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - cr;
        }

        float2 sdfNormal(float2 p, float2 b, float r) {
            float eps = 1.5;
            float dx = sdRoundedBox(p + float2(eps, 0.0), b, r) - sdRoundedBox(p - float2(eps, 0.0), b, r);
            float dy = sdRoundedBox(p + float2(0.0, eps), b, r) - sdRoundedBox(p - float2(0.0, eps), b, r);
            float len = max(length(float2(dx, dy)), 0.0001);
            return float2(dx, dy) / len;
        }

        half3 adjustSaturation(half3 col, float sat) {
            half luma = dot(col, half3(0.2126, 0.7152, 0.0722));
            return clamp(mix(half3(luma), col, half(sat)), half3(0.0), half3(1.0));
        }

        half4 main(float2 fragCoord) {
            float2 safeSize = max(uSize, float2(1.0));
            float2 halfSize = safeSize * 0.5;
            float2 p = fragCoord - halfSize;
            float d = sdRoundedBox(p, halfSize, uCornerRadius);

            // Smooth anti-aliased shape mask
            float mask = 1.0 - smoothstep(-1.0, 1.0, d);
            if (mask <= 0.001) {
                return half4(0.0);
            }

            float thick = max(uThickness, 1.0);
            float depth = clamp(-d / thick, 0.0, 1.0);
            // Center stays clearer; edges bend background strongly (convex liquid lens)
            float edgeWeight = (1.0 - depth);
            edgeWeight = edgeWeight * edgeWeight * (3.0 - 2.0 * edgeWeight);

            float2 n = sdfNormal(p, halfSize, uCornerRadius);
            float2 refractShift = -n * (edgeWeight * thick * 0.92 * uRefraction);
            float2 dispShift = -n * (edgeWeight * thick * 0.14 * uDispersion);

            float2 maxCoord = max(safeSize - float2(1.0), float2(0.0));
            float2 uvR = clamp(fragCoord + refractShift + dispShift, float2(0.0), maxCoord);
            float2 uvG = clamp(fragCoord + refractShift, float2(0.0), maxCoord);
            float2 uvB = clamp(fragCoord + refractShift - dispShift, float2(0.0), maxCoord);

            half4 sG = content.eval(uvG);
            half3 refracted;
            if (uDispersion > 0.005) {
                half rC = content.eval(uvR).r;
                half bC = content.eval(uvB).b;
                refracted = half3(rC, sG.g, bC);
            } else {
                refracted = sG.rgb;
            }

            refracted = adjustSaturation(refracted, uSaturation);

            // Adaptive optical tint (monochrome crystal/graphite balanced with material tint)
            half3 baseGlass = mix(half3(0.95, 0.96, 0.98), half3(0.09, 0.10, 0.12), half(uIsDark));
            half3 tinted = mix(refracted, baseGlass, half(clamp(uOpacity * (0.42 + 0.30 * (1.0 - edgeWeight)), 0.0, 0.94)));
            tinted = mix(tinted, uTint.rgb, half(uTint.a * 0.65));

            // Thickness inner shadow along lower/inner bevel
            float shadowBand = smoothstep(0.0, 1.0, edgeWeight) * (0.35 + 0.65 * clamp(n.y * 0.5 + 0.5, 0.0, 1.0));
            tinted *= half(1.0 - shadowBand * uInnerShadow * 0.55);

            // Directional Fresnel rim + top-left optical reflection
            float rimLine = 1.0 - smoothstep(0.0, 2.2, abs(d + 1.0));
            float lightDot = clamp(dot(n, normalize(float2(-0.55, -0.83))), 0.0, 1.0);
            float bounceDot = clamp(dot(n, normalize(float2(0.55, 0.83))), 0.0, 1.0);
            float rimLight = rimLine * (0.28 + 0.72 * lightDot + 0.25 * bounceDot) * uEdgeHighlight;

            // Touch/drag-driven caustic specular sheen
            float2 touchPos = uTouch * safeSize;
            float touchDist = length(fragCoord - touchPos) / max(length(safeSize) * 0.45, 1.0);
            float touchSpot = exp(-touchDist * touchDist * 4.5) * uTouchStrength * uSpecular;

            // Subtle upper meniscus sheen
            float topSheen = smoothstep(0.45, 0.0, fragCoord.y / safeSize.y) * 0.14 * uSpecular;

            float specAdd = rimLight * (uIsDark > 0.5 ? 0.38 : 0.72) + topSheen * (uIsDark > 0.5 ? 0.55 : 0.95) + touchSpot * 0.22;
            half3 finalRgb = clamp(tinted + half3(specAdd), half3(0.0), half3(1.0));

            half alpha = half(mask * clamp(uOpacity + rimLine * 0.18 + edgeWeight * 0.10, 0.0, 1.0));
            return half4(finalRgb * alpha, alpha);
        }
    """

    /**
     * Smooth-union liquid morph shader for fused glass capsules & droplet navigation pills.
     */
    const val MORPH_UNION_AGSL = """
        uniform float2 uSize;
        uniform float4 uShapeA; // centerX, centerY, halfW, halfH
        uniform float uRadiusA;
        uniform float4 uShapeB; // centerX, centerY, halfW, halfH
        uniform float uRadiusB;
        uniform float uSmoothK;
        uniform float uIsDark;
        uniform float uSpecular;
        uniform half4 uTint;

        float sdRoundBox(float2 p, float2 b, float r) {
            float cr = clamp(r, 0.0, min(b.x, b.y));
            float2 q = abs(p) - b + float2(cr);
            return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - cr;
        }

        float smin(float a, float b, float k) {
            float kk = max(k, 0.0001);
            float h = clamp(0.5 + 0.5 * (b - a) / kk, 0.0, 1.0);
            return mix(b, a, h) - kk * h * (1.0 - h);
        }

        half4 main(float2 fragCoord) {
            float dA = sdRoundBox(fragCoord - uShapeA.xy, uShapeA.zw, uRadiusA);
            float dB = sdRoundBox(fragCoord - uShapeB.xy, uShapeB.zw, uRadiusB);
            float d = smin(dA, dB, uSmoothK);

            float mask = 1.0 - smoothstep(-1.0, 1.0, d);
            if (mask <= 0.001) return half4(0.0);

            float rim = 1.0 - smoothstep(0.0, 1.8, abs(d + 0.9));
            float topGrad = smoothstep(uSize.y, 0.0, fragCoord.y);
            half3 base = uTint.rgb;
            float sheen = topGrad * 0.16 * uSpecular + rim * (uIsDark > 0.5 ? 0.32 : 0.65) * uSpecular;
            half3 rgb = clamp(base + half3(sheen), half3(0.0), half3(1.0));
            half alpha = half(mask * clamp(uTint.a + rim * 0.18, 0.0, 1.0));
            return half4(rgb * alpha, alpha);
        }
    """
}

/**
 * Thread-safe shader cache ensuring RuntimeShaders are compiled once and reused across frames.
 */
object LiquidGlassShaderCache {
    private val cache = ConcurrentHashMap<String, RuntimeShader>()

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun obtainRefractionShader(key: String = "refraction"): RuntimeShader =
        cache.getOrPut(key) { RuntimeShader(LiquidGlassShader.REFRACTION_AGSL) }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun obtainMorphUnionShader(key: String = "morph_union"): RuntimeShader =
        cache.getOrPut(key) { RuntimeShader(LiquidGlassShader.MORPH_UNION_AGSL) }

    fun clear() {
        cache.clear()
    }
}
