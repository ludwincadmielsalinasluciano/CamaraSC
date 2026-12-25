#include "D3dDevice.h"

#include <d3d10.h>

namespace camarasc::engine {

namespace {
HRESULT tryCreate(D3D_DRIVER_TYPE type, UINT flags, D3dDevice& out) {
    constexpr D3D_FEATURE_LEVEL kLevels[] = {D3D_FEATURE_LEVEL_11_1, D3D_FEATURE_LEVEL_11_0};
    return D3D11CreateDevice(nullptr, type, nullptr, flags, kLevels, 2, D3D11_SDK_VERSION, out.device.ReleaseAndGetAddressOf(), nullptr,
                             out.context.ReleaseAndGetAddressOf());
}
}  // namespace

std::unique_ptr<D3dDevice> D3dDevice::create() {
    auto created = std::make_unique<D3dDevice>();
    constexpr UINT kVideo = D3D11_CREATE_DEVICE_VIDEO_SUPPORT | D3D11_CREATE_DEVICE_BGRA_SUPPORT;
    HRESULT result = tryCreate(D3D_DRIVER_TYPE_HARDWARE, kVideo, *created);
    if (FAILED(result)) result = tryCreate(D3D_DRIVER_TYPE_HARDWARE, 0, *created);
    if (FAILED(result)) result = tryCreate(D3D_DRIVER_TYPE_WARP, 0, *created);
    if (FAILED(result)) return nullptr;
    Microsoft::WRL::ComPtr<ID3D10Multithread> shared;
    if (SUCCEEDED(created->device.As(&shared))) shared->SetMultithreadProtected(TRUE);
    return created;
}

}  // namespace camarasc::engine
