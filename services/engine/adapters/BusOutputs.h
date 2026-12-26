#pragma once
#include <chrono>
#include <memory>
#include <optional>
#include <vector>

#include "framebus/FrameBus.h"
#include "ports/Outputs.h"

namespace camarasc::engine {

/// Publica en memoria compartida, y solo lo que alguien esté leyendo.
class BusOutputs final : public FrameOutputs {
public:
    /// Nulo si otra copia incompatible tiene tomada la memoria.
    static std::unique_ptr<BusOutputs> create();

    void publish(Compositor& compositor, Size output, FrameTime time) override;
    void publishAudio(const protocol::AudioConfig& config, std::span<const uint8_t> samples, FrameTime time) override;
    void beat() override;
    bool programInUse() const override { return program_->readerIsAlive(); }
    bool virtualCameraInUse() const override { return camera_ != nullptr; }

private:
    BusOutputs() = default;
    bool publishNv12(FrameBusWriter& writer, Compositor& compositor, Size size, FrameTime time);
    /// Va un cuadro atrás de las demás salidas: así la ventana nunca hace esperar a la transmisión.
    void publishPreview(Compositor& compositor, Size output, FrameTime time);
    void followCamera();

    std::unique_ptr<FrameBusWriter> program_;
    std::unique_ptr<FrameBusWriter> preview_;
    std::unique_ptr<FrameBusWriter> audio_;
    std::unique_ptr<FrameBusWriter> camera_;
    std::vector<uint8_t> video_;
    std::vector<uint8_t> small_;
    Size readySize_;  ///< Tamaño del NV12 que ya está en `video_` para este cuadro.
    std::chrono::steady_clock::time_point nextPreview_;
    std::optional<FrameInfo> pendingPreview_;  ///< La vista previa que se pidió y todavía no se recoge.
};

}  // namespace camarasc::engine
