// La tubería por la que `link` manda el video: paquetes completos, y aviso cuando ya espera otro cuadro.

#include <windows.h>

#include <mutex>

#include "adapters/MediaPipeServer.h"
#include "testing/Check.h"

using namespace camarasc::engine;
using camarasc::protocol::PacketHeader;
using camarasc::protocol::PacketType;

namespace {
constexpr wchar_t kPipe[] = L"\\\\.\\pipe\\CamaraSC.Prueba";
constexpr int kPatienceMs = 3000;

struct Arrival {
    PacketType type;
    size_t bytes;
    bool moreVideo;
    bool operator==(const Arrival&) const = default;
};

void append(std::vector<uint8_t>& stream, PacketType type, uint32_t length) {
    const PacketHeader header{type, 0, 1, length, 0};
    const auto* bytes = reinterpret_cast<const uint8_t*>(&header);
    stream.insert(stream.end(), bytes, bytes + sizeof(header));
    stream.resize(stream.size() + length, 0x55);
}

/// Manda todo de un jalón y espera a que llegue.
std::vector<Arrival> receive(const std::vector<uint8_t>& stream, size_t packets) {
    std::mutex lock;
    std::vector<Arrival> arrived;
    const MediaPipeServer server(kPipe, [&](const PacketHeader& header, std::span<const uint8_t> payload, bool moreVideo) {
        const std::lock_guard guard(lock);
        arrived.push_back({header.type, payload.size(), moreVideo});
    });
    HANDLE pipe = INVALID_HANDLE_VALUE;
    for (int waited = 0; pipe == INVALID_HANDLE_VALUE && waited < kPatienceMs; waited += 5) {
        pipe = CreateFileW(kPipe, GENERIC_WRITE, 0, nullptr, OPEN_EXISTING, 0, nullptr);
        if (pipe == INVALID_HANDLE_VALUE) Sleep(5);
    }
    DWORD written = 0;
    CHECK(WriteFile(pipe, stream.data(), static_cast<DWORD>(stream.size()), &written, nullptr));
    for (int waited = 0; waited < kPatienceMs; waited += 5) {
        {
            const std::lock_guard guard(lock);
            if (arrived.size() >= packets) break;
        }
        Sleep(5);
    }
    CloseHandle(pipe);
    const std::lock_guard guard(lock);
    return arrived;
}
}  // namespace

CASE("el audio que espera detrás de un cuadro chico no cuenta como atraso") {
    std::vector<uint8_t> stream;
    append(stream, PacketType::VideoFrame, 300);
    for (int i = 0; i < 4; ++i) append(stream, PacketType::AudioChunk, 960);
    const auto arrived = receive(stream, 5);
    CHECK(arrived.size() == 5);
    CHECK((arrived[0] == Arrival{PacketType::VideoFrame, 300, false}));
}

CASE("otro cuadro detrás sí cuenta, aunque haya audio en medio") {
    std::vector<uint8_t> stream;
    append(stream, PacketType::VideoFrame, 60'000);
    append(stream, PacketType::AudioChunk, 960);
    append(stream, PacketType::VideoFrame, 200);
    const auto arrived = receive(stream, 3);
    CHECK(arrived.size() == 3);
    CHECK(arrived[0].moreVideo && !arrived[1].moreVideo && !arrived[2].moreVideo);
}
