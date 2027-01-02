package xyz.kejiyu.hongguo.hooks

internal object LiquidGlassShaders {

    private const val GEOMETRY = """
float sdRR(float2 p, float2 h, float r) {
    float2 c = abs(p) - h + float2(r);
    return length(max(c, 0.0)) + min(max(c.x, c.y), 0.0) - r;
}
float2 safeUnit(float2 v) {
    return v / max(length(v), 0.0001);
}
float2 shapeNormal(float2 p, float2 h, float r) {
    float2 c = abs(p) - h + float2(r);
    if (c.x > 0.0 || c.y > 0.0) {
        return sign(p) * safeUnit(max(c, 0.0));
    }
    float x = step(c.y, c.x);
    return sign(p) * float2(x, 1.0 - x);
}
"""

    const val LENS = """
uniform shader content;

uniform float2 size;
uniform float2 offset;
uniform float4 cornerRadii;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float depthEffect;

float radiusAt(float2 coord, float4 radii) {
    if (coord.x >= 0.0) {
        if (coord.y <= 0.0) return radii.y;
        else return radii.z;
    } else {
        if (coord.y <= 0.0) return radii.x;
        else return radii.w;
    }
}

float sdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    float outside = length(max(cornerCoord, 0.0)) - radius;
    float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);
    return outside + inside;
}

float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
        return sign(coord) * max(cornerCoord, 0.0) / max(length(max(cornerCoord, 0.0)), 0.0001);
    } else {
        float gradX = step(cornerCoord.y, cornerCoord.x);
        return sign(coord) * float2(gradX, 1.0 - gradX);
    }
}

float circleMap(float x) {
    return 1.0 - sqrt(1.0 - x * x);
}

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centeredCoord = (coord + offset) - halfSize;
    float radius = radiusAt(centeredCoord, cornerRadii);

    float sd = sdRoundedRect(centeredCoord, halfSize, radius);
    if (-sd >= refractionHeight) {
        return content.eval(coord);
    }
    sd = min(sd, 0.0);

    float d = circleMap(1.0 - -sd / refractionHeight) * refractionAmount;
    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
    float2 grad = normalize(gradSdRoundedRect(centeredCoord, halfSize, gradRadius) + depthEffect * centeredCoord / max(length(centeredCoord), 0.0001));

    float2 refractedCoord = coord + d * grad;
    return content.eval(refractedCoord);
}
"""

    const val LENS_DISPERSION = """
uniform shader content;

uniform float2 size;
uniform float2 offset;
uniform float4 cornerRadii;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float depthEffect;
uniform float chromaticAberration;

float radiusAt(float2 coord, float4 radii) {
    if (coord.x >= 0.0) {
        if (coord.y <= 0.0) return radii.y;
        else return radii.z;
    } else {
        if (coord.y <= 0.0) return radii.x;
        else return radii.w;
    }
}

float sdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    float outside = length(max(cornerCoord, 0.0)) - radius;
    float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);
    return outside + inside;
}

float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
        return sign(coord) * max(cornerCoord, 0.0) / max(length(max(cornerCoord, 0.0)), 0.0001);
    } else {
        float gradX = step(cornerCoord.y, cornerCoord.x);
        return sign(coord) * float2(gradX, 1.0 - gradX);
    }
}

float circleMap(float x) {
    return 1.0 - sqrt(1.0 - x * x);
}

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centeredCoord = (coord + offset) - halfSize;
    float radius = radiusAt(centeredCoord, cornerRadii);

    float sd = sdRoundedRect(centeredCoord, halfSize, radius);
    if (-sd >= refractionHeight) {
        return content.eval(coord);
    }
    sd = min(sd, 0.0);

    float d = circleMap(1.0 - -sd / refractionHeight) * refractionAmount;
    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
    float2 grad = normalize(gradSdRoundedRect(centeredCoord, halfSize, gradRadius) + depthEffect * centeredCoord / max(length(centeredCoord), 0.0001));

    float2 refractedCoord = coord + d * grad;
    float dispersionIntensity = chromaticAberration * ((centeredCoord.x * centeredCoord.y) / (halfSize.x * halfSize.y));
    float2 dispersedCoord = d * grad * dispersionIntensity;

    half4 color = half4(0.0);

    half4 red = content.eval(refractedCoord + dispersedCoord);
    color.r += red.r / 3.5;
    color.a += red.a / 7.0;

    half4 orange = content.eval(refractedCoord + dispersedCoord * (2.0 / 3.0));
    color.r += orange.r / 3.5;
    color.g += orange.g / 7.0;
    color.a += orange.a / 7.0;

    half4 yellow = content.eval(refractedCoord + dispersedCoord * (1.0 / 3.0));
    color.r += yellow.r / 3.5;
    color.g += yellow.g / 3.5;
    color.a += yellow.a / 7.0;

    half4 green = content.eval(refractedCoord);
    color.g += green.g / 3.5;
    color.a += green.a / 7.0;

    half4 cyan = content.eval(refractedCoord - dispersedCoord * (1.0 / 3.0));
    color.g += cyan.g / 3.5;
    color.b += cyan.b / 3.0;
    color.a += cyan.a / 7.0;

    half4 blue = content.eval(refractedCoord - dispersedCoord * (2.0 / 3.0));
    color.b += blue.b / 3.0;
    color.a += blue.a / 7.0;

    half4 purple = content.eval(refractedCoord - dispersedCoord);
    color.r += purple.r / 7.0;
    color.b += purple.b / 3.0;
    color.a += purple.a / 7.0;

    return color;
}
"""

