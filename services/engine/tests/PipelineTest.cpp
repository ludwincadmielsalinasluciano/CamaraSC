// El camino completo con video real: paquetes H.264 y HEVC -> tarjeta de video -> NV12.
// Las muestras son cuatro cuadros de color: rojo, verde / azul, blanco.

#include <cstdlib>
#include <fstream>
#include <iterator>

#include "adapters/D3dCompositor.h"
#include "adapters/FfmpegDecoder.h"
#include "app/Clock.h"
#include "app/Engine.h"
#include "testing/Check.h"

using namespace camarasc::engine;
using camarasc::protocol::PacketHeader;
using camarasc::protocol::PacketType;

namespace {
constexpr uint16_t kSource = 7;
constexpr int kSampleFrames = 10;

using Bytes = std::vector<uint8_t>;

/// Separa el archivo en cuadros por su delimitador (AUD).
std::vector<Bytes> readFrames(const std::string& name, const Bytes& delimiter) {
    std::ifstream file(std::string(CSC_TEST_DATA) + "/" + name, std::ios::binary);
    const Bytes all((std::istreambuf_iterator<char>(file)), {});
    std::vector<Bytes> frames;
    auto start = std::search(all.begin(), all.end(), delimiter.begin(), delimiter.end());
    while (start != all.end()) {
        const auto end = std::search(start + 1, all.end(), delimiter.begin(), delimiter.end());
        frames.emplace_back(start, end);
        start = end;
    }
    return frames;
}

struct Color {
    int y, u, v;
    bool isLike(Color other) const {
        constexpr int kTolerance = 6;
        return std::abs(y - other.y) <= kTolerance && std::abs(u - other.u) <= kTolerance && std::abs(v - other.v) <= kTolerance;
    }
};
// BT.709, rango limitado.
constexpr Color kRed{63, 102, 240}, kGreen{173, 42, 26}, kBlue{32, 240, 118}, kWhite{235, 128, 128}, kBlack{16, 128, 128};

class CapturedOutputs final : public FrameOutputs {
public:
    void publish(Compositor& compositor, Size output, FrameTime time) override {
        size = output;
        CHECK(compositor.readNv12(output, image));
        lastTime = time;
        ++frames;
    }
    void publishAudio(const camarasc::protocol::AudioConfig&, std::span<const uint8_t> samples, FrameTime) override {
        audioBytes += samples.size();
    }
    void beat() override { ++beats; }
    bool programInUse() const override { return true; }
    bool virtualCameraInUse() const override { return false; }

    /// Color en un punto de la imagen, de 0 a 1.
    Color at(float x, float y) const {
        const auto column = static_cast<size_t>(x * static_cast<float>(size.width));
        const auto row = static_cast<size_t>(y * static_cast<float>(size.height));
        const size_t chroma = size_t{size.width} * size.height + row / 2 * size.width + column / 2 * 2;
        return {image[row * size.width + column], image[chroma], image[chroma + 1]};
    }

    Size size;
    Bytes image;
    FrameTime lastTime;
    int frames = 0;
    int beats = 0;
    size_t audioBytes = 0;
};

struct Rig {
    std::unique_ptr<D3dDevice> gpu = D3dDevice::create();
    std::unique_ptr<D3dCompositor> compositor = D3dCompositor::create(*gpu);
    FfmpegDecoder decoder{gpu->device.Get()};
    CapturedOutputs outputs;
    Engine engine{decoder, *compositor, outputs};

