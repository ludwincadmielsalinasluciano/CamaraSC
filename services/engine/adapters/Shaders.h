#pragma once
// Programas que corren en la tarjeta de video. Se compilan al arrancar.

namespace camarasc::engine::shaders {

inline constexpr char kSource[] = R"(
cbuffer Frame : register(b0) {
    float4 rowX;        // xyz: transformación; w: fracción útil del ancho
    float4 rowY;        // xyz: transformación; w: fracción útil del alto
    float4 luma;        // x: escala; y: desplazamiento
    float4 chroma;      // Cr a rojo, Cb a verde, Cr a verde, Cb a azul
};
Texture2D first : register(t0);
Texture2D second : register(t1);
SamplerState smooth : register(s0);

struct Pixel { float4 position : SV_Position; float2 uv : TEXCOORD0; };

Pixel fullScreen(uint id : SV_VertexID) {
    Pixel pixel;
    pixel.uv = float2((id << 1) & 2, id & 2);
    pixel.position = float4(pixel.uv * float2(2, -2) + float2(-1, 1), 0, 1);
    return pixel;
}

// Video del teléfono (NV12) a RGB, acomodado según la vista.
float4 composeVideo(Pixel pixel) : SV_Target {
    float2 at = float2(dot(rowX.xyz, float3(pixel.uv, 1)), dot(rowY.xyz, float3(pixel.uv, 1)));
    if (any(at < 0) || any(at > 1)) return float4(0, 0, 0, 1);
    at *= float2(rowX.w, rowY.w);
    float y = (first.Sample(smooth, at).r - luma.y) * luma.x;
    float2 c = second.Sample(smooth, at).rg - 128.0 / 255.0;
    return float4(saturate(float3(y + chroma.x * c.y, y - chroma.y * c.x - chroma.z * c.y, y + chroma.w * c.x)), 1);
}

float4 copyImage(Pixel pixel) : SV_Target { return float4(first.Sample(smooth, pixel.uv).rgb, 1); }

static const float3 kLuma709 = float3(0.2126, 0.7152, 0.0722);

float toLuma(Pixel pixel) : SV_Target {
    return (16.0 + 219.0 * dot(first.Sample(smooth, pixel.uv).rgb, kLuma709)) / 255.0;
}

float2 toChroma(Pixel pixel) : SV_Target {
    float3 color = first.Sample(smooth, pixel.uv).rgb;
    float y = dot(color, kLuma709);
    return (128.0 + 224.0 * float2((color.b - y) / 1.8556, (color.r - y) / 1.5748)) / 255.0;
}
)";

}  // namespace camarasc::engine::shaders
