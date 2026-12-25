#include "CameraStream.h"

#include <new>
#include <system_error>

using Microsoft::WRL::ComPtr;

namespace camarasc {

namespace {
constexpr DWORD kPooledSamples = 10;
constexpr LONGLONG kTicksPerSecond = 10'000'000;
constexpr std::chrono::milliseconds kIdleCheck{bus::kStaleAfterMs / 4};
constexpr HRESULT kPropertyNotSupported = HRESULT_FROM_WIN32(ERROR_SET_NOT_FOUND);

/// Mantiene bloqueada la imagen de un sample mientras se escribe en ella.
class LockedImage {
public:
    explicit LockedImage(IMFMediaBuffer* buffer) {
        if (SUCCEEDED(buffer->QueryInterface(IID_PPV_ARGS(&image_)))) locked_ = image_->Lock2D(&pixels_, &stride_);
    }
    ~LockedImage() {
        if (SUCCEEDED(locked_)) image_->Unlock2D();
    }
    LockedImage(const LockedImage&) = delete;
    LockedImage& operator=(const LockedImage&) = delete;
    HRESULT status() const { return locked_; }
    BYTE* pixels() const { return pixels_; }
    LONG stride() const { return stride_; }

private:
    ComPtr<IMF2DBuffer> image_;
    HRESULT locked_ = E_NOINTERFACE;
    BYTE* pixels_ = nullptr;
    LONG stride_ = 0;
};
}  // namespace

HRESULT CameraStream::create(IMFMediaSource* source, IMFStreamDescriptor* descriptor, CameraStream** stream) {
    ComPtr<CameraStream> created;
    created.Attach(new (std::nothrow) CameraStream());
    if (!created) return E_OUTOFMEMORY;
    created->source_ = source;
    created->descriptor_ = descriptor;
    RETURN_IF_FAILED(MFCreateEventQueue(&created->events_));
    *stream = created.Detach();
    return S_OK;
}

HRESULT CameraStream::start(IMFMediaType* type) {
    stopWorker();
    UINT32 width = 0, height = 0, rate = 0, scale = 1;
    RETURN_IF_FAILED(MFGetAttributeSize(type, MF_MT_FRAME_SIZE, &width, &height));
    RETURN_IF_FAILED(MFGetAttributeRatio(type, MF_MT_FRAME_RATE, &rate, &scale));
    if (rate == 0 || scale == 0) return MF_E_INVALIDMEDIATYPE;
    {
        const std::lock_guard guard(lock_);
        if (!events_) return MF_E_SHUTDOWN;
        type_ = type;
        frameDuration_ = kTicksPerSecond * scale / rate;
        frames_ = std::make_unique<FrameSupplier>(width, height, rate / scale);
        RETURN_IF_FAILED(MFCreateVideoSampleAllocatorEx(IID_PPV_ARGS(allocator_.ReleaseAndGetAddressOf())));
        RETURN_IF_FAILED(allocator_->InitializeSampleAllocator(kPooledSamples, type));
    }
    RETURN_IF_FAILED(startWorker());
    return QueueEvent(MEStreamStarted, GUID_NULL, S_OK, nullptr);
}

HRESULT CameraStream::stop() {
    stopWorker();
    {
        const std::lock_guard guard(lock_);
        frames_.reset();
        if (allocator_) allocator_->UninitializeSampleAllocator();
        allocator_.Reset();
    }
    return QueueEvent(MEStreamStopped, GUID_NULL, S_OK, nullptr);
}

void CameraStream::shutdown() {
    stopWorker();
    const std::lock_guard guard(lock_);
    if (events_) events_->Shutdown();
    events_.Reset();
    frames_.reset();
    allocator_.Reset();
    source_ = nullptr;
}

HRESULT CameraStream::startWorker() {
    running_ = true;
    try {
        worker_ = std::thread([this] { deliverFrames(); });
    } catch (const std::system_error&) {
        running_ = false;
        return E_OUTOFMEMORY;
    }
    return S_OK;
}

void CameraStream::stopWorker() {
    {
        const std::lock_guard guard(requestsLock_);
        running_ = false;
        requests_.clear();
    }
    requestsChanged_.notify_all();
    if (worker_.joinable()) worker_.join();
}

void CameraStream::deliverFrames() {
    while (running_) {
        ComPtr<IUnknown> token;
        if (!takeRequest(token)) {
            frames_->keepAlive();
            continue;
        }
        // Primero el pedido y después el cuadro: así se entrega siempre el más reciente.
        frames_->waitForFrame();
        const HRESULT result = deliverOne(token.Get());
        if (FAILED(result)) QueueEvent(MEError, GUID_NULL, result, nullptr);
    }
}

bool CameraStream::takeRequest(ComPtr<IUnknown>& token) {
    std::unique_lock guard(requestsLock_);
    requestsChanged_.wait_for(guard, kIdleCheck, [this] { return !running_ || !requests_.empty(); });
    if (!running_ || requests_.empty()) return false;
    token = requests_.front();
    requests_.pop_front();
    return true;
}

HRESULT CameraStream::deliverOne(IUnknown* token) {
    ComPtr<IMFSample> sample;
    RETURN_IF_FAILED(makeSample(&sample));
    // El token identifica el pedido: puede venir vacío.
    if (token) RETURN_IF_FAILED(sample->SetUnknown(MFSampleExtension_Token, token));
    ComPtr<IMFMediaEventQueue> queue;
    RETURN_IF_FAILED(currentQueue(queue));
    return queue->QueueEventParamUnk(MEMediaSample, GUID_NULL, S_OK, sample.Get());
}

HRESULT CameraStream::makeSample(IMFSample** sample) {
    ComPtr<IMFSample> created;
    RETURN_IF_FAILED(allocator_->AllocateSample(&created));
    ComPtr<IMFMediaBuffer> buffer;
    RETURN_IF_FAILED(created->GetBufferByIndex(0, &buffer));
    {
        const LockedImage image(buffer.Get());
        RETURN_IF_FAILED(image.status());
        frames_->copyTo(image.pixels(), image.stride());
    }
    DWORD bytes = 0;
    RETURN_IF_FAILED(buffer->GetMaxLength(&bytes));
    RETURN_IF_FAILED(buffer->SetCurrentLength(bytes));
    RETURN_IF_FAILED(created->SetSampleTime(MFGetSystemTime()));
    RETURN_IF_FAILED(created->SetSampleDuration(frameDuration_));
    *sample = created.Detach();
    return S_OK;
}

HRESULT CameraStream::currentQueue(ComPtr<IMFMediaEventQueue>& queue) {
    const std::lock_guard guard(lock_);
    queue = events_;
    return queue ? S_OK : MF_E_SHUTDOWN;
}

STDMETHODIMP CameraStream::QueryInterface(REFIID iid, void** out) {
    if (!out) return E_POINTER;
    if (iid == __uuidof(IUnknown) || iid == __uuidof(IMFMediaEventGenerator) || iid == __uuidof(IMFMediaStream) ||
        iid == __uuidof(IMFMediaStream2)) {
        return give(static_cast<IMFMediaStream2*>(this), out);
    }
    if (iid == __uuidof(IKsControl)) return give(static_cast<IKsControl*>(this), out);
    *out = nullptr;
    return E_NOINTERFACE;
}

STDMETHODIMP CameraStream::GetEvent(DWORD flags, IMFMediaEvent** event) {
    ComPtr<IMFMediaEventQueue> queue;
    RETURN_IF_FAILED(currentQueue(queue));
    return queue->GetEvent(flags, event);  // Puede esperar: por eso va fuera del candado.
}

STDMETHODIMP CameraStream::BeginGetEvent(IMFAsyncCallback* callback, IUnknown* state) {
    ComPtr<IMFMediaEventQueue> queue;
    RETURN_IF_FAILED(currentQueue(queue));
    return queue->BeginGetEvent(callback, state);
}

STDMETHODIMP CameraStream::EndGetEvent(IMFAsyncResult* result, IMFMediaEvent** event) {
    ComPtr<IMFMediaEventQueue> queue;
    RETURN_IF_FAILED(currentQueue(queue));
    return queue->EndGetEvent(result, event);
}

STDMETHODIMP CameraStream::QueueEvent(MediaEventType type, REFGUID extended, HRESULT status, const PROPVARIANT* value) {
    ComPtr<IMFMediaEventQueue> queue;
    RETURN_IF_FAILED(currentQueue(queue));
    return queue->QueueEventParamVar(type, extended, status, value);
}

STDMETHODIMP CameraStream::GetMediaSource(IMFMediaSource** source) {
    if (!source) return E_POINTER;
    const std::lock_guard guard(lock_);
    if (!source_) return MF_E_SHUTDOWN;
    source_->AddRef();
    *source = source_;
    return S_OK;
}

STDMETHODIMP CameraStream::GetStreamDescriptor(IMFStreamDescriptor** descriptor) {
    if (!descriptor) return E_POINTER;
    const std::lock_guard guard(lock_);
    if (!events_) return MF_E_SHUTDOWN;
    return descriptor_.CopyTo(descriptor);
}

STDMETHODIMP CameraStream::RequestSample(IUnknown* token) {
    ComPtr<IMFMediaEventQueue> queue;
    RETURN_IF_FAILED(currentQueue(queue));
    {
        const std::lock_guard guard(requestsLock_);
        if (!running_) return MF_E_INVALIDREQUEST;
        requests_.emplace_back(token);
    }
    requestsChanged_.notify_one();
    return S_OK;
}

STDMETHODIMP CameraStream::SetStreamState(MF_STREAM_STATE state) {
    if (state == MF_STREAM_STATE_STOPPED) return running_ ? stop() : S_OK;
    if (state != MF_STREAM_STATE_RUNNING) return MF_E_INVALID_STATE_TRANSITION;
    ComPtr<IMFMediaType> type;
    {
        const std::lock_guard guard(lock_);
        type = type_;
    }
    if (running_) return S_OK;
    return type ? start(type.Get()) : MF_E_INVALID_STATE_TRANSITION;
}

STDMETHODIMP CameraStream::GetStreamState(MF_STREAM_STATE* state) {
    if (!state) return E_POINTER;
    *state = running_ ? MF_STREAM_STATE_RUNNING : MF_STREAM_STATE_STOPPED;
    return S_OK;
}

// La cámara no ofrece controles por aquí: los ajustes se hacen desde CamaraSC.
STDMETHODIMP CameraStream::KsProperty(PKSPROPERTY, ULONG, void*, ULONG, ULONG*) { return kPropertyNotSupported; }
STDMETHODIMP CameraStream::KsMethod(PKSMETHOD, ULONG, void*, ULONG, ULONG*) { return kPropertyNotSupported; }
STDMETHODIMP CameraStream::KsEvent(PKSEVENT, ULONG, void*, ULONG, ULONG*) { return kPropertyNotSupported; }

}  // namespace camarasc
