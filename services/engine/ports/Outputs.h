#pragma once
#include <cstdint>
#include <span>

#include "ports/Video.h"
#include "protocol/MediaPacket.h"

namespace camarasc::engine {

struct FrameTime {
    int64_t captureUs = 0;
    int64_t clockOffsetUs = 0;
};

/// A dónde va la imagen final: OBS, la cámara virtual y la ventana.
class FrameOutputs {
public:
    virtual ~FrameOutputs() = default;
    /// Entrega la imagen que acaba de armar `compositor` a quien la esté usando.
    virtual void publish(Compositor& compositor, Size output, FrameTime time) = 0;
    virtual void publishAudio(const protocol::AudioConfig& config, std::span<const uint8_t> samples, FrameTime time) = 0;
    /// Señal de vida. También revisa si alguien abrió o cerró la cámara virtual.
    virtual void beat() = 0;
    virtual bool programInUse() const = 0;
    virtual bool virtualCameraInUse() const = 0;
};

}  // namespace camarasc::engine
