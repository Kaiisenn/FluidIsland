package com.fluidisland.app.ui.fx

import android.graphics.RuntimeShader
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp

/**
 * AGSL liquid glass. There is no way for an overlay window to read the pixels behind it, so the shader builds its own
 * soft, slowly moving colour field (tinted by the album/app accent) and refracts it through a rounded-rect lens:
 * edge normals come from the SDF, chromatic aberration splits R/G/B sampling, and a fresnel rim carries the specular.
 * Needs API 33. Older devices use [drawGlassFallback].
 */
object LiquidGlassSource {
    const val SRC = """
uniform float2 uSize;
uniform float uTime;
uniform float uRadius;
uniform float uRefraction;
uniform float uDistortion;
uniform float uChroma;
uniform float uSpecular;
uniform float uTint;
uniform float uMix;
uniform float4 uColorA;
uniform float4 uColorB;
uniform float2 uTouch;
uniform float uTouchStrength;
uniform float uSoft;

float sdRoundBox(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + float2(r, r);
    return min(max(q.x, q.y), 0.0) + length(max(q, float2(0.0, 0.0))) - r;
}

float hash21(float2 p) {
    p = fract(p * float2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float vnoise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash21(i);
    float b = hash21(i + float2(1.0, 0.0));
    float c = hash21(i + float2(0.0, 1.0));
    float d = hash21(i + float2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float3 envColor(float2 uv, float t) {
    float n1 = vnoise(uv * float2(2.6, 1.4) * uSoft + float2(t * 0.12, t * 0.05));
    float n2 = vnoise(uv * float2(4.8, 2.2) * uSoft - float2(t * 0.09, 0.0 - t * 0.07) + 7.0);
    float3 c = mix(uColorA.rgb, uColorB.rgb, smoothstep(0.25, 0.75, n1));
    c += (n2 - 0.5) * 0.28;
    float band = 1.0 - abs(uv.y * 2.0 - 1.0);
    return c * (0.40 + 0.60 * band);
}

half4 main(float2 fragCoord) {
    float2 hs = uSize * 0.5;
    float2 p = fragCoord - hs;
    float r = min(uRadius, min(hs.x, hs.y));
    float d = sdRoundBox(p, hs, r);
    float aa = 1.0 - smoothstep(-1.0, 0.6, d);
    if (aa <= 0.0) {
        return half4(0.0, 0.0, 0.0, 0.0);
    }
    float e = 1.5;
    float2 g = float2(
        sdRoundBox(p + float2(e, 0.0), hs, r) - sdRoundBox(p - float2(e, 0.0), hs, r),
        sdRoundBox(p + float2(0.0, e), hs, r) - sdRoundBox(p - float2(0.0, e), hs, r));
    float2 n = g / max(length(g), 0.0001);
    float depth = clamp(0.0 - d / (min(hs.x, hs.y) * 0.85), 0.0, 1.0);
    float lens = pow(1.0 - depth, 2.0);
    float2 uv = fragCoord / uSize;
    float strength = (0.04 + 0.22 * uRefraction) * (0.3 + uDistortion);
    float2 refr = n * lens * strength;
    if (uTouchStrength > 0.001) {
        float2 tp = (fragCoord - uTouch) / max(uSize.y, 1.0);
        float td = length(tp);
        refr += normalize(tp + float2(0.0001, 0.0001)) * exp(0.0 - td * td * 6.0) * 0.06 * uTouchStrength;
    }
    float3 col;
    col.r = envColor(uv - refr * (1.0 + 0.8 * uChroma), uTime).r;
    col.g = envColor(uv - refr, uTime).g;
    col.b = envColor(uv - refr * (1.0 - 0.8 * uChroma), uTime).b;

    float3 body = float3(0.035, 0.035, 0.045);
    float tint = clamp(uTint, 0.0, 1.0);
    float3 baseCol = mix(col * 0.75, body, tint * 0.85);

    float rim = pow(1.0 - depth, 5.0);
    float l = dot(n, normalize(float2(-0.55, -0.85)));
    float spec = rim * (0.30 + 0.70 * max(l, 0.0)) * uSpecular;
    float spec2 = rim * max(0.0 - l, 0.0) * 0.35 * uSpecular;
    float gloss = (1.0 - smoothstep(0.0, 0.55, uv.y)) * 0.07 * uSpecular;
    float3 lit = baseCol + float3(spec + spec2 + gloss);

    float3 blackCol = float3(0.02, 0.02, 0.025) + float3(spec * 0.5);
    float3 outc = mix(blackCol, lit, uMix);
    float alpha = mix(0.96, 0.55 + 0.40 * tint, uMix);
    alpha = clamp(alpha + spec * 0.6, 0.0, 1.0) * aa;
    return half4(half3(outc * alpha), half(alpha));
}
"""
}

