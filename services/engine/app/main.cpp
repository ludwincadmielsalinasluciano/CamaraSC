// Servicio `engine`: recibe video comprimido, arma la imagen y la reparte por memoria compartida.

#include <windows.h>

#include <atomic>
#include <chrono>
#include <cstdio>
#include <filesystem>
#include <string>
#include <thread>

#include "Clock.h"
#include "Engine.h"
#include "adapters/BusOutputs.h"
#include "adapters/ControlClient.h"
#include "adapters/D3dCompositor.h"
#include "adapters/FfmpegDecoder.h"
#include "adapters/MediaPipeServer.h"
#include "adapters/StateJson.h"

namespace {
constexpr std::chrono::milliseconds kTick{50};
constexpr int64_t kReportEveryUs = 500'000;
constexpr wchar_t kMediaPipe[] = L"\\\\.\\pipe\\CamaraSC.Media";

std::filesystem::path environmentPath(const wchar_t* name) {
    std::wstring value(MAX_PATH, L'\0');
    value.resize(GetEnvironmentVariableW(name, value.data(), static_cast<DWORD>(value.size())));
    return value;
}

std::filesystem::path dataFolder() {
    const auto chosen = environmentPath(L"CAMARASC_DATA");
    return chosen.empty() ? environmentPath(L"LOCALAPPDATA") / L"CamaraSC" : chosen;
}

int fail(const char* reason) {
    std::fprintf(stderr, "engine: %s\n", reason);
    return 1;
}

int run() {
    using namespace camarasc::engine;
    const auto gpu = D3dDevice::create();
    if (!gpu) return fail("no se pudo usar la tarjeta de video");
    const auto compositor = D3dCompositor::create(*gpu);
    if (!compositor) return fail("la tarjeta de video no aceptó los programas de dibujo");
    const auto outputs = BusOutputs::create();
    if (!outputs) return fail("otra versión de CamaraSC tiene ocupada la memoria compartida");

    FfmpegDecoder decoder(gpu->device.Get());
    Engine engine(decoder, *compositor, *outputs);
    std::atomic<bool> closing{false};
    ControlClient control(dataFolder() / L"run" / L"control.json", helloMessage(), [&](const std::string& message) {
        const auto settings = parseState(message);
        if (!settings) return;
        engine.apply(*settings);
        closing = settings->closing;
    });
    const MediaPipeServer media(kMediaPipe,
                                [&](const auto& header, auto payload, bool moreVideo) { engine.onPacket(header, payload, moreVideo); });

    std::puts("engine: listo");
    std::fflush(stdout);
    int64_t nextReport = 0;
    while (!closing && !control.isOrphan()) {
        const int64_t now = nowUs();
        engine.tick(now);
        if (now >= nextReport) {
            nextReport = now + kReportEveryUs;
            control.send(toReport(engine.takeStatus(now)));
        }
        std::this_thread::sleep_for(kTick);
    }
    return 0;
}
}  // namespace

int main() {
    SetConsoleOutputCP(CP_UTF8);
    const HANDLE onlyOne = CreateMutexW(nullptr, TRUE, L"Local\\CamaraSC.Engine");
    if (GetLastError() == ERROR_ALREADY_EXISTS) return fail("ya hay uno abierto");
    const int result = run();
    CloseHandle(onlyOne);
    return result;
}
