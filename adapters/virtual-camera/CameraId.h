#pragma once
#include <guiddef.h>

/// Identificador de la cámara virtual de CamaraSC. No cambiarlo: Windows la reconoce por él.
inline constexpr GUID kCameraClsid = {0x6b1f3c52, 0x9a0e, 0x4d37, {0xb8, 0x25, 0x4e, 0x71, 0xc3, 0x90, 0x5a, 0xd8}};
inline constexpr wchar_t kCameraClsidText[] = L"{6B1F3C52-9A0E-4D37-B825-4E71C3905AD8}";
inline constexpr wchar_t kCameraName[] = L"CamaraSC";
