#pragma once
#include <atomic>
#include <functional>
#include <span>
#include <string>
#include <thread>
#include <vector>

#include "protocol/MediaPacket.h"

namespace camarasc::engine {

/// Recibe de `link` los paquetes de video y audio por una tubería local.
class MediaPipeServer {
public:
    /// `backlog`: bytes que ya esperan detrás de este paquete. Sirve para saber si vamos atrasados.
    using OnPacket = std::function<void(const protocol::PacketHeader&, std::span<const uint8_t> payload, size_t backlog)>;

    MediaPipeServer(std::wstring name, OnPacket onPacket);
    ~MediaPipeServer();
    MediaPipeServer(const MediaPipeServer&) = delete;
    MediaPipeServer& operator=(const MediaPipeServer&) = delete;

private:
    void serve();
    bool waitForClient(void* pipe) const;
    void receive(void* pipe);
    bool readExactly(void* pipe, void* target, size_t bytes) const;
    /// Espera una operación en curso; falso si falló o si hay que cerrar.
    bool finish(void* pipe, void* overlapped, unsigned long& moved) const;

    std::wstring name_;
    OnPacket onPacket_;
    void* stop_;
    std::thread thread_;
};

}  // namespace camarasc::engine
