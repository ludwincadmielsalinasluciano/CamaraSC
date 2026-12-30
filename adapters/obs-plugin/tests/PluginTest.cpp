#include <windows.h>

#include <algorithm>
#include <functional>
#include <numeric>
#include <vector>

#include <obs-module.h>

#include "FakeObs.h"
#include "framebus/FrameBus.h"
#include "testing/Check.h"

using namespace camarasc;

namespace {
template <typename Function>
Function find(HMODULE library, const char* name) {
    return reinterpret_cast<Function>(reinterpret_cast<void*>(GetProcAddress(library, name)));
}

FakeObsState& loadPlugin() {
    static FakeObsState& state = [&]() -> FakeObsState& {
        const HMODULE plugin = LoadLibraryW(L"camarasc.dll");
        CHECK(plugin != nullptr);
        CHECK(find<bool (*)()>(plugin, "obs_module_load")());
        CHECK(find<uint32_t (*)()>(plugin, "obs_module_ver")() == LIBOBS_API_VER);
        return *find<FakeObsState* (*)()>(GetModuleHandleW(L"obs.dll"), "fake_obs_state")();
    }();
    return state;
}

bool eventually(const std::function<bool()>& condition) {
    constexpr int kAttempts = 300;
    for (int i = 0; i < kAttempts && !condition(); ++i) Sleep(10);
    return condition();
}

/// La fuente abierta, como cuando el usuario la agrega a una escena.
struct OpenSource {
    explicit OpenSource(const obs_source_info& description) : info(description), data(info.create(nullptr, nullptr)) {}
    ~OpenSource() { info.destroy(data); }
    const obs_source_info& info;
    void* data;
};
}  // namespace

CASE("OBS reconoce la fuente de video y audio") {
    const auto& state = loadPlugin();
    CHECK(state.sizeMatches);
    CHECK((state.source->output_flags & OBS_SOURCE_ASYNC_VIDEO) == OBS_SOURCE_ASYNC_VIDEO);
    CHECK((state.source->output_flags & OBS_SOURCE_AUDIO) != 0);
}

CASE("se abre sin motor y muestra la imagen cuando el motor llega") {
    auto& state = loadPlugin();
    const OpenSource source(*state.source);
    CHECK(state.unbuffered);
    Sleep(100);
    CHECK(state.videoFrames == 0);

    FrameBusWriter writer(SharedRegion::create({bus::kProgram, 4, bus::kMaxVideoBytes}));
    CHECK(eventually([&] { return writer.readerIsAlive(); }));
    std::vector<uint8_t> frame(bus::nv12Bytes(640, 360), 90);
    std::fill(frame.begin() + 640 * 360, frame.end(), uint8_t{120});
    writer.publish({.captureUs = 1000,
                    .clockOffsetUs = 500,
                    .width = 640,
                    .height = 360,
                    .stride = 640,
                    .dataBytes = static_cast<uint32_t>(frame.size())},
                   frame.data());
    CHECK(eventually([&] { return state.videoFrames == 1; }));
    CHECK(state.width == 640 && state.height == 360 && state.firstLuma == 90 && state.firstChroma == 120);
    CHECK(state.videoTimeNs == 1'500'000);
}

CASE("no entrega a OBS un cuadro con medidas que no cuadran") {
    auto& state = loadPlugin();
    const OpenSource source(*state.source);
    FrameBusWriter writer(SharedRegion::create({bus::kProgram, 4, bus::kMaxVideoBytes}));
    const int before = state.videoFrames;
    const std::vector<uint8_t> frame(100);
    writer.publish({.width = 1920, .height = 1080, .stride = 1920, .dataBytes = 100}, frame.data());
    Sleep(500);
    CHECK(state.videoFrames == before);
}

CASE("el audio llega completo y en orden") {
    auto& state = loadPlugin();
    const OpenSource source(*state.source);
    FrameBusWriter writer(SharedRegion::create({bus::kAudio, 32, bus::kMaxAudioBytes}));
    CHECK(eventually([&] { return writer.readerIsAlive(); }));
    const std::vector<uint8_t> samples(960);
    for (int i = 0; i < 50; ++i) {
        writer.publish(
            {.captureUs = i * 10'000, .width = 480, .height = 1, .stride = 48000, .format = FrameFormat::PcmS16, .dataBytes = 960},
            samples.data());
        Sleep(2);
    }
    CHECK(eventually([&] { return state.audioSamples == 50 * 480; }));
    CHECK(state.sampleRate == 48000 && state.audioTimeNs == 490'000'000);
}

CASE("el audio espera a la imagen, que tarda más") {
    auto& state = loadPlugin();
    const OpenSource source(*state.source);
    FrameBusWriter video(SharedRegion::create({bus::kProgram, 4, bus::kMaxVideoBytes}));
    FrameBusWriter audio(SharedRegion::create({bus::kAudio, 32, bus::kMaxAudioBytes}));
    CHECK(eventually([&] { return video.readerIsAlive() && audio.readerIsAlive(); }));
    const auto nowUs = [] {
        return std::chrono::duration_cast<std::chrono::microseconds>(std::chrono::steady_clock::now().time_since_epoch()).count();
    };
    constexpr int64_t kOffsetUs = 7;
    const std::vector<uint8_t> frame(bus::nv12Bytes(160, 90));
    const std::vector<uint8_t> samples(960);
    int64_t capturedUs = 0;
    for (int i = 0; i < 60; ++i) {
        capturedUs = nowUs();
        video.publish({.captureUs = capturedUs - 100'000 - kOffsetUs,
                       .clockOffsetUs = kOffsetUs,
                       .width = 160,
                       .height = 90,
                       .stride = 160,
                       .dataBytes = static_cast<uint32_t>(frame.size())},
                      frame.data());
        audio.publish({.captureUs = capturedUs - kOffsetUs,
                       .clockOffsetUs = kOffsetUs,
                       .width = 480,
                       .height = 1,
                       .stride = 48000,
                       .format = FrameFormat::PcmS16,
                       .dataBytes = 960},
                      samples.data());
        Sleep(10);
    }
    Sleep(100);
    const auto lateMs = (static_cast<int64_t>(state.audioTimeNs) - capturedUs * 1000) / 1'000'000;
    CHECK(lateMs >= 95 && lateMs <= 125);
}

int main() { return camarasc::testing::runAll(); }
