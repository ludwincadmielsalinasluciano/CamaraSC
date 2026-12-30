#pragma once
#include <map>
#include <mutex>
#include <optional>
#include <string>

#include "domain/RateMeter.h"
#include "domain/Settings.h"
#include "domain/Status.h"
#include "ports/Outputs.h"
#include "ports/Video.h"

namespace camarasc::engine {

/// Recibe paquetes del teléfono, arma la imagen y la reparte. No sabe de Windows ni de redes.
class Engine {
public:
    Engine(VideoDecoder& decoder, Compositor& compositor, FrameOutputs& outputs)
        : decoder_(decoder), compositor_(compositor), outputs_(outputs) {}

    void onPacket(const protocol::PacketHeader& header, std::span<const uint8_t> payload, bool moreVideo);
    void apply(const Settings& settings);
    /// Trabajo periódico: señales de vida e imagen de espera.
    void tick(int64_t nowUs);
    /// Lo medido desde la última vez.
    Status takeStatus(int64_t nowUs);

private:
    struct Source {
        std::optional<protocol::VideoConfig> video;
        std::optional<protocol::AudioConfig> audio;
        int64_t clockOffsetUs = 0;
    };
    void onVideoConfig(uint16_t source, std::span<const uint8_t> payload);
    void onVideoFrame(const protocol::PacketHeader& header, std::span<const uint8_t> payload, bool moreVideo);
    void onDecoded(const DecodedFrame& frame, int rotation, int64_t clockOffsetUs, int64_t startedUs);
    void restartDecoder();
    bool isActive(uint16_t source) const { return settings_.activeSource == source; }

    VideoDecoder& decoder_;
    Compositor& compositor_;
    FrameOutputs& outputs_;

    std::mutex lock_;
    Settings settings_;
    std::map<uint16_t, Source> sources_;
    bool decoderReady_ = false;
    bool waitingKeyframe_ = false;
    Size sourceSize_;
    Visible visible_;
    int64_t lastFrameUs_ = 0;
    int64_t lastStandbyUs_ = 0;
    int64_t lastStatusUs_ = 0;
    RateMeter rate_;
};

}  // namespace camarasc::engine
