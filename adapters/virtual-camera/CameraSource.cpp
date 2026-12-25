#include "CameraSource.h"

#include <new>

#include "CameraFormats.h"

using Microsoft::WRL::ComPtr;

namespace camarasc {

namespace {
constexpr HRESULT kPropertyNotSupported = HRESULT_FROM_WIN32(ERROR_SET_NOT_FOUND);
constexpr UINT32 kExtraAttributes = 4;
}  // namespace

HRESULT CameraSource::create(IMFAttributes* activation, CameraSource** source) {
    ComPtr<CameraSource> created;
    created.Attach(new (std::nothrow) CameraSource());
    if (!created) return E_OUTOFMEMORY;
    RETURN_IF_FAILED(created->initialize(activation));
    *source = created.Detach();
    return S_OK;
}

CameraSource::~CameraSource() { Shutdown(); }

HRESULT CameraSource::initialize(IMFAttributes* activation) {
    RETURN_IF_FAILED(MFCreateEventQueue(&events_));
    RETURN_IF_FAILED(MFCreateAttributes(&attributes_, kExtraAttributes));
    if (activation) RETURN_IF_FAILED(activation->CopyAllItems(attributes_.Get()));
    // Sin perfiles la cámara sirve igual; solo se pierde la separación entre 30 y 60 cuadros.
    static_cast<void>(formats::addProfiles(attributes_.Get()));
    return createStream();
}

HRESULT CameraSource::createStream() {
    std::vector<ComPtr<IMFMediaType>> types;
    RETURN_IF_FAILED(formats::createTypes(types));
    std::vector<IMFMediaType*> raw;
    raw.reserve(types.size());
    for (const auto& type : types) raw.push_back(type.Get());

    ComPtr<IMFStreamDescriptor> descriptor;
    RETURN_IF_FAILED(MFCreateStreamDescriptor(formats::kStreamId, static_cast<DWORD>(raw.size()), raw.data(), &descriptor));
    ComPtr<IMFMediaTypeHandler> handler;
    RETURN_IF_FAILED(descriptor->GetMediaTypeHandler(&handler));
    RETURN_IF_FAILED(handler->SetCurrentMediaType(raw.front()));
    RETURN_IF_FAILED(formats::describeStream(descriptor.Get()));
    RETURN_IF_FAILED(MFCreateAttributes(&streamAttributes_, kExtraAttributes));
    RETURN_IF_FAILED(formats::describeStream(streamAttributes_.Get()));

    IMFStreamDescriptor* list = descriptor.Get();
    RETURN_IF_FAILED(MFCreatePresentationDescriptor(1, &list, &presentation_));
    RETURN_IF_FAILED(presentation_->SelectStream(0));
    return CameraStream::create(this, descriptor.Get(), &stream_);
}

HRESULT CameraSource::currentQueue(ComPtr<IMFMediaEventQueue>& queue) {
    const std::lock_guard guard(lock_);
    queue = events_;
    return queue ? S_OK : MF_E_SHUTDOWN;
}

STDMETHODIMP CameraSource::QueryInterface(REFIID iid, void** out) {
    if (!out) return E_POINTER;
    if (iid == __uuidof(IUnknown) || iid == __uuidof(IMFMediaEventGenerator) || iid == __uuidof(IMFMediaSource) ||
        iid == __uuidof(IMFMediaSourceEx)) {
        return give(static_cast<IMFMediaSourceEx*>(this), out);
    }
    if (iid == __uuidof(IMFGetService)) return give(static_cast<IMFGetService*>(this), out);
    if (iid == __uuidof(IKsControl)) return give(static_cast<IKsControl*>(this), out);
    *out = nullptr;
    return E_NOINTERFACE;
}

STDMETHODIMP CameraSource::GetEvent(DWORD flags, IMFMediaEvent** event) {
    ComPtr<IMFMediaEventQueue> queue;
    RETURN_IF_FAILED(currentQueue(queue));
    return queue->GetEvent(flags, event);  // Puede esperar: por eso va fuera del candado.
}

STDMETHODIMP CameraSource::BeginGetEvent(IMFAsyncCallback* callback, IUnknown* state) {
    ComPtr<IMFMediaEventQueue> queue;
    RETURN_IF_FAILED(currentQueue(queue));
    return queue->BeginGetEvent(callback, state);
}

STDMETHODIMP CameraSource::EndGetEvent(IMFAsyncResult* result, IMFMediaEvent** event) {
    ComPtr<IMFMediaEventQueue> queue;
    RETURN_IF_FAILED(currentQueue(queue));
    return queue->EndGetEvent(result, event);
}

STDMETHODIMP CameraSource::QueueEvent(MediaEventType type, REFGUID extended, HRESULT status, const PROPVARIANT* value) {
    ComPtr<IMFMediaEventQueue> queue;
    RETURN_IF_FAILED(currentQueue(queue));
    return queue->QueueEventParamVar(type, extended, status, value);
}

STDMETHODIMP CameraSource::GetCharacteristics(DWORD* characteristics) {
    if (!characteristics) return E_POINTER;
    ComPtr<IMFMediaEventQueue> queue;
    RETURN_IF_FAILED(currentQueue(queue));
    *characteristics = MFMEDIASOURCE_IS_LIVE;
    return S_OK;
}

STDMETHODIMP CameraSource::CreatePresentationDescriptor(IMFPresentationDescriptor** descriptor) {
    if (!descriptor) return E_POINTER;
    const std::lock_guard guard(lock_);
    return events_ ? presentation_->Clone(descriptor) : MF_E_SHUTDOWN;
}

HRESULT CameraSource::chosenType(IMFPresentationDescriptor* descriptor, IMFMediaType** type) {
    BOOL selected = FALSE;
    ComPtr<IMFStreamDescriptor> stream;
    RETURN_IF_FAILED(descriptor->GetStreamDescriptorByIndex(0, &selected, &stream));
    if (!selected) return MF_E_INVALIDREQUEST;
    ComPtr<IMFMediaTypeHandler> handler;
    RETURN_IF_FAILED(stream->GetMediaTypeHandler(&handler));
    return handler->GetCurrentMediaType(type);
}

HRESULT CameraSource::queueWithTime(MediaEventType type) {
    PROPVARIANT now{};
    now.vt = VT_I8;
    now.hVal.QuadPart = MFGetSystemTime();
    return QueueEvent(type, GUID_NULL, S_OK, &now);
}

STDMETHODIMP CameraSource::Start(IMFPresentationDescriptor* descriptor, const GUID* timeFormat, const PROPVARIANT* position) {
    if (!descriptor || !position) return E_INVALIDARG;
    if (timeFormat && *timeFormat != GUID_NULL) return MF_E_UNSUPPORTED_TIME_FORMAT;
    ComPtr<IMFMediaEventQueue> queue;
    RETURN_IF_FAILED(currentQueue(queue));
    ComPtr<IMFMediaType> type;
    RETURN_IF_FAILED(chosenType(descriptor, &type));

    const MediaEventType announcement = streamAnnounced_ ? MEUpdatedStream : MENewStream;
    streamAnnounced_ = true;
    RETURN_IF_FAILED(queue->QueueEventParamUnk(announcement, GUID_NULL, S_OK, static_cast<IMFMediaStream2*>(stream_.Get())));
    RETURN_IF_FAILED(queueWithTime(MESourceStarted));
    return stream_->start(type.Get());
}

STDMETHODIMP CameraSource::Stop() {
    ComPtr<IMFMediaEventQueue> queue;
    RETURN_IF_FAILED(currentQueue(queue));
    RETURN_IF_FAILED(stream_->stop());
    return queueWithTime(MESourceStopped);
}

STDMETHODIMP CameraSource::Pause() { return MF_E_INVALID_STATE_TRANSITION; }

STDMETHODIMP CameraSource::Shutdown() {
    ComPtr<CameraStream> stream;
    {
        const std::lock_guard guard(lock_);
        if (!events_) return MF_E_SHUTDOWN;
        events_->Shutdown();
        events_.Reset();
        stream.Swap(stream_);
    }
    if (stream) stream->shutdown();
    return S_OK;
}

STDMETHODIMP CameraSource::GetSourceAttributes(IMFAttributes** attributes) {
    if (!attributes) return E_POINTER;
    const std::lock_guard guard(lock_);
    return events_ ? attributes_.CopyTo(attributes) : MF_E_SHUTDOWN;
}

STDMETHODIMP CameraSource::GetStreamAttributes(DWORD streamId, IMFAttributes** attributes) {
    if (!attributes) return E_POINTER;
    if (streamId != formats::kStreamId) return MF_E_INVALIDSTREAMNUMBER;
    const std::lock_guard guard(lock_);
    return events_ ? streamAttributes_.CopyTo(attributes) : MF_E_SHUTDOWN;
}

// Los cuadros llegan por memoria compartida, así que no hace falta la tarjeta de video.
STDMETHODIMP CameraSource::SetD3DManager(IUnknown*) { return S_OK; }
STDMETHODIMP CameraSource::GetService(REFGUID, REFIID, void** out) {
    if (out) *out = nullptr;
    return MF_E_UNSUPPORTED_SERVICE;
}
STDMETHODIMP CameraSource::KsProperty(PKSPROPERTY, ULONG, void*, ULONG, ULONG*) { return kPropertyNotSupported; }
STDMETHODIMP CameraSource::KsMethod(PKSMETHOD, ULONG, void*, ULONG, ULONG*) { return kPropertyNotSupported; }
STDMETHODIMP CameraSource::KsEvent(PKSEVENT, ULONG, void*, ULONG, ULONG*) { return kPropertyNotSupported; }

}  // namespace camarasc
