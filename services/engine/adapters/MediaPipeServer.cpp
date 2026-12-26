#include "MediaPipeServer.h"

#include <windows.h>

#include <algorithm>
#include <array>
#include <cstring>

namespace camarasc::engine {

namespace {
constexpr DWORD kPipeBufferBytes = 4 * 1024 * 1024;
constexpr DWORD kRetryMs = 500;
constexpr DWORD kPeekBytes = 8 * 1024;

/// Una operación asíncrona con su propio aviso.
class Operation {
public:
    Operation() { overlapped.hEvent = CreateEventW(nullptr, TRUE, FALSE, nullptr); }
    ~Operation() { CloseHandle(overlapped.hEvent); }
    Operation(const Operation&) = delete;
    Operation& operator=(const Operation&) = delete;
    OVERLAPPED overlapped{};
};

HANDLE createPipe(const std::wstring& name) {
    // Primera instancia: si otro programa ya usa el nombre, falla en vez de compartirlo.
    return CreateNamedPipeW(name.c_str(), PIPE_ACCESS_INBOUND | FILE_FLAG_OVERLAPPED | FILE_FLAG_FIRST_PIPE_INSTANCE,
                            PIPE_TYPE_BYTE | PIPE_WAIT | PIPE_REJECT_REMOTE_CLIENTS, 1, 0, kPipeBufferBytes, 0, nullptr);
}

/// Mira lo que espera en la tubería sin sacarlo. Entre dos cuadros suele haber audio, que no cuenta como atraso.
bool videoIsWaiting(HANDLE pipe) {
    std::array<uint8_t, kPeekBytes> waiting{};
    DWORD seen = 0;
    if (!PeekNamedPipe(pipe, waiting.data(), kPeekBytes, &seen, nullptr, nullptr)) return false;
    protocol::PacketHeader header{};
    for (size_t at = 0; at + sizeof(header) <= seen; at += sizeof(header) + header.length) {
        std::memcpy(&header, waiting.data() + at, sizeof(header));
        if (header.type == protocol::PacketType::VideoFrame) return true;
    }
    return false;
}
}  // namespace

MediaPipeServer::MediaPipeServer(std::wstring name, OnPacket onPacket)
    : name_(std::move(name)), onPacket_(std::move(onPacket)), stop_(CreateEventW(nullptr, TRUE, FALSE, nullptr)) {
    thread_ = std::thread([this] { serve(); });
}

MediaPipeServer::~MediaPipeServer() {
    SetEvent(stop_);
    thread_.join();
    CloseHandle(stop_);
}

void MediaPipeServer::serve() {
    while (WaitForSingleObject(stop_, 0) != WAIT_OBJECT_0) {
        HANDLE pipe = createPipe(name_);
        if (pipe == INVALID_HANDLE_VALUE) {
            WaitForSingleObject(stop_, kRetryMs);
            continue;
        }
        if (waitForClient(pipe)) receive(pipe);
        CloseHandle(pipe);
    }
}

bool MediaPipeServer::waitForClient(void* pipe) const {
    Operation connecting;
    if (ConnectNamedPipe(pipe, &connecting.overlapped)) return true;
    if (GetLastError() == ERROR_PIPE_CONNECTED) return true;
    unsigned long moved = 0;
    return GetLastError() == ERROR_IO_PENDING && finish(pipe, &connecting.overlapped, moved);
}

void MediaPipeServer::receive(void* pipe) {
    protocol::PacketHeader header{};
    std::vector<uint8_t> payload;
    while (readExactly(pipe, &header, sizeof(header))) {
        if (header.length > protocol::kMaxPayloadBytes) return;
        payload.resize(header.length);
        if (!readExactly(pipe, payload.data(), payload.size())) return;
        onPacket_(header, payload, header.type == protocol::PacketType::VideoFrame && videoIsWaiting(pipe));
    }
}

bool MediaPipeServer::readExactly(void* pipe, void* target, size_t bytes) const {
    auto* cursor = static_cast<uint8_t*>(target);
    Operation reading;
    while (bytes > 0) {
        unsigned long moved = 0;
        const auto chunk = static_cast<DWORD>(std::min<size_t>(bytes, kPipeBufferBytes));
        const bool started = ReadFile(pipe, cursor, chunk, nullptr, &reading.overlapped) || GetLastError() == ERROR_IO_PENDING;
        if (!started || !finish(pipe, &reading.overlapped, moved) || moved == 0) return false;
        cursor += moved;
        bytes -= moved;
    }
    return true;
}

bool MediaPipeServer::finish(void* pipe, void* overlapped, unsigned long& moved) const {
    auto* operation = static_cast<OVERLAPPED*>(overlapped);
    const HANDLE signals[] = {operation->hEvent, stop_};
    if (WaitForMultipleObjects(2, signals, FALSE, INFINITE) != WAIT_OBJECT_0) {
        CancelIoEx(pipe, operation);
        GetOverlappedResult(pipe, operation, &moved, TRUE);
        return false;
    }
    return GetOverlappedResult(pipe, operation, &moved, FALSE);
}

}  // namespace camarasc::engine
