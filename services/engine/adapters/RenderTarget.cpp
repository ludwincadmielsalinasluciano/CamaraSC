#include "RenderTarget.h"

#include <cstring>

namespace camarasc::engine {

bool RenderTarget::prepare(ID3D11Device* device, Size size) {
    if (texture_ && size == size_) return true;
    size_ = {};
    readable_.Reset();
    D3D11_TEXTURE2D_DESC description{};
    description.Width = size.width;
    description.Height = size.height;
    description.MipLevels = 1;
    description.ArraySize = 1;
    description.Format = format_;
    description.SampleDesc.Count = 1;
    description.BindFlags = D3D11_BIND_RENDER_TARGET | D3D11_BIND_SHADER_RESOURCE;
    if (FAILED(device->CreateTexture2D(&description, nullptr, texture_.ReleaseAndGetAddressOf()))) return false;
    if (FAILED(device->CreateRenderTargetView(texture_.Get(), nullptr, target_.ReleaseAndGetAddressOf()))) return false;
    if (FAILED(device->CreateShaderResourceView(texture_.Get(), nullptr, view_.ReleaseAndGetAddressOf()))) return false;
    size_ = size;
    return true;
}

size_t RenderTarget::rowBytes() const {
    switch (format_) {
        case DXGI_FORMAT_R8_UNORM:
            return size_.width;
        case DXGI_FORMAT_R8G8_UNORM:
            return size_t{size_.width} * 2;
        default:
            return size_t{size_.width} * 4;
    }
}

bool RenderTarget::startReading(ID3D11Device* device, ID3D11DeviceContext* context) {
    if (!readable_) {
        D3D11_TEXTURE2D_DESC description{};
        texture_->GetDesc(&description);
        description.BindFlags = 0;
        description.Usage = D3D11_USAGE_STAGING;
        description.CPUAccessFlags = D3D11_CPU_ACCESS_READ;
        if (FAILED(device->CreateTexture2D(&description, nullptr, &readable_))) return false;
    }
    context->CopyResource(readable_.Get(), texture_.Get());
    return true;
}

bool RenderTarget::finishReading(ID3D11DeviceContext* context, uint8_t* target, Patience patience) {
    D3D11_MAPPED_SUBRESOURCE mapped{};
    const UINT flags = patience == Patience::OnlyIfReady ? D3D11_MAP_FLAG_DO_NOT_WAIT : 0;
    if (!readable_ || FAILED(context->Map(readable_.Get(), 0, D3D11_MAP_READ, flags, &mapped))) return false;
    const size_t bytes = rowBytes();
    for (size_t row = 0; row < size_.height; ++row) {
        std::memcpy(target + row * bytes, static_cast<const uint8_t*>(mapped.pData) + row * mapped.RowPitch, bytes);
    }
    context->Unmap(readable_.Get(), 0);
    return true;
}

}  // namespace camarasc::engine
