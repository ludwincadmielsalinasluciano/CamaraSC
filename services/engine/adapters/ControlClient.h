#pragma once
#include <atomic>
#include <chrono>
#include <filesystem>
#include <functional>
#include <mutex>
#include <string>
#include <thread>

namespace camarasc::engine {

/// Conexión con el `control` que abrió este programa. Si se corta, vuelve a intentarlo sola, pero nunca con otro:
/// ese no sabría que este existe y abriría uno repetido.
class ControlClient {
public:
    using OnMessage = std::function<void(const std::string& json)>;

    /// `greeting` se manda al conectar; `runFile` dice en qué puerto está `control`.
    ControlClient(std::filesystem::path runFile, std::string greeting, OnMessage onMessage);
    ~ControlClient();
    ControlClient(const ControlClient&) = delete;
    ControlClient& operator=(const ControlClient&) = delete;

    /// Se pierde si no hay conexión: los informes viejos no sirven.
    void send(const std::string& json);
    /// Quien abrió este programa ya no está. Hay que irse, para que el nuevo `control` lo vuelva a abrir.
    bool isOrphan() const;

private:
    void run();
    void* connect();
    void listen(void* socket);

    std::filesystem::path runFile_;
    std::string greeting_;
    OnMessage onMessage_;
    std::atomic<bool> stopping_{false};
    std::atomic<bool> connected_{false};
    std::atomic<bool> replaced_{false};
    std::wstring owner_;
    std::atomic<std::chrono::steady_clock::time_point> lastSeen_{std::chrono::steady_clock::now()};
    std::mutex lock_;
    void* socket_ = nullptr;
    std::thread thread_;
};

}  // namespace camarasc::engine
