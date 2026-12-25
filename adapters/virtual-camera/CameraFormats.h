#pragma once
#include <wrl/client.h>

#include <vector>

#include "MfExtras.h"

namespace camarasc::formats {

inline constexpr DWORD kStreamId = 0;

/// Los formatos que ofrece la cámara. El primero es el que usan los programas que no eligen.
HRESULT createTypes(std::vector<Microsoft::WRL::ComPtr<IMFMediaType>>& types);
/// Describe el flujo como la cámara principal de color, compartible entre programas.
HRESULT describeStream(IMFAttributes* attributes);
/// Agrupa los formatos por uso, para que nadie reciba 60 cuadros sin pedirlos.
HRESULT addProfiles(IMFAttributes* sourceAttributes);

}  // namespace camarasc::formats