@RequiresApi(33)
class LiquidGlassShader {
    private val shader = RuntimeShader(LiquidGlassSource.SRC)

    fun brush(
        w: Float,
        h: Float,
        radiusPx: Float,
        time: Float,
        refraction: Float,
        distortion: Float,
        chroma: Float,
        specular: Float,
        tint: Float,
        glassMix: Float,
        colorA: Color,
        colorB: Color,
        touch: Offset,
        touchStrength: Float,
        soft: Float
    ): ShaderBrush {
        shader.setFloatUniform("uSize", w, h)
        shader.setFloatUniform("uTime", time)
        shader.setFloatUniform("uRadius", radiusPx)
        shader.setFloatUniform("uRefraction", refraction)
        shader.setFloatUniform("uDistortion", distortion)
        shader.setFloatUniform("uChroma", chroma)
        shader.setFloatUniform("uSpecular", specular)
        shader.setFloatUniform("uTint", tint)
        shader.setFloatUniform("uMix", glassMix)
        shader.setFloatUniform("uColorA", colorA.red, colorA.green, colorA.blue, 1f)
        shader.setFloatUniform("uColorB", colorB.red, colorB.green, colorB.blue, 1f)
        shader.setFloatUniform("uTouch", touch.x, touch.y)
        shader.setFloatUniform("uTouchStrength", touchStrength)
        shader.setFloatUniform("uSoft", soft)
        return ShaderBrush(shader)
    }
}

/** Android 8-12 (and Performance Mode): pre-baked gradients that imitate the same look without per-pixel work. */
fun DrawScope.drawGlassFallback(
    radiusPx: Float,
    accent: Color,
    tint: Float,
    specular: Float,
    glassMix: Float
) {
    val corner = CornerRadius(radiusPx, radiusPx)
    val dark = Color(0xFF0A0A0C)
    val glassA = lerp(accent, dark, 0.78f)
    val glassB = lerp(accent, dark, 0.92f)
    val bodyAlpha = 0.55f + 0.40f * tint
    // body
    drawRoundRect(
        brush = Brush.linearGradient(
            colors = listOf(
                lerp(dark, glassA, glassMix).copy(alpha = 0.96f + (bodyAlpha - 0.96f) * glassMix),
                lerp(dark, glassB, glassMix).copy(alpha = 0.96f + (bodyAlpha - 0.96f) * glassMix)
            ),
            start = Offset(0f, 0f),
            end = Offset(size.width, size.height)
        ),
        cornerRadius = corner,
        size = size
    )
    // inner light (soft radial pool near the top-left, imitates a refracted light source)
    if (glassMix > 0.01f) {
        drawRoundRect(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.16f * specular * glassMix), Color.Transparent),
                center = Offset(size.width * 0.25f, size.height * 0.1f),
                radius = size.maxDimension * 0.7f
            ),
            cornerRadius = corner,
            size = size
        )
    }
    // specular rim
    val rimW = 1.4f * density
    drawRoundRect(
        brush = Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.55f * specular),
                Color.White.copy(alpha = 0.06f),
                Color.White.copy(alpha = 0.22f * specular)
            ),
            start = Offset(0f, 0f),
            end = Offset(size.width, size.height)
        ),
        topLeft = Offset(rimW / 2f, rimW / 2f),
        size = Size(size.width - rimW, size.height - rimW),
        cornerRadius = CornerRadius((radiusPx - rimW / 2f).coerceAtLeast(0f)),
        style = Stroke(width = rimW)
    )
}
