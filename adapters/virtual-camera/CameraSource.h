#pragma once
#include <mutex>

#include <wrl/client.h>

#include "CameraStream.h"
#include "ComBase.h"
#include "MfExtras.h"

namespace camarasc {

/// La cámara tal como la ve Windows: una fuente con un solo flujo de video.
class CameraSource final : public ComObject<IMFMediaSourceEx, IMFGetService, IKsControl> {
public:
    static HRESULT create(IMFAttributes* activation, CameraSource** source);

    STDMETHODIMP QueryInterface(REFIID iid, void** out) override;
    // IMFMediaEventGenerator
    STDMETHODIMP GetEvent(DWORD flags, IMFMediaEvent** event) override;
    STDMETHODIMP BeginGetEvent(IMFAsyncCallback* callback, IUnknown* state) override;
    STDMETHODIMP EndGetEvent(IMFAsyncResult* result, IMFMediaEvent** event) override;
    STDMETHODIMP QueueEvent(MediaEventType type, REFGUID extended, HRESULT status, const PROPVARIANT* value) override;
    // IMFMediaSource
    STDMETHODIMP GetCharacteristics(DWORD* characteristics) override;
    STDMETHODIMP CreatePresentationDescriptor(IMFPresentationDescriptor** descriptor) override;
    STDMETHODIMP Start(IMFPresentationDescriptor* descriptor, const GUID* timeFormat, const PROPVARIANT* position) override;
    STDMETHODIMP Stop() override;
    STDMETHODIMP Pause() override;
    STDMETHODIMP Shutdown() override;
    // IMFMediaSourceEx
    STDMETHODIMP GetSourceAttributes(IMFAttributes** attributes) override;
    STDMETHODIMP GetStreamAttributes(DWORD streamId, IMFAttributes** attributes) override;
    STDMETHODIMP SetD3DManager(IUnknown* manager) override;
    // IMFGetService
    STDMETHODIMP GetService(REFGUID service, REFIID iid, void** out) override;
    // IKsControl
    STDMETHODIMP KsProperty(PKSPROPERTY, ULONG, void*, ULONG, ULONG* returned) override;
    STDMETHODIMP KsMethod(PKSMETHOD, ULONG, void*, ULONG, ULONG* returned) override;
    STDMETHODIMP KsEvent(PKSEVENT, ULONG, void*, ULONG, ULONG* returned) override;

private:
    CameraSource() = default;
    ~CameraSource() override;

    HRESULT initialize(IMFAttributes* activation);
    HRESULT createStream();
    HRESULT currentQueue(Microsoft::WRL::ComPtr<IMFMediaEventQueue>& queue);
    HRESULT chosenType(IMFPresentationDescriptor* descriptor, IMFMediaType** type);
    HRESULT queueWithTime(MediaEventType type);

    std::mutex lock_;
    Microsoft::WRL::ComPtr<IMFMediaEventQueue> events_;
    Microsoft::WRL::ComPtr<IMFAttributes> attributes_;
    Microsoft::WRL::ComPtr<IMFAttributes> streamAttributes_;
    Microsoft::WRL::ComPtr<IMFPresentationDescriptor> presentation_;
    Microsoft::WRL::ComPtr<CameraStream> stream_;
    bool streamAnnounced_ = false;
};

}  // namespace camarasc
