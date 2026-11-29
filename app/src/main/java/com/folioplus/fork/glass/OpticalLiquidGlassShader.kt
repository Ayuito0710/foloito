package com.folioplus.fork.glass

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Offset
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Duolio Step 7 v2 Folded-Meniscus Optical Liquid Glass AGSL RuntimeShader
 * (Uniform Stage-1 Blur + Balanced->Extreme Liquid Wrap + Light / Obsidian Dark Tone + Squish!).
 */
internal object OpticalLiquidGlassShader {
    internal const val DUOLIO_LIQUID_GLASS_V2_AGSL = """
        uniform shader backdrop;            // Input from Stage 1 uniform hardware RenderEffect.createBlurEffect(..., MIRROR)
        uniform float2 uSize;               // Surface dimensions in pixels (width, height)
        uniform float uCornerRadius;        // Corner radius in pixels (clamped <= min(w,h) * 0.5)
        uniform float uBevelPx;             // Curved liquid meniscus width in pixels (14..26 * density)
        uniform float uRefractPx;           // Max Snell/Toric displacement in pixels (0..72 * density at Extreme!)
        uniform float uWrapFoldStrength;    // Tangential corner wrap / water-fold intensity (0.0 flat .. 1.0 extreme!)
        uniform float uChromaStrength;      // Meniscus RGB chromatic dispersion multiplier (0.0 .. 1.2)
        uniform float uTintAlpha;           // Interior glazing alpha (Light: 0.03..0.38, Dark: 0.24..0.52)
        uniform float uTintFactor;          // Normalized transparency/tint slider (0.0 Clear .. 1.0 Tinted)
        uniform float4 uTintColor;          // Active Light or Obsidian Dark glazing RGB
        uniform float4 uSpecularTint;       // Active specular tint (White in Light; Cool Silver in Dark)
        uniform float uColorSharpness;      // User Color Vibrancy & Micro-Contrast slider (0.0 .. 1.0)
        uniform float uLightAngleRad;       // Dynamic light angle in radians (default ~2.094 rad / 120 deg + gyro tilt)
        uniform float uSpecularGain;        // User Specular Gloss & Rim slider (0.0 .. 1.4)
        uniform float uDarkModeMix;         // 0.0 = Light Liquid Glass, 1.0 = Full Obsidian Dark Liquid Glass (animates smoothly!)
        uniform float2 uSquishStretch;      // Hydrostatic elastic deformation vector (1.0, 1.0 at rest; e.g. 1.06, 0.94 on stretch)

        // Scanline-proof periodic mirror coordinate folder: handles even extreme 72dp refraction cleanly!
        float2 mirrorCoord(float2 p, float2 size) {
            float2 safeMax = max(size - float2(1.5), float2(2.0));
            float2 span = max(safeMax - float2(1.5), float2(1.0));
            float2 rel = p - float2(1.5);
            float2 period = span * 2.0;
            float2 m = mod(rel, period);
            m = m + step(m, float2(0.0)) * period;
            float2 folded = min(m, period - m);
            return clamp(folded + float2(1.5), float2(1.5), safeMax);
        }

        // Smooth rounded-rectangle SDF (negative inside, 0 on border, positive outside)
        float sdRoundedBox(float2 p, float2 halfSize, float radius) {
            float r = min(radius, min(halfSize.x, halfSize.y) - 0.5);
            float2 q = abs(p) - halfSize + float2(r);
            return min(max(q.x, q.y), 0.0) + length(max(q, float2(0.0))) - r;
        }

        // Continuous analytical outward gradient (zero-NaN across center, edges & rounded caps)
        float2 sdRoundedBoxGrad(float2 p, float2 halfSize, float radius) {
            float eps = 1.0;
            float dx = sdRoundedBox(p + float2(eps, 0.0), halfSize, radius)
                     - sdRoundedBox(p - float2(eps, 0.0), halfSize, radius);
            float dy = sdRoundedBox(p + float2(0.0, eps), halfSize, radius)
                     - sdRoundedBox(p - float2(0.0, eps), halfSize, radius);
            float2 g = float2(dx, dy);
            float len = length(g);
            return (len > 1e-4) ? (g / len) : float2(0.0, -1.0);
        }

        // User-controlled optical vibrancy (luma-preserving saturation) + crisp jewel micro-contrast S-curve
        half3 applyColorSharpness(half3 rgb, float sharpness, float darkMix) {
            float3 c = float3(rgb);
            float luma = dot(c, float3(0.2126, 0.7152, 0.0722));
            // Saturation range: 0.85x (soft pastel) -> 1.18x (default 0.55) -> 1.55x (vivid jewel crystal)
            float sat = mix(0.85, 1.55, sharpness);
            c = mix(float3(luma), c, sat);
            // Micro-contrast curve around 0.5 midpoint (slightly softer floor in Dark mode to preserve highlights)
            float contrast = mix(0.96, mix(1.22, 1.15, darkMix), sharpness);
            c = (c - 0.5) * contrast + 0.5;
            return half3(clamp(c, 0.0, 1.0));
        }

        half4 main(float2 fragCoord) {
            float2 halfSize = uSize * 0.5;
            float2 p = fragCoord - halfSize;
            float r = min(uCornerRadius, min(halfSize.x, halfSize.y) - 0.5);

            // 1. Exact SDF & Anti-Aliased Coverage
            float d = sdRoundedBox(p, halfSize, r);
            float aaAlpha = 1.0 - smoothstep(-0.75, 0.75, d);
            if (aaAlpha <= 0.001) {
                return half4(0.0);
            }

            // 2. Convex Water-Droplet Meniscus Profile (Zone 1 core -> Zone 2 steep curved dome)
            // Scale bevel subtly when glass is squished/stretched!
            float stretchBoost = 1.0 + (length(uSquishStretch - float2(1.0)) * 2.2);
            float bevel = max(uBevelPx * stretchBoost, 6.0);
            // rawT = 0.0 in flat plateau (d <= -bevel), smoothly climbs to 1.0 right at the outer border (d = 0)
            float rawT = clamp(1.0 + (d / bevel), 0.0, 1.0);
            // Toric/droplet convex slope: steeper acceleration than plain smoothstep so the rim physically bulges!
            float smoothT = rawT * rawT * (3.0 - 2.0 * rawT);
            float steepDroplet = pow(rawT, 1.42);
            float curve = mix(smoothT, steepDroplet, 0.65);

            // 3. 3D Curved Liquid Surface Normal
            float2 gradDir = sdRoundedBoxGrad(p, halfSize, r);
            // Normal bends dramatically up to ~70 degrees near the rim (critical refraction regime!)
            float tilt = clamp(curve * 0.94, 0.0, 0.96);
            float nz = max(0.18, sqrt(max(0.005, 1.0 - tilt * tilt)));
            float3 normal = normalize(float3(gradDir * tilt, nz));

            // 4. TRUE SNELL'S LAW + FOLDED-STRIPE LIQUID MENISCUS REFRACTION (IOR = 1.52 Liquid Crown Glass!)
            float3 incident = float3(0.0, 0.0, -1.0);
            float eta = 1.0 / 1.52;
            float3 refracted = refract(incident, normal, eta);

            // Corner curvature amplification: detects rounded corners & pill end-caps where both |gx| and |gy| bend!
            float cornerFactor = clamp(abs(gradDir.x) * abs(gradDir.y) * 2.4, 0.0, 1.0);
            float cornerBoost = 1.0 + 0.42 * cornerFactor * curve;

            // (A) Primary radial Snell lens pull (bends background lines sharply inward into the rim)
            float2 radialDisp = refracted.xy * (uRefractPx * curve * cornerBoost);

            // (B) FOLDED WATER-SURFACE RIM WRAP (Creates the iconic iOS 26 curved-stripe folding)
            float rimFoldZone = smoothstep(0.55, 0.98, rawT);
            float2 tangentDir = float2(-gradDir.y, gradDir.x);
            float capSign = sign(dot(p, tangentDir) + 1e-4);
            float foldWave = sin(rimFoldZone * 3.14159265) * uWrapFoldStrength;
            float2 tangentialWrap = tangentDir * (capSign * uRefractPx * 0.38 * foldWave * (0.45 + 0.55 * cornerFactor));
            // Secondary inward TIR fold-back at the very outermost 15% lip (creates double-wrapped glass edge depth!)
            float lipFold = smoothstep(0.80, 1.0, rawT) * uWrapFoldStrength;
            float2 inwardFoldBack = -gradDir * (uRefractPx * 0.30 * lipFold);

            // (C) Subtle Interior Shallow Optical Dome Magnification (gentle 2..5% convex lens swell across whole slab!)
            float domeSwell = (0.018 + 0.032 * uWrapFoldStrength) * (1.0 - curve * 0.65);
            float2 domeDisp = -p * domeSwell * clamp(uRefractPx / 28.0, 0.0, 1.4);

            float2 totalDisp = radialDisp + tangentialWrap + inwardFoldBack + domeDisp;

            // 5. MENISCUS-ONLY CHROMATIC PRISM DISPERSION (Stronger along high-refraction rim, ZERO in flat center!)
            float dispMask = curve * curve * (0.65 + 0.35 * rimFoldZone);
            float chromaSplit = 0.105 * dispMask * uChromaStrength;
            float2 uvR = mirrorCoord(fragCoord + totalDisp * (1.0 + chromaSplit), uSize);
            float2 uvG = mirrorCoord(fragCoord + totalDisp, uSize);
            float2 uvB = mirrorCoord(fragCoord + totalDisp * (1.0 - chromaSplit), uSize);

            half4 centerSample = backdrop.eval(uvG);
            float backdropCoverage = clamp(centerSample.a, 0.0, 1.0);
            half3 glassRgb = half3(
                backdrop.eval(uvR).r,
                centerSample.g,
                backdrop.eval(uvB).b
            );

            // 6. User Color Sharpness / Vibrancy + Jewel Micro-Contrast
            glassRgb = applyColorSharpness(glassRgb, uColorSharpness, uDarkModeMix);

            // 7. Beer-Lambert Optical Glass Wall Thickness Absorption
            // Light mode: subtle 8.5% crystal edge weight; Dark mode: rich 21% obsidian smoked edge depth!
            float ndotv = clamp(normal.z, 0.0, 1.0);
            float innerWallBand = smoothstep(0.16, 0.68, rawT) * (1.0 - smoothstep(0.80, 0.99, rawT));
            float beerLambert = innerWallBand * mix(0.085, 0.21, uDarkModeMix) * (1.0 - 0.25 * uTintFactor);
            glassRgb *= half(1.0 - beerLambert);

            // 8. Interior Translucent Glazing (Light Clear/Tinted vs Dark Obsidian Smoke)
            float coreToRimTint = mix(1.0, 0.72, curve);
            float localTintAlpha = clamp(uTintAlpha * coreToRimTint, 0.0, mix(0.40, 0.56, uDarkModeMix));
            glassRgb = mix(glassRgb, half3(uTintColor.rgb), half(localTintAlpha));

            // 9. Concentric Inner Liquid Caustic Band (Focusing of light through the curved water meniscus!)
            float causticBand = smoothstep(0.48, 0.78, rawT) * (1.0 - smoothstep(0.82, 0.98, rawT));
            float3 light1 = normalize(float3(cos(uLightAngleRad), -sin(uLightAngleRad), 0.68));
            float3 light2 = normalize(float3(-cos(uLightAngleRad), sin(uLightAngleRad), 0.64));
            float causticDir = 0.35 + 0.65 * max(0.0, dot(gradDir, light1.xy)) + 0.48 * max(0.0, dot(gradDir, light2.xy));
            float causticGlow = causticBand * causticDir * mix(0.24, 0.16, uDarkModeMix) * uSpecularGain;
            half3 envCausticColor = mix(clamp(glassRgb * half(1.45) + half3(0.14), half3(0.0), half3(1.0)), half3(uSpecularTint.rgb), half(0.62));
            glassRgb = clamp(glassRgb + envCausticColor * half(causticGlow), half3(0.0), half3(1.0));

            // 10. Environment-Tinted Schlick Fresnel Grazing Rim Reflection
            float fresnel = 0.04 + 0.96 * pow(1.0 - ndotv, 3.2);
            float rimMask = smoothstep(0.52, 1.0, rawT);
            half3 envFresnelColor = mix(
                clamp(glassRgb * half(1.55) + half3(0.16), half3(0.0), half3(1.0)),
                half3(uSpecularTint.rgb),
                half(mix(0.66, 0.74, uDarkModeMix))
            );
            float fresnelStrength = fresnel * rimMask * mix(0.52, 0.44, uDarkModeMix) * mix(1.0, 0.78, uTintFactor) * uSpecularGain;
            glassRgb = mix(glassRgb, envFresnelColor, half(clamp(fresnelStrength, 0.0, 0.78)));

            // 11. Dual Opposing Diagonal Corner Specular Catches + Crisp Continuous Liquid Lip Highlight
            float3 viewDir = float3(0.0, 0.0, 1.0);
            float3 half1 = normalize(light1 + viewDir);
            float3 half2 = normalize(light2 + viewDir);
            float spec1 = pow(max(dot(normal, half1), 0.0), 22.0) * smoothstep(0.25, 0.96, rawT);
            float spec2 = pow(max(dot(normal, half2), 0.0), 26.0) * smoothstep(0.30, 0.98, rawT) * 0.62;

            float microLip = smoothstep(-2.8, -0.45, d) * (1.0 - smoothstep(-0.45, 0.35, d));
            float lipDirCatch = 0.36 + 0.64 * max(0.0, dot(gradDir, light1.xy))
                              + 0.45 * max(0.0, dot(gradDir, light2.xy));
            float specScale = mix(1.0, 0.68, uDarkModeMix) * uSpecularGain;
            float totalSpec = (spec1 * 0.68 + spec2 * 0.56 + microLip * lipDirCatch * 0.58) * specScale;
            glassRgb = clamp(glassRgb + half3(uSpecularTint.rgb) * half(totalSpec), half3(0.0), half3(1.0));

            // 12. Outer Micro Contrast Separation Edge
            float outerEdge = smoothstep(-1.4, -0.15, d) * (1.0 - smoothstep(-0.15, 0.55, d));
            glassRgb = mix(glassRgb, glassRgb * half(mix(0.74, 0.58, uDarkModeMix)), half(outerEdge * mix(0.46, 0.60, uDarkModeMix)));

            if (backdropCoverage < 0.98) {
                float translucentAlpha = clamp(
                    localTintAlpha + beerLambert * 0.65 + fresnelStrength * 0.55 + totalSpec * 0.74 + outerEdge * 0.16,
                    0.0,
                    0.94
                );
                float outAlpha = mix(translucentAlpha, 1.0, backdropCoverage) * aaAlpha;
                half3 overlayRgb = mix(uTintColor.rgb, envFresnelColor, half(clamp(fresnelStrength * 0.75 + totalSpec, 0.0, 1.0)));
                half3 finalRgb = mix(overlayRgb, glassRgb, half(backdropCoverage));
                return half4(finalRgb * half(outAlpha), half(outAlpha));
            }

            return half4(glassRgb * half(aaAlpha), half(aaAlpha));
        }
    """

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun createOrNull(): RuntimeShader? = runCatching {
        RuntimeShader(DUOLIO_LIQUID_GLASS_V2_AGSL)
    }.getOrNull()

