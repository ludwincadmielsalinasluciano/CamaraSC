#pragma once
#include <d3d11.h>
#include <wrl/client.h>

#include <memory>

namespace camarasc::engine {

/// La tarjeta de video. La comparten el descompresor y el compositor.
struct D3dDevice {
    Microsoft::WRL::ComPtr<ID3D11Device> device;
    Microsoft::WRL::ComPtr<ID3D11DeviceContext> context;

    /// Usa la tarjeta de video; si no hay, dibuja con el procesador. Nulo si nada funciona.
    static std::unique_ptr<D3dDevice> create();
};

}  // namespace camarasc::engine
