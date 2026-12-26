#pragma once
#include <d3d11.h>
#include <wrl/client.h>

#include <cstdint>

#include "domain/Settings.h"

namespace camarasc::engine {

/// Una imagen en la que la tarjeta de video dibuja y que después se puede leer o volver a usar.
class RenderTarget {
public:
    explicit RenderTarget(DXGI_FORMAT format) : format_(format) {}

    /// Crea la imagen, o la vuelve a crear si cambió el tamaño.
    bool prepare(ID3D11Device* device, Size size);
    /// Leer va en dos pasos, para pedir varias imágenes y esperar a la tarjeta de video una sola vez.
    bool startReading(ID3D11Device* device, ID3D11DeviceContext* context);
    enum class Patience { Wait, OnlyIfReady };
    /// Copia lo pedido a `target`, renglón por renglón y sin relleno. Falso si todavía no está listo.
    bool finishReading(ID3D11DeviceContext* context, uint8_t* target, Patience patience = Patience::Wait);

    ID3D11RenderTargetView* target() const { return target_.Get(); }
    ID3D11ShaderResourceView* view() const { return view_.Get(); }
    ID3D11Texture2D* texture() const { return texture_.Get(); }
    Size size() const { return size_; }

private:
    size_t rowBytes() const;

    DXGI_FORMAT format_;
    Size size_;
    Microsoft::WRL::ComPtr<ID3D11Texture2D> texture_;
    Microsoft::WRL::ComPtr<ID3D11RenderTargetView> target_;
    Microsoft::WRL::ComPtr<ID3D11ShaderResourceView> view_;
    Microsoft::WRL::ComPtr<ID3D11Texture2D> readable_;
};

}  // namespace camarasc::engine
