#pragma once
#include <d3d11.h>
#include <wrl/client.h>

namespace camarasc::engine {

/// La imagen que sale cuando no hay teléfono: fondo oscuro de la casa y un aviso.
Microsoft::WRL::ComPtr<ID3D11ShaderResourceView> createStandbyImage(ID3D11Device* device);

}  // namespace camarasc::engine
