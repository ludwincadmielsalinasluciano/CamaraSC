#include "D3dCompositor.h"

#include <d3dcompiler.h>

#include <cstring>

#include "Shaders.h"
#include "StandbyImage.h"

using Microsoft::WRL::ComPtr;

namespace camarasc::engine {

namespace {
struct Constants {
    float rowX[4];
    float rowY[4];
    float luma[4];
    float chroma[4];
};

ComPtr<ID3DBlob> compile(const char* entry, const char* profile) {
    ComPtr<ID3DBlob> code;
    ComPtr<ID3DBlob> errors;
    D3DCompile(shaders::kSource, sizeof(shaders::kSource) - 1, nullptr, nullptr, nullptr, entry, profile, D3DCOMPILE_OPTIMIZATION_LEVEL3, 0,
               &code, &errors);
    return code;
}

/// Coeficientes de YUV a RGB según la norma y el rango del video.
void setColor(Constants& constants, const DecodedFrame& frame) {
    constexpr float kFull709[] = {1.5748F, 0.1873F, 0.4681F, 1.8556F};
    constexpr float kFull601[] = {1.402F, 0.344136F, 0.714136F, 1.772F};
    constexpr float kChromaStretch = 255.0F / 224.0F;
    const float* full = frame.bt601 ? kFull601 : kFull709;
    for (int i = 0; i < 4; ++i) constants.chroma[i] = full[i] * (frame.fullRange ? 1.0F : kChromaStretch);
    constants.luma[0] = frame.fullRange ? 1.0F : 255.0F / 219.0F;
    constants.luma[1] = frame.fullRange ? 0.0F : 16.0F / 255.0F;
}
}  // namespace

std::unique_ptr<D3dCompositor> D3dCompositor::create(const D3dDevice& gpu) {
    std::unique_ptr<D3dCompositor> created(new D3dCompositor(gpu));
    return created->compileShaders() && created->createFixedState() ? std::move(created) : nullptr;
}

bool D3dCompositor::compileShaders() {
    const auto vertex = compile("fullScreen", "vs_5_0");
    if (!vertex) return false;
    if (FAILED(gpu_.device->CreateVertexShader(vertex->GetBufferPointer(), vertex->GetBufferSize(), nullptr, &fullScreen_))) return false;
    const auto load = [this](const char* entry, ComPtr<ID3D11PixelShader>& shader) {
        const auto code = compile(entry, "ps_5_0");
        return code && SUCCEEDED(gpu_.device->CreatePixelShader(code->GetBufferPointer(), code->GetBufferSize(), nullptr, &shader));
    };
    return load("composeVideo", composeVideo_) && load("copyImage", copyImage_) && load("toLuma", toLuma_) && load("toChroma", toChroma_);
}

bool D3dCompositor::createFixedState() {
    D3D11_SAMPLER_DESC sampler{};
    sampler.Filter = D3D11_FILTER_MIN_MAG_MIP_LINEAR;
    sampler.AddressU = sampler.AddressV = sampler.AddressW = D3D11_TEXTURE_ADDRESS_CLAMP;
    sampler.MaxLOD = D3D11_FLOAT32_MAX;
    D3D11_BUFFER_DESC buffer{};
    buffer.ByteWidth = sizeof(Constants);
    buffer.BindFlags = D3D11_BIND_CONSTANT_BUFFER;
    return SUCCEEDED(gpu_.device->CreateSamplerState(&sampler, &sampler_)) &&
           SUCCEEDED(gpu_.device->CreateBuffer(&buffer, nullptr, &constants_));
}

bool D3dCompositor::compose(const DecodedFrame& frame, const ViewTransform& transform, Size output) {
    Size stored;
    if (!uploadFrame(frame, stored)) return false;
    writeConstants(frame, transform, stored);
    return draw(composed_, output, composeVideo_.Get(), videoLuma_.Get(), videoChroma_.Get());
}

bool D3dCompositor::composeStandby(Size output) {
    if (!standby_) standby_ = createStandbyImage(gpu_.device.Get());
    return standby_ && draw(composed_, output, copyImage_.Get(), standby_.Get());
}

bool D3dCompositor::readNv12(Size size, std::vector<uint8_t>& out) {
    if (!draw(luma_, size, toLuma_.Get(), composed_.view())) return false;
    if (!draw(chroma_, {size.width / 2, size.height / 2}, toChroma_.Get(), composed_.view())) return false;
    const size_t lumaBytes = size_t{size.width} * size.height;
    out.resize(lumaBytes * 3 / 2);
    auto* context = gpu_.context.Get();
    return luma_.startReading(gpu_.device.Get(), context) && chroma_.startReading(gpu_.device.Get(), context) &&
           luma_.finishReading(context, out.data()) && chroma_.finishReading(context, out.data() + lumaBytes);
}

bool D3dCompositor::startBgra(Size size) {
    if (!draw(preview_, size, copyImage_.Get(), composed_.view())) return false;
    if (!preview_.startReading(gpu_.device.Get(), gpu_.context.Get())) return false;
    gpu_.context->Flush();  // Que la tarjeta empiece ya: nadie va a esperarla.
    return true;
}

bool D3dCompositor::takeBgra(std::vector<uint8_t>& out) {
    out.resize(size_t{preview_.size().width} * preview_.size().height * 4);
    return preview_.finishReading(gpu_.context.Get(), out.data(), RenderTarget::Patience::OnlyIfReady);
}

bool D3dCompositor::uploadFrame(const DecodedFrame& frame, Size& stored) {
    if (!frame.texture) {
        stored = frame.size;
        if (!prepareVideoTexture(stored)) return false;
        gpu_.context->UpdateSubresource(video_.Get(), 0, nullptr, frame.planes.data(), frame.size.width, 0);
        return true;
    }
    auto* texture = static_cast<ID3D11Texture2D*>(frame.texture);
    D3D11_TEXTURE2D_DESC description{};
    texture->GetDesc(&description);
    if (description.Format != DXGI_FORMAT_NV12) return false;  // 10 bits todavía no.
    stored = {description.Width, description.Height};
    if (!prepareVideoTexture(stored)) return false;
    gpu_.context->CopySubresourceRegion(video_.Get(), 0, 0, 0, 0, texture, frame.slice, nullptr);
    return true;
}

bool D3dCompositor::prepareVideoTexture(Size size) {
    if (video_ && size == videoSize_) return true;
    videoSize_ = {};
    D3D11_TEXTURE2D_DESC description{};
    description.Width = size.width;
    description.Height = size.height;
    description.MipLevels = 1;
    description.ArraySize = 1;
    description.Format = DXGI_FORMAT_NV12;
    description.SampleDesc.Count = 1;
    description.BindFlags = D3D11_BIND_SHADER_RESOURCE;
    if (FAILED(gpu_.device->CreateTexture2D(&description, nullptr, video_.ReleaseAndGetAddressOf()))) return false;
    const auto createView = [this](DXGI_FORMAT format, ComPtr<ID3D11ShaderResourceView>& view) {
        D3D11_SHADER_RESOURCE_VIEW_DESC plane{};
        plane.Format = format;
        plane.ViewDimension = D3D11_SRV_DIMENSION_TEXTURE2D;
        plane.Texture2D.MipLevels = 1;
        return SUCCEEDED(gpu_.device->CreateShaderResourceView(video_.Get(), &plane, view.ReleaseAndGetAddressOf()));
    };
    if (!createView(DXGI_FORMAT_R8_UNORM, videoLuma_) || !createView(DXGI_FORMAT_R8G8_UNORM, videoChroma_)) return false;
    videoSize_ = size;
    return true;
}

void D3dCompositor::writeConstants(const DecodedFrame& frame, const ViewTransform& transform, Size stored) {
    // El descompresor redondea el tamaño (1080 a 1088): se usa solo la parte con imagen.
    const float usefulWidth = static_cast<float>(frame.size.width) / static_cast<float>(stored.width);
    const float usefulHeight = static_cast<float>(frame.size.height) / static_cast<float>(stored.height);
    Constants constants{
        {transform.xx, transform.xy, transform.x0, usefulWidth}, {transform.yx, transform.yy, transform.y0, usefulHeight}, {}, {}};
    setColor(constants, frame);
    gpu_.context->UpdateSubresource(constants_.Get(), 0, nullptr, &constants, 0, 0);
}

bool D3dCompositor::draw(RenderTarget& target, Size size, ID3D11PixelShader* shader, ID3D11ShaderResourceView* first,
                         ID3D11ShaderResourceView* second) {
    if (!first || !target.prepare(gpu_.device.Get(), size)) return false;
    auto* context = gpu_.context.Get();
    const D3D11_VIEWPORT area{0, 0, static_cast<float>(size.width), static_cast<float>(size.height), 0, 1};
    ID3D11RenderTargetView* output = target.target();
    ID3D11ShaderResourceView* inputs[] = {first, second};
    ID3D11ShaderResourceView* none[] = {nullptr, nullptr};
    context->OMSetRenderTargets(1, &output, nullptr);
    context->RSSetViewports(1, &area);
    context->IASetPrimitiveTopology(D3D11_PRIMITIVE_TOPOLOGY_TRIANGLELIST);
    context->VSSetShader(fullScreen_.Get(), nullptr, 0);
    context->PSSetShader(shader, nullptr, 0);
    context->PSSetConstantBuffers(0, 1, constants_.GetAddressOf());
    context->PSSetSamplers(0, 1, sampler_.GetAddressOf());
    context->PSSetShaderResources(0, 2, inputs);
    context->Draw(3, 0);
    context->PSSetShaderResources(0, 2, none);  // Una imagen no puede ser entrada y salida a la vez.
    context->OMSetRenderTargets(0, nullptr, nullptr);
    return true;
}

}  // namespace camarasc::engine