    /** Pure JVM reference twin of [mirrorCoord] verifying safe coordinate folding at extreme 72dp refraction. */
    internal fun mirrorCoordMath(px: Float, py: Float, width: Float, height: Float): Offset {
        val safeMaxX = max(width - 1.5f, 2.0f)
        val safeMaxY = max(height - 1.5f, 2.0f)
        fun fold(v: Float, safeMax: Float): Float {
            val span = max(safeMax - 1.5f, 1.0f)
            val rel = v - 1.5f
            val period = span * 2.0f
            var m = rel - floor(rel / period) * period
            if (m < 0f) m += period
            val folded = min(m, period - m)
            return (folded + 1.5f).coerceIn(1.5f, safeMax)
        }
        return Offset(fold(px, safeMaxX), fold(py, safeMaxY))
    }

    internal fun sdRoundedBoxMath(px: Float, py: Float, halfW: Float, halfH: Float, radius: Float): Float {
        val r = min(radius, min(halfW, halfH) - 0.5f)
        val qx = kotlin.math.abs(px) - halfW + r
        val qy = kotlin.math.abs(py) - halfH + r
        return min(max(qx, qy), 0f) + hypot(max(qx, 0f), max(qy, 0f)) - r
    }

    internal fun sdRoundedBoxGradMath(px: Float, py: Float, halfW: Float, halfH: Float, radius: Float): Offset {
        val eps = 1f
        val dx = sdRoundedBoxMath(px + eps, py, halfW, halfH, radius) - sdRoundedBoxMath(px - eps, py, halfW, halfH, radius)
        val dy = sdRoundedBoxMath(px, py + eps, halfW, halfH, radius) - sdRoundedBoxMath(px, py - eps, halfW, halfH, radius)
        val len = hypot(dx, dy)
        return if (len > 1e-4f) Offset(dx / len, dy / len) else Offset(0f, -1f)
    }
}