    const val MAPPED_SOURCE = """
uniform shader uSource;
uniform float2 uOrigin;
uniform float2 uPivot;
uniform float2 uScale;
half4 main(float2 p) {
    return uSource.eval(uOrigin + (p - uPivot) * uScale);
}
"""

    const val PAGE = """
uniform shader uContent;
uniform float2 uOrigin;
uniform float uScale;
uniform float2 uPad;
half4 main(float2 p) {
    return uContent.eval((p + uOrigin) * uScale + uPad);
}
"""

    const val BLUR = """
uniform shader uSource;
uniform float uRadius;
half4 main(float2 p) {
    half4 sum = half4(0.0);
    float weight = 0.0;
    for (int i = 0; i < 16; i++) {
        float fi = float(i);
        float r = sqrt((fi + 0.5) / 16.0);
        float a = fi * 2.399963;
        float2 o = float2(cos(a), sin(a)) * r * uRadius;
        float w = exp(-2.0 * r * r);
        half4 c = uSource.eval(p + o);
        sum += c * half(w);
        weight += w;
    }
    half4 c = sum / half(weight);
    if (c.a < half(0.01)) {
        return half4(0.0);
    }
    half3 rgb = c.rgb / max(c.a, half(0.001));
    half lum = dot(rgb, half3(0.2126, 0.7152, 0.0722));
    rgb = clamp(mix(half3(lum), rgb, half(1.5)), half3(0.0), half3(1.0));
    return half4(rgb * c.a, c.a);
}
"""

    const val PANEL = GEOMETRY + """
uniform shader uLens;
uniform float2 uCenter;
uniform float2 uHalfSize;
uniform float2 uScale;
uniform float uRadius;
uniform float uPixelScale;
uniform float4 uTint;
uniform float uHighlight;
uniform float2 uLight;
half4 main(float2 p) {
    float2 q = (p - uCenter) / uScale;
    float d = sdRR(q, uHalfSize, uRadius) * min(uScale.x, uScale.y);
    float mask = clamp(0.5 - d, 0.0, 1.0);
    if (mask <= 0.0) { return half4(0.0); }
    half4 source = uLens.eval(q + uHalfSize);
    float3 col = mix(float3(source.rgb), uTint.rgb, uTint.a);
    col = mix(col, float3(0.5) + (col - float3(0.5)) * 1.10, 0.35);
    float2 n = shapeNormal(q, uHalfSize, uRadius);
    float rim = 1.0 - smoothstep(0.0, uPixelScale, max(-d, 0.0));
    float light = 0.35 + 0.65 * pow(max(dot(n, uLight), 0.0), 2.0);
    col += float3(rim * light * uHighlight);
    return half4(float4(clamp(col, 0.0, 1.0) * mask, mask));
}
"""

