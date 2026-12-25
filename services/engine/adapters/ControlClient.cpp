#include "ControlClient.h"

#include <windows.h>
#include <winhttp.h>

#include <chrono>
#include <fstream>
#include <nlohmann/json.hpp>
#include <optional>
#include <vector>

namespace camarasc::engine {

namespace {
constexpr std::chrono::milliseconds kRetry{300};
constexpr std::chrono::seconds kAloneLimit{10};
constexpr size_t kReceiveBytes = 65'536;

struct CloseInternet {
    void operator()(void* handle) const { WinHttpCloseHandle(handle); }
};
using Internet = std::unique_ptr<void, CloseInternet>;

struct Address {
    INTERNET_PORT port;
    std::wstring path;
};

std::optional<Address> readAddress(const std::filesystem::path& file) {
    std::ifstream input(file);
    const auto json = nlohmann::json::parse(input, nullptr, false);
    if (!json.is_object() || !json.contains("port") || !json["port"].is_number_unsigned()) return std::nullopt;
    const std::string token = json.value("token", "");
    return Address{json["port"].get<INTERNET_PORT>(), L"/?token=" + std::wstring(token.begin(), token.end())};
}

/// La sesión vive mientras viva el programa: es solo configuración.
HINTERNET session() {
    static const Internet opened(WinHttpOpen(L"CamaraSC", WINHTTP_ACCESS_TYPE_NO_PROXY, nullptr, nullptr, 0));
    return opened.get();
}
}  // namespace

ControlClient::ControlClient(std::filesystem::path runFile, std::string greeting, OnMessage onMessage)
    : runFile_(std::move(runFile)), greeting_(std::move(greeting)), onMessage_(std::move(onMessage)) {
    thread_ = std::thread([this] { run(); });
}

ControlClient::~ControlClient() {
    stopping_ = true;
    {
        const std::lock_guard guard(lock_);
        if (socket_) WinHttpWebSocketShutdown(socket_, WINHTTP_WEB_SOCKET_SUCCESS_CLOSE_STATUS, nullptr, 0);
    }
    thread_.join();
}

void ControlClient::send(const std::string& json) {
    const std::lock_guard guard(lock_);
    if (!socket_) return;
    WinHttpWebSocketSend(socket_, WINHTTP_WEB_SOCKET_UTF8_MESSAGE_BUFFER_TYPE, const_cast<char*>(json.data()),
                         static_cast<DWORD>(json.size()));
}

bool ControlClient::isOrphan() const {
    if (connected_) return false;
    return replaced_ || std::chrono::steady_clock::now() - lastSeen_.load() > kAloneLimit;
}

void ControlClient::run() {
    while (!stopping_) {
        if (const Internet socket(connect()); socket) {
            {
                const std::lock_guard guard(lock_);
                socket_ = socket.get();
            }
            connected_ = true;
            send(greeting_);
            listen(socket.get());
            lastSeen_ = std::chrono::steady_clock::now();
            connected_ = false;
            const std::lock_guard guard(lock_);
            socket_ = nullptr;
        }
        if (!stopping_) std::this_thread::sleep_for(kRetry);
    }
}

void* ControlClient::connect() {
    const auto address = readAddress(runFile_);
    if (!address) return nullptr;
    if (owner_.empty()) owner_ = address->path;  // La clave cambia en cada arranque de `control`.
    replaced_ = address->path != owner_;
    if (replaced_) return nullptr;
    const Internet host(WinHttpConnect(session(), L"127.0.0.1", address->port, 0));
    if (!host) return nullptr;
    const Internet request(WinHttpOpenRequest(host.get(), L"GET", address->path.c_str(), nullptr, nullptr, nullptr, 0));
    if (!request || !WinHttpSetOption(request.get(), WINHTTP_OPTION_UPGRADE_TO_WEB_SOCKET, nullptr, 0)) return nullptr;
    if (!WinHttpSendRequest(request.get(), nullptr, 0, nullptr, 0, 0, 0)) return nullptr;
    if (!WinHttpReceiveResponse(request.get(), nullptr)) return nullptr;
    void* socket = WinHttpWebSocketCompleteUpgrade(request.get(), 0);
    // Sin mensajes no es un error: `control` solo habla cuando algo cambia.
    DWORD forever = 0;
    if (socket) WinHttpSetOption(socket, WINHTTP_OPTION_RECEIVE_TIMEOUT, &forever, sizeof(forever));
    return socket;
}

void ControlClient::listen(void* socket) {
    std::vector<char> buffer(kReceiveBytes);
    std::string message;
    while (!stopping_) {
        DWORD received = 0;
        WINHTTP_WEB_SOCKET_BUFFER_TYPE type{};
        if (WinHttpWebSocketReceive(socket, buffer.data(), static_cast<DWORD>(buffer.size()), &received, &type) != NO_ERROR) return;
        if (type == WINHTTP_WEB_SOCKET_CLOSE_BUFFER_TYPE) return;
        message.append(buffer.data(), received);
        if (type != WINHTTP_WEB_SOCKET_UTF8_MESSAGE_BUFFER_TYPE) continue;
        onMessage_(message);
        message.clear();
    }
}

}  // namespace camarasc::engine
