#pragma once
#include <atomic>
#include <condition_variable>
#include <deque>
#include <memory>
#include <mutex>
#include <thread>

#include <wrl/client.h>

#include "ComBase.h"
#include "FrameSupplier.h"
#include "MfExtras.h"

namespace camarasc {

/// El flujo de video de la cámara. Windows pide cuadros y este los entrega en cuanto existen.
class CameraStream final : public ComObject<IMFMediaStream2, IKsControl> {
public:
    static HRESULT create(IMFMediaSource* source, IMFStreamDescriptor* descriptor, CameraStream** stream);

    HRESULT start(IMFMediaType* type);
    HRESULT stop();
    void shutdown();

    STDMETHODIMP QueryInterface(REFIID iid, void** out) override;
    // IMFMediaEventGenerator
    STDMETHODIMP GetEvent(DWORD flags, IMFMediaEvent** event) override;
    STDMETHODIMP BeginGetEvent(IMFAsyncCallback* callback, IUnknown* state) override;
    STDMETHODIMP EndGetEvent(IMFAsyncResult* result, IMFMediaEvent** event) override;
    STDMETHODIMP QueueEvent(MediaEventType type, REFGUID extended, HRESULT status, const PROPVARIANT* value) override;
    // IMFMediaStream
    STDMETHODIMP GetMediaSource(IMFMediaSource** source) override;
    STDMETHODIMP GetStreamDescriptor(IMFStreamDescriptor** descriptor) override;
    STDMETHODIMP RequestSample(IUnknown* token) override;
    // IMFMediaStream2
    STDMETHODIMP SetStreamState(MF_STREAM_STATE state) override;
    STDMETHODIMP GetStreamState(MF_STREAM_STATE* state) override;
    // IKsControl
    STDMETHODIMP KsProperty(PKSPROPERTY, ULONG, void*, ULONG, ULONG* returned) override;
    STDMETHODIMP KsMethod(PKSMETHOD, ULONG, void*, ULONG, ULONG* returned) override;
    STDMETHODIMP KsEvent(PKSEVENT, ULONG, void*, ULONG, ULONG* returned) override;

private:
    CameraStream() = default;
    ~CameraStream() override { stopWorker(); }

    HRESULT startWorker();
    void stopWorker();
    void deliverFrames();
    /// Toma el siguiente pedido de Windows. Devuelve false si no hay ninguno por ahora.
    bool takeRequest(Microsoft::WRL::ComPtr<IUnknown>& token);
    HRESULT deliverOne(IUnknown* token);
    HRESULT makeSample(IMFSample** sample);
    HRESULT currentQueue(Microsoft::WRL::ComPtr<IMFMediaEventQueue>& queue);

    std::mutex lock_;
    IMFMediaSource* source_ = nullptr;  // Sin referencia: la fuente es dueña de este flujo.
    Microsoft::WRL::ComPtr<IMFMediaEventQueue> events_;
    Microsoft::WRL::ComPtr<IMFStreamDescriptor> descriptor_;
    Microsoft::WRL::ComPtr<IMFMediaType> type_;
    Microsoft::WRL::ComPtr<IMFVideoSampleAllocatorEx> allocator_;
    std::unique_ptr<FrameSupplier> frames_;
    LONGLONG frameDuration_ = 0;

    std::thread worker_;
    std::mutex requestsLock_;
    std::condition_variable requestsChanged_;
    std::deque<Microsoft::WRL::ComPtr<IUnknown>> requests_;
    std::atomic<bool> running_{false};
};

}  // namespace camarasc
