#pragma once
#include <memory>

#include "D3dDevice.h"
#include "RenderTarget.h"
#include "ports/Video.h"

namespace camarasc::engine {

/// Compone la imagen con Direct3D 11.
class D3dCompositor final : public Compositor {
public:
    /// Nulo si la tarjeta de video no acepta los programas de dibujo.
    static std::unique_ptr<D3dCompositor> create(const D3dDevice& gpu);

    bool compose(const DecodedFrame& frame, const ViewTransform& transform, Size output) override;
    bool composeStandby(Size output) override;
    bool readNv12(Size size, std::vector<uint8_t>& out) override;
    bool startBgra(Size size) override;
    bool takeBgra(std::vector<uint8_t>& out) override;

private:
    explicit D3dCompositor(const D3dDevice& gpu) : gpu_(gpu) {}
    bool compileShaders();
    bool createFixedState();
    bool uploadFrame(const DecodedFrame& frame, Size& stored);
    bool prepareVideoTexture(Size size);
    void writeConstants(const DecodedFrame& frame, const ViewTransform& transform, Size stored);
    bool draw(RenderTarget& target, Size size, ID3D11PixelShader* shader, ID3D11ShaderResourceView* first,
              ID3D11ShaderResourceView* second = nullptr);

    template <typename T>
    using ComPtr = Microsoft::WRL::ComPtr<T>;

    D3dDevice gpu_;
    ComPtr<ID3D11VertexShader> fullScreen_;
    ComPtr<ID3D11PixelShader> composeVideo_, copyImage_, toLuma_, toChroma_;
    ComPtr<ID3D11SamplerState> sampler_;
    ComPtr<ID3D11Buffer> constants_;

    ComPtr<ID3D11Texture2D> video_;
    ComPtr<ID3D11ShaderResourceView> videoLuma_, videoChroma_;
    Size videoSize_;
    ComPtr<ID3D11ShaderResourceView> standby_;

    RenderTarget composed_{DXGI_FORMAT_R8G8B8A8_UNORM};
    RenderTarget luma_{DXGI_FORMAT_R8_UNORM};
    RenderTarget chroma_{DXGI_FORMAT_R8G8_UNORM};
    RenderTarget preview_{DXGI_FORMAT_B8G8R8A8_UNORM};
};

}  // namespace camarasc::engine
