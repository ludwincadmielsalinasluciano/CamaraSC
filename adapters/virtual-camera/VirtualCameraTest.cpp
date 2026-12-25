// Abre la cámara como lo haría un programa, pero sin registrarla en Windows.

#include <windows.h>
#include <mfidl.h>
#include <mfreadwrite.h>

#include <atomic>
#include <memory>
#include <thread>
#include <vector>

#include <wrl/client.h>

#include "CameraId.h"
#include "MfExtras.h"
#include "framebus/FrameBus.h"
#include "testing/Check.h"

using Microsoft::WRL::ComPtr;
using namespace camarasc;

namespace {
constexpr uint8_t kStandbyLuma = 24;

HRESULT activateCamera(ComPtr<IMFMediaSource>& source) {
    static const HMODULE library = LoadLibraryW(L"CamaraSC.VirtualCamera.dll");
    if (!library) return HRESULT_FROM_WIN32(GetLastError());
    using GetClassObject = HRESULT(WINAPI*)(REFCLSID, REFIID, void**);
    const auto getClassObject = reinterpret_cast<GetClassObject>(reinterpret_cast<void*>(GetProcAddress(library, "DllGetClassObject")));
    ComPtr<IClassFactory> factory;
    RETURN_IF_FAILED(getClassObject(kCameraClsid, IID_PPV_ARGS(&factory)));
    ComPtr<IMFActivate> activate;
    RETURN_IF_FAILED(factory->CreateInstance(nullptr, IID_PPV_ARGS(&activate)));
    return activate->ActivateObject(IID_PPV_ARGS(source.ReleaseAndGetAddressOf()));
}

struct Camera {
    ComPtr<IMFMediaSource> source;
    ComPtr<IMFSourceReader> reader;

    explicit Camera(DWORD typeIndex) {
        CHECK(SUCCEEDED(activateCamera(source)));
        CHECK(SUCCEEDED(MFCreateSourceReaderFromMediaSource(source.Get(), nullptr, &reader)));
        ComPtr<IMFMediaType> type;
        CHECK(SUCCEEDED(reader->GetNativeMediaType(0, typeIndex, &type)));
        CHECK(SUCCEEDED(reader->SetCurrentMediaType(0, nullptr, type.Get())));
    }
    ~Camera() { source->Shutdown(); }

    /// Primer valor de brillo del siguiente cuadro, o -1 si falló.
    int nextLuma() const {
        DWORD stream = 0, flags = 0;
        LONGLONG time = 0;
        ComPtr<IMFSample> sample;
        if (FAILED(reader->ReadSample(0, 0, &stream, &flags, &time, &sample)) || !sample) return -1;
        ComPtr<IMFMediaBuffer> buffer;
        BYTE* data = nullptr;
        if (FAILED(sample->ConvertToContiguousBuffer(&buffer)) || FAILED(buffer->Lock(&data, nullptr, nullptr))) return -1;
        const int luma = data[0];
        buffer->Unlock();
        return luma;
    }
};

/// Hace de motor: publica cuadros lisos del tamaño que pida la cámara.
class FakeEngine {
public:
    explicit FakeEngine(uint8_t luma) : thread_([this, luma] { run(luma); }) {}
    ~FakeEngine() {
        done_ = true;
        thread_.join();
    }

private:
    void run(uint8_t luma) const {
        while (!done_) {
            if (auto region = SharedRegion::open(bus::kVirtualCameraLocal)) {
                FrameBusWriter writer(std::move(region));
                const FrameRequest asked = writer.request();
                const std::vector<uint8_t> frame(bus::nv12Bytes(asked.width, asked.height), luma);
                const auto bytes = static_cast<uint32_t>(frame.size());
                writer.publish({.width = asked.width, .height = asked.height, .stride = asked.width, .dataBytes = bytes}, frame.data());
            }
            Sleep(10);
        }
    }
    std::atomic<bool> done_{false};
    std::thread thread_;
};
}  // namespace

CASE("ofrece 1080p a 30 como formato principal") {
    const Camera camera(0);
    ComPtr<IMFMediaType> type;
    UINT32 width = 0, height = 0, rate = 0, scale = 0;
    CHECK(SUCCEEDED(camera.reader->GetNativeMediaType(0, 0, &type)));
    MFGetAttributeSize(type.Get(), MF_MT_FRAME_SIZE, &width, &height);
    MFGetAttributeRatio(type.Get(), MF_MT_FRAME_RATE, &rate, &scale);
    CHECK(width == 1920 && height == 1080 && rate == 30 && scale == 1);
}

CASE("sin motor entrega la imagen de espera") {
    const Camera camera(1);
    CHECK(camera.nextLuma() == kStandbyLuma);
    CHECK(camera.nextLuma() == kStandbyLuma);
}

CASE("muestra lo que manda el motor y vuelve a la espera si se cae") {
    const Camera camera(1);
    constexpr uint8_t kLuma = 200;
    int luma = -1;
    {
        const FakeEngine engine(kLuma);
        for (int i = 0; i < 40 && luma != kLuma; ++i) luma = camera.nextLuma();
        CHECK(luma == kLuma);
    }
    for (int i = 0; i < 60 && luma != kStandbyLuma; ++i) luma = camera.nextLuma();
    CHECK(luma == kStandbyLuma);
    const FakeEngine again(kLuma);
    for (int i = 0; i < 40 && luma != kLuma; ++i) luma = camera.nextLuma();
    CHECK(luma == kLuma);
}

CASE("se puede abrir y cerrar muchas veces") {
    for (int i = 0; i < 10; ++i) CHECK(Camera(i % 4).nextLuma() >= 0);
}

int main() {
    // Con permisos de administrador, como en GitHub, la cámara usaría la memoria global, que es la del servicio de Windows.
    // Aquí se prueba como la abre un programa común: con ese nombre ocupado por otra cosa, usa siempre la suya.
    const HANDLE taken = CreateFileMappingW(INVALID_HANDLE_VALUE, nullptr, PAGE_READWRITE, 0, 1, bus::kVirtualCamera);
    CoInitializeEx(nullptr, COINIT_MULTITHREADED);
    MFStartup(MF_VERSION);
    const int result = camarasc::testing::runAll();
    MFShutdown();
    if (taken) CloseHandle(taken);
    return result;
}
