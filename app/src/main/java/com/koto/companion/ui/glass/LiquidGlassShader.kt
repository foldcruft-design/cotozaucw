package com.koto.companion.ui.glass

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Next-generation AGSL optical shaders for Koto Liquid Glass.
 *
 * Models a physical convex curved glass lens over the app's live backdrop shader:
 * - Analytical SDF rounded-rectangle / capsule distance field & surface normal
 * - Spherical convex dome thickness profile: crystal-clear center, strong edge refraction
 * - True multi-channel RGB chromatic aberration (separate red/green/blue Snell shifts)
 * - Optional prism spectral rainbow grazing highlights (toggleable)
 * - Volumetric inner thickness shadow, Fresnel rim light, and touch caustic specular
 * - Smooth-union liquid morphing shader for fused capsules
 *
 * Each optical element instance receives its OWN cached [RuntimeShader] keyed by
 * instance ID and released on disposal — preventing uniform collisions across
 * concurrently rendered controls while compiling shader bytecode cleanly.
 */
object LiquidGlassShader {

    /**
     * Core optical convex-lens refraction shader applied via:
     *   RenderEffect.createRuntimeShaderEffect(shader, "content")
     * Samples ONLY the app's own in-app backdrop GraphicsLayer (never MediaProjection).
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
        uniform float uPrismEnabled;
        uniform half4 uTint;

        float sdRoundedBox(float2 p, float2 b, float r) {
            float cr = clamp(r, 0.0, min(b.x, b.y));
            float2 q = abs(p) - b + float2(cr);
            return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - cr;
        }

        float2 sdfNormal(float2 p, float2 b, float r) {
            float eps = 1.6;
            float dx = sdRoundedBox(p + float2(eps, 0.0), b, r) - sdRoundedBox(p - float2(eps, 0.0), b, r);
            float dy = sdRoundedBox(p + float2(0.0, eps), b, r) - sdRoundedBox(p - float2(0.0, eps), b, r);
            float len = max(length(float2(dx, dy)), 0.0001);
            return float2(dx, dy) / len;
        }

        half3 adjustSaturation(half3 col, float sat) {
            half luma = dot(col, half3(0.2126, 0.7152, 0.0722));
            return clamp(mix(half3(luma), col, half(sat)), half3(0.0), half3(1.0));
        }

        // Smooth physical spectral tint along grazing lens bevel angles
        half3 spectralPalette(float phase) {
            half3 c = 0.5 + 0.5 * cos(6.28318 * (half(phase) + half3(0.0, 0.33, 0.67)));
            return clamp(c, half3(0.0), half3(1.0));
        }

        half4 main(float2 fragCoord) {
            float2 safeSize = max(uSize, float2(1.0));
            float2 halfSize = safeSize * 0.5;
            float2 p = fragCoord - halfSize;
            float d = sdRoundedBox(p, halfSize, uCornerRadius);

            // Anti-aliased capsule silhouette
            float mask = 1.0 - smoothstep(-1.1, 1.1, d);
            if (mask <= 0.001) {
                return half4(0.0);
            }

            float thick = max(uThickness, 1.0);
            // Normalized distance inward from boundary [0 at rim .. 1 at flat optical core]
            float depth = clamp(-d / thick, 0.0, 1.0);

            // Convex dome height curve: flat transparent center, steep curved edge bevel
            float rimRamp = 1.0 - depth;
            float domeSlope = rimRamp * rimRamp * sqrt(max(1.0 - depth * depth * 0.85, 0.0));
            float fresnel = pow(rimRamp, 2.4);

            float2 n = sdfNormal(p, halfSize, uCornerRadius);

            // Subtle convex center magnification + strong Snell edge lensing
            float2 centerPull = -p * (0.045 * uRefraction * (1.0 - domeSlope));
            float bendMag = domeSlope * thick * 1.18 * uRefraction;
            float2 refractShift = -n * bendMag + centerPull;

            // Real wavelength-dependent RGB chromatic aberration at lens bevel
            float dispMag = (0.04 + 0.96 * fresnel) * thick * 0.16 * uDispersion;
            float2 dispVec = -n * dispMag;

            float2 maxCoord = max(safeSize - float2(1.0), float2(0.0));
            float2 uvR = clamp(fragCoord + refractShift + dispVec * 1.15, float2(0.0), maxCoord);
            float2 uvG = clamp(fragCoord + refractShift, float2(0.0), maxCoord);
            float2 uvB = clamp(fragCoord + refractShift - dispVec * 1.15, float2(0.0), maxCoord);

            half4 sG = content.eval(uvG);
            half3 refracted;
            if (uDispersion > 0.005) {
                half rC = content.eval(uvR).r;
                half bC = content.eval(uvB).b;
                refracted = half3(rC, sG.g, bC);
                // Add crisp subtle cyan/amber secondary fringe right at outer bevel
                if (uPrismEnabled > 0.5) {
                    float anglePhase = atan(n.y, n.x) / 6.28318 + 0.12;
                    half3 prismColor = spectralPalette(anglePhase);
                    float fringe = fresnel * (1.0 - smoothstep(0.0, 0.36, depth));
                    refracted = mix(refracted, clamp(refracted + prismColor * half(0.24), half3(0.0), half3(1.0)), half(fringe * uDispersion * 0.15));
                }
            } else {
                refracted = sG.rgb;
            }

            refracted = adjustSaturation(refracted, uSaturation);

            // Center stays ultra-clear; delicate silver/graphite tint rises gently toward thicker rim
            half3 bodyTone = mix(half3(0.97, 0.98, 1.0), half3(0.11, 0.13, 0.16), half(uIsDark));
            float bodyMix = clamp(uOpacity * (0.40 + 0.32 * fresnel), 0.0, 0.88);
            half3 tinted = mix(refracted, bodyTone, half(bodyMix));
            tinted = mix(tinted, uTint.rgb, half(uTint.a * 0.52));

            // Volumetric inner thickness shadow (concentrated along bottom/lower inner curvature)
            float lowerWeight = 0.25 + 0.75 * clamp(n.y * 0.5 + 0.5, 0.0, 1.0);
            float innerShade = smoothstep(0.0, 0.95, rimRamp) * lowerWeight * uInnerShadow * 0.62;
            tinted *= half(1.0 - innerShade);

            // Crisp razor-thin Fresnel edge reflections from upper-left primary + lower-right bounce
            float rimLine = 1.0 - smoothstep(0.0, 2.0, abs(d + 1.0));
            float secondaryBevel = 1.0 - smoothstep(0.0, 3.2, abs(d + min(thick * 0.22, 5.0)));
            float primaryLight = clamp(dot(n, normalize(float2(-0.52, -0.85))), 0.0, 1.0);
            float bounceLight = clamp(dot(n, normalize(float2(0.58, 0.81))), 0.0, 1.0);
            float rimReflect = (rimLine * (0.30 + 0.70 * primaryLight + 0.35 * bounceLight) + secondaryBevel * 0.18 * primaryLight) * uEdgeHighlight;

            // Optional delicate prism rainbow reflection on grazing bevel
            half3 prismGlint = half3(0.0);
            if (uPrismEnabled > 0.5 && uDispersion > 0.05) {
                float pPhase = atan(n.y, n.x) / 6.28318 + fragCoord.x / max(safeSize.x * 1.8, 1.0);
                prismGlint = spectralPalette(pPhase) * half(rimLine * uDispersion * 0.12 * uSpecular);
            }

            // Dynamic caustic sheen following touch / drag position
            float2 touchPos = uTouch * safeSize;
            float touchDist = length(fragCoord - touchPos) / max(length(safeSize) * 0.42, 1.0);
            float touchCaustic = exp(-touchDist * touchDist * 4.8) * uTouchStrength * uSpecular;

            // Subtle crisp top meniscus highlight
            float topMeniscus = smoothstep(0.32, 0.0, fragCoord.y / safeSize.y) * (0.09 + 0.10 * fresnel) * uSpecular;

            float neutralSpec = rimReflect * (uIsDark > 0.5 ? 0.54 : 0.82) + topMeniscus * (uIsDark > 0.5 ? 0.48 : 0.85) + touchCaustic * 0.28;
            half3 finalRgb = clamp(tinted + half3(neutralSpec) + prismGlint, half3(0.0), half3(1.0));

            // Keep transparent core genuinely transparent over real backdrop!
            half alpha = half(mask * clamp(max(0.76, uOpacity + 0.52) + rimLine * 0.22, 0.0, 1.0));
            return half4(finalRgb * alpha, alpha);
        }
    """

    /**
     * Smooth-union liquid morph shader for fused glass capsules & droplet pills.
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
            float sheen = topGrad * 0.16 * uSpecular + rim * (uIsDark > 0.5 ? 0.34 : 0.68) * uSpecular;
            half3 rgb = clamp(base + half3(sheen), half3(0.0), half3(1.0));
            half alpha = half(mask * clamp(uTint.a + rim * 0.20, 0.0, 1.0));
            return half4(rgb * alpha, alpha);
        }
    """
}

/**
 * Per-instance RuntimeShader cache.
 * Each optical control obtains a dedicated RuntimeShader instance keyed by its Compose
 * lifecycle key and releases it on disposal — guaranteeing zero cross-element uniform
 * collisions while avoiding recompilation on recomposition/state updates.
 */
object LiquidGlassShaderCache {
    private val nextId = AtomicLong(1L)
    private val refractionShaders = ConcurrentHashMap<String, RuntimeShader>()
    private val morphShaders = ConcurrentHashMap<String, RuntimeShader>()

    fun allocateInstanceKey(prefix: String = "lg"): String = "${prefix}_${nextId.getAndIncrement()}"

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun obtainRefractionShader(instanceKey: String): RuntimeShader =
        refractionShaders.getOrPut(instanceKey) { RuntimeShader(LiquidGlassShader.REFRACTION_AGSL) }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun obtainMorphUnionShader(instanceKey: String): RuntimeShader =
        morphShaders.getOrPut(instanceKey) { RuntimeShader(LiquidGlassShader.MORPH_UNION_AGSL) }

    fun release(instanceKey: String) {
        refractionShaders.remove(instanceKey)
        morphShaders.remove(instanceKey)
    }

    fun activeShaderCount(): Int = refractionShaders.size + morphShaders.size

    fun clear() {
        refractionShaders.clear()
        morphShaders.clear()
    }
}
