#include "CameraActivate.h"

#include <mftransform.h>

#include <new>

#include "CameraId.h"

using Microsoft::WRL::ComPtr;

namespace camarasc {

HRESULT CameraActivate::create(REFIID iid, void** out) {
    ComPtr<CameraActivate> created;
    created.Attach(new (std::nothrow) CameraActivate());
    if (!created) return E_OUTOFMEMORY;
    RETURN_IF_FAILED(MFCreateAttributes(&created->items_, 2));
    RETURN_IF_FAILED(created->SetUINT32(MF_VIRTUALCAMERA_PROVIDE_ASSOCIATED_CAMERA_SOURCES, TRUE));
    RETURN_IF_FAILED(created->SetGUID(MFT_TRANSFORM_CLSID_Attribute, kCameraClsid));
    return created->QueryInterface(iid, out);
}

STDMETHODIMP CameraActivate::QueryInterface(REFIID iid, void** out) {
    if (!out) return E_POINTER;
    if (iid == __uuidof(IUnknown) || iid == __uuidof(IMFAttributes) || iid == __uuidof(IMFActivate)) {
        return give(static_cast<IMFActivate*>(this), out);
    }
    *out = nullptr;
    return E_NOINTERFACE;
}

STDMETHODIMP CameraActivate::ActivateObject(REFIID iid, void** out) {
    if (!out) return E_POINTER;
    *out = nullptr;
    const std::lock_guard guard(lock_);
    if (!source_) RETURN_IF_FAILED(CameraSource::create(items_.Get(), &source_));
    return source_->QueryInterface(iid, out);
}

STDMETHODIMP CameraActivate::ShutdownObject() {
    ComPtr<CameraSource> source;
    {
        const std::lock_guard guard(lock_);
        source.Swap(source_);
    }
    if (source) source->Shutdown();
    return S_OK;
}

STDMETHODIMP CameraActivate::DetachObject() {
    const std::lock_guard guard(lock_);
    source_.Reset();
    return S_OK;
}

}  // namespace camarasc