    void send(PacketType type, const Bytes& payload, uint8_t flags = 0, int64_t timeUs = 0, bool moreVideo = false) {
        engine.onPacket({type, flags, kSource, static_cast<uint32_t>(payload.size()), timeUs}, payload, moreVideo);
    }
    void configure(uint8_t codec, uint8_t rotation = 0) { send(PacketType::VideoConfig, {codec, 0, rotation, 0, 128, 2, 104, 1}); }
    void play(const std::vector<Bytes>& frames) {
        for (size_t i = 0; i < frames.size(); ++i) {
            send(PacketType::VideoFrame, frames[i], i == 0 ? camarasc::protocol::kKeyframeFlag : 0, static_cast<int64_t>(i) * 33'333);
        }
    }
};

const std::vector<Bytes>& h264() {
    static const auto frames = readFrames("colors.h264", {0, 0, 0, 1, 9});
    return frames;
}

Settings onAir(View view = {}) { return {.output = {1280, 720}, .view = view, .activeSource = kSource}; }
}  // namespace

CASE("H.264: cada cuadro sale en el mismo momento en que entra, con sus colores") {
    Rig rig;
    rig.engine.apply(onAir());
    rig.configure(1);
    rig.play(h264());
    CHECK(h264().size() == kSampleFrames);
    CHECK(rig.outputs.frames == kSampleFrames);
    CHECK(rig.outputs.lastTime.captureUs == 9 * 33'333);
    CHECK(rig.outputs.at(0.25F, 0.25F).isLike(kRed) && rig.outputs.at(0.75F, 0.25F).isLike(kGreen));
    CHECK(rig.outputs.at(0.25F, 0.75F).isLike(kBlue) && rig.outputs.at(0.75F, 0.75F).isLike(kWhite));
}

CASE("HEVC: sin retraso y con los mismos colores") {
    Rig rig;
    rig.engine.apply(onAir());
    rig.configure(2);
    rig.play(readFrames("colors.hevc", {0, 0, 0, 1, 0x46}));
    CHECK(rig.outputs.frames == kSampleFrames);
    CHECK(rig.outputs.at(0.25F, 0.25F).isLike(kRed) && rig.outputs.at(0.75F, 0.75F).isLike(kWhite));
}

CASE("el espejo llega a la imagen final") {
    Rig rig;
    rig.engine.apply(onAir({.mirror = true}));
    rig.configure(1);
    rig.play(h264());
    CHECK(rig.outputs.at(0.25F, 0.25F).isLike(kGreen));
}

CASE("con el teléfono de pie se ve la toma completa, entre franjas negras") {
    Rig rig;
    rig.engine.apply(onAir());
    rig.configure(1, 90);
    rig.play(h264());
    // La toma ocupa del 34 % al 66 % del ancho: se mira cerca de sus cuatro esquinas.
    CHECK(rig.outputs.at(0.37F, 0.05F).isLike(kBlue) && rig.outputs.at(0.63F, 0.05F).isLike(kRed));
    CHECK(rig.outputs.at(0.37F, 0.95F).isLike(kWhite) && rig.outputs.at(0.63F, 0.95F).isLike(kGreen));
    CHECK(rig.outputs.at(0.25F, 0.5F).isLike(kBlack) && rig.outputs.at(0.75F, 0.5F).isLike(kBlack));
}

CASE("girar el teléfono a media transmisión no corta el video") {
    Rig rig;
    rig.engine.apply(onAir());
    rig.configure(1);
    rig.send(PacketType::VideoFrame, h264()[0], camarasc::protocol::kKeyframeFlag);
    rig.configure(1, 180);
    rig.send(PacketType::VideoFrame, h264()[1]);
    CHECK(rig.outputs.frames == 2);
    CHECK(rig.outputs.at(0.25F, 0.25F).isLike(kWhite));
}

CASE("no dibuja un cuadro si detrás ya espera otro") {
    Rig rig;
    rig.engine.apply(onAir());
    rig.configure(1);
    rig.send(PacketType::VideoFrame, h264()[0], camarasc::protocol::kKeyframeFlag);
    rig.send(PacketType::VideoFrame, h264()[1], 0, 1, true);
    rig.send(PacketType::VideoFrame, h264()[2], 0, 2);
    CHECK(rig.outputs.frames == 2 && rig.outputs.lastTime.captureUs == 2);
    CHECK(rig.engine.takeStatus(nowUs()).rate.dropped == 1);
}

CASE("solo sale el teléfono elegido, y espera un cuadro completo para empezar") {
    Rig rig;
    rig.configure(1);
    rig.play(h264());
    CHECK(rig.outputs.frames == 0);
    rig.engine.apply(onAir());
    rig.send(PacketType::VideoFrame, h264()[1]);
    CHECK(rig.outputs.frames == 0);
    CHECK(rig.engine.takeStatus(nowUs()).waitingKeyframe);
    rig.send(PacketType::VideoFrame, h264()[0], camarasc::protocol::kKeyframeFlag);
    CHECK(rig.outputs.frames == 1);
}

CASE("un video roto no tumba el motor y se recupera con el siguiente cuadro completo") {
    Rig rig;
    rig.engine.apply(onAir());
    rig.configure(1);
    rig.play({Bytes(500, 0xAB), Bytes(500, 0xCD)});
    rig.play(h264());
    CHECK(rig.outputs.at(0.25F, 0.25F).isLike(kRed));
}

CASE("sin video muestra la imagen de espera, y no la repite en cada vuelta") {
    Rig rig;
    rig.engine.apply(onAir());
    const int64_t now = nowUs();
    rig.engine.tick(now);
    rig.engine.tick(now + 50'000);
    CHECK(rig.outputs.frames == 1 && rig.outputs.beats == 2);
    CHECK(rig.outputs.at(0.1F, 0.1F).isLike({27, 129, 127}));
}

CASE("el audio pasa solo si el teléfono está al aire") {
    Rig rig;
    const Bytes config{0x80, 0xBB, 0, 0, 1, 0, 16, 0};
    rig.send(PacketType::AudioConfig, config);
    rig.send(PacketType::AudioChunk, Bytes(960));
    CHECK(rig.outputs.audioBytes == 0);
    rig.engine.apply(onAir());
    rig.send(PacketType::AudioChunk, Bytes(960));
    CHECK(rig.outputs.audioBytes == 960);
}