    const val HISTORY_DOCK = GEOMETRY + """
uniform shader uContent;
uniform shader uOriginal;
uniform float uMorph;
uniform float2 uOrigin;
uniform float uScale;
uniform float4 uPanel;
uniform float4 uBud;
uniform float uMerge;
uniform float uPixelScale;
uniform float uDark;
float dockDistance(float2 p) {
    float2 halfSize = (uPanel.zw - uPanel.xy) * 0.5;
    float a = sdRR(p - (uPanel.xy + halfSize), halfSize, halfSize.y);
    float b = (length((p - uBud.xy) / max(uBud.zw, float2(0.01))) - 1.0) * min(uBud.z, uBud.w);
    float k = max(uMerge * 1.6, 0.001);
    float h = max(k - abs(a - b), 0.0) / k;
    return min(a, b) - h * h * k * 0.25;
}
half4 main(float2 p) {
    float e = uPixelScale * 0.5;
    float2 n = safeUnit(float2(dockDistance(p + float2(e, 0.0)) - dockDistance(p - float2(e, 0.0)),
        dockDistance(p + float2(0.0, e)) - dockDistance(p - float2(0.0, e))));
    float inside = max(-dockDistance(p), 0.0);
    float bend = (1.0 - smoothstep(0.0, 14.0 * uPixelScale, inside)) * 5.0 * uPixelScale;
    float2 q = (p + uOrigin - n * bend) * uScale;
    float2 blur = float2(uPixelScale * uScale * 1.5);
    half4 c = uContent.eval(q) * 0.4;
    c += (uContent.eval(q + float2(blur.x, 0.0)) + uContent.eval(q - float2(blur.x, 0.0))
        + uContent.eval(q + float2(0.0, blur.y)) + uContent.eval(q - float2(0.0, blur.y))) * 0.15;
    float3 tint = mix(float3(0.82, 0.86, 0.92), float3(0.30, 0.32, 0.37), uDark);
    float maternal = 1.0 - smoothstep(uPanel.z - 8.0 * uPixelScale, uBud.x, p.x);
    float3 col = mix(float3(c.rgb), tint, mix(0.14, 0.22, uDark) * maternal);
    col = mix(col, float3(0.5) + (col - float3(0.5)) * 1.10, 0.35);
    float rim = 1.0 - smoothstep(0.0, uPixelScale, inside);
    col += float3(rim * (0.10 + 0.18 * max(dot(n, float2(-0.707, -0.707)), 0.0)));
    half4 original = uOriginal.eval(p);
    float deform = smoothstep(uPanel.z - 40.0 * uPixelScale, uPanel.z, p.x) * uMorph;
    float blend = max(1.0 - float(original.a), deform);
    return half4(mix(float4(original), float4(clamp(col, 0.0, 1.0), 1.0), blend));
}
"""

    const val COMBINED = """
uniform shader uPage;
uniform shader uPanel;
uniform shader uAccentIcons;
uniform float2 uIconOffset;
half4 main(float2 p) {
    half4 base = uPage.eval(p);
    half4 panel = uPanel.eval(p);
    half4 icons = uAccentIcons.eval(p + uIconOffset);
    half4 scene = panel + base * (1.0 - panel.a);
    return icons + scene * (1.0 - icons.a);
}
"""

    const val BALL = GEOMETRY + """
uniform shader uLens;
uniform float2 uCenter;
uniform float2 uHalfSize;
uniform float2 uScale;
uniform float uRadius;
uniform float uPixelScale;
uniform float uPress;
uniform float2 uLight;
half4 main(float2 p) {
    float2 q = (p - uCenter) / uScale;
    float d = sdRR(q, uHalfSize, uRadius) * min(uScale.x, uScale.y);
    float mask = clamp(0.5 - d, 0.0, 1.0);
    if (mask <= 0.0) {
        float dist = max(d, 0.0);
        float shadow = exp(-dist / (3.0 * uPixelScale)) * 0.15 * uPress;
        shadow *= 1.0 - smoothstep(8.0 * uPixelScale, 16.0 * uPixelScale, dist);
        return half4(0.0, 0.0, 0.0, shadow);
    }
    half4 c = uLens.eval(q + uHalfSize);
    float3 col = float3(c.rgb);
    col = mix(col, float3(1.0), 0.10 * (1.0 - uPress));
    col *= 1.0 - 0.03 * uPress;
    float ins = max(-d, 0.0);
    float inner = (1.0 - smoothstep(0.0, max(8.0 * uPixelScale * uPress, 0.001), ins)) * uPress;
    col *= 1.0 - inner * 0.15;
    float2 n = safeUnit(shapeNormal(q, uHalfSize, uRadius) / uScale);
    float rim = 1.0 - smoothstep(0.0, uPixelScale, ins);
    float primary = pow(max(dot(n, uLight), 0.0), 2.0);
    float secondary = pow(max(dot(n, -uLight), 0.0), 2.0);
    col += float3(rim * (0.12 + 0.30 * primary + 0.12 * secondary) * (0.35 + 0.65 * uPress));
    return half4(float4(clamp(col, 0.0, 1.0) * mask, mask));
}
"""
}
