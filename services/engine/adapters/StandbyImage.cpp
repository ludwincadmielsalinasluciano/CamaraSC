#include "StandbyImage.h"

#include <windows.h>

#include <vector>

namespace camarasc::engine {

namespace {
constexpr int kWidth = 1920;
constexpr int kHeight = 1080;
constexpr COLORREF kBackground = RGB(0x0B, 0x0D, 0x10);
constexpr COLORREF kTitleColor = RGB(0xE2, 0xE8, 0xF0);
constexpr COLORREF kHintColor = RGB(0x94, 0xA3, 0xB8);

void drawLine(HDC canvas, const wchar_t* text, int top, int height, int weight, COLORREF color) {
    HFONT font = CreateFontW(-height, 0, 0, 0, weight, FALSE, FALSE, FALSE, DEFAULT_CHARSET, OUT_DEFAULT_PRECIS, CLIP_DEFAULT_PRECIS,
                             ANTIALIASED_QUALITY, DEFAULT_PITCH, L"Segoe UI");
    const HGDIOBJ previous = SelectObject(canvas, font);
    SetTextColor(canvas, color);
    RECT area{0, top, kWidth, top + height * 2};
    DrawTextW(canvas, text, -1, &area, DT_CENTER | DT_SINGLELINE | DT_TOP);
    SelectObject(canvas, previous);
    DeleteObject(font);
}

std::vector<uint32_t> paint() {
    std::vector<uint32_t> pixels(size_t{kWidth} * kHeight);
    BITMAPINFO info{};
    info.bmiHeader = {sizeof(BITMAPINFOHEADER), kWidth, -kHeight, 1, 32, BI_RGB, 0, 0, 0, 0, 0};
    HDC canvas = CreateCompatibleDC(nullptr);
    void* bits = nullptr;
    HBITMAP bitmap = CreateDIBSection(canvas, &info, DIB_RGB_COLORS, &bits, nullptr, 0);
    if (bitmap) {
        const HGDIOBJ previous = SelectObject(canvas, bitmap);
        HBRUSH background = CreateSolidBrush(kBackground);
        const RECT all{0, 0, kWidth, kHeight};
        FillRect(canvas, &all, background);
        DeleteObject(background);
        SetBkMode(canvas, TRANSPARENT);
        drawLine(canvas, L"CamaraSC", 420, 96, FW_BOLD, kTitleColor);
        drawLine(canvas, L"Esperando el teléfono", 570, 44, FW_NORMAL, kHintColor);
        GdiFlush();
        const auto* source = static_cast<const uint32_t*>(bits);
        pixels.assign(source, source + pixels.size());
        SelectObject(canvas, previous);
        DeleteObject(bitmap);
    }
    DeleteDC(canvas);
    return pixels;
}
}  // namespace

Microsoft::WRL::ComPtr<ID3D11ShaderResourceView> createStandbyImage(ID3D11Device* device) {
    const auto pixels = paint();
    D3D11_TEXTURE2D_DESC description{};
    description.Width = kWidth;
    description.Height = kHeight;
    description.MipLevels = 1;
    description.ArraySize = 1;
    description.Format = DXGI_FORMAT_B8G8R8X8_UNORM;
    description.SampleDesc.Count = 1;
    description.Usage = D3D11_USAGE_IMMUTABLE;
    description.BindFlags = D3D11_BIND_SHADER_RESOURCE;
    const D3D11_SUBRESOURCE_DATA data{pixels.data(), kWidth * 4, 0};
    Microsoft::WRL::ComPtr<ID3D11Texture2D> texture;
    Microsoft::WRL::ComPtr<ID3D11ShaderResourceView> view;
    if (SUCCEEDED(device->CreateTexture2D(&description, &data, &texture))) {
        device->CreateShaderResourceView(texture.Get(), nullptr, &view);
    }
    return view;
}

}  // namespace camarasc::engine
