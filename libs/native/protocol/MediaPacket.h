#pragma once
// Paquetes de video y audio. Contrato: contracts/phone-link.md

#include <cstdint>
#include <cstring>
#include <optional>
#include <span>
#include <vector>

namespace camarasc::protocol {

enum class PacketType : uint8_t { Json = 1, VideoConfig, VideoFrame, AudioConfig, AudioChunk, SourceGone, Clock, Ping, Pong };
enum class VideoCodec : uint8_t { H264 = 1, Hevc = 2 };

inline constexpr size_t kHeaderBytes = 16;
inline constexpr uint32_t kMaxPayloadBytes = 16 * 1024 * 1024;
inline constexpr uint8_t kKeyframeFlag = 1;

struct PacketHeader {
    PacketType type;
    uint8_t flags;
    uint16_t source;
    uint32_t length;
    int64_t timeUs;
};
static_assert(sizeof(PacketHeader) == kHeaderBytes, "La cabecera del contrato mide 16 bytes");

struct VideoConfig {
    VideoCodec codec = VideoCodec::H264;
    uint16_t rotation = 0;
    uint16_t width = 0;
    uint16_t height = 0;
    std::vector<uint8_t> parameters;
    bool hasSameStream(const VideoConfig& other) const {
        return codec == other.codec && width == other.width && height == other.height && parameters == other.parameters;
    }
};

struct AudioConfig {
    uint32_t sampleRate = 0;
    uint16_t channels = 0;
    uint16_t bits = 0;
};

/// Lee un número little-endian. El llamador ya comprobó que cabe.
template <typename Number>
Number readAt(std::span<const uint8_t> bytes, size_t offset) {
    Number value;
    std::memcpy(&value, bytes.data() + offset, sizeof(value));
    return value;
}

inline std::optional<VideoConfig> parseVideoConfig(std::span<const uint8_t> payload) {
    constexpr size_t kFixedBytes = 8;
    if (payload.size() < kFixedBytes) return std::nullopt;
    const auto codec = static_cast<VideoCodec>(payload[0]);
    if (codec != VideoCodec::H264 && codec != VideoCodec::Hevc) return std::nullopt;
    const auto parameters = payload.subspan(kFixedBytes);
    return VideoConfig{codec,
                       readAt<uint16_t>(payload, 2),
                       readAt<uint16_t>(payload, 4),
                       readAt<uint16_t>(payload, 6),
                       {parameters.begin(), parameters.end()}};
}

inline std::optional<AudioConfig> parseAudioConfig(std::span<const uint8_t> payload) {
    if (payload.size() < 8) return std::nullopt;
    const AudioConfig config{readAt<uint32_t>(payload, 0), readAt<uint16_t>(payload, 4), readAt<uint16_t>(payload, 6)};
    const bool usable = config.sampleRate > 0 && (config.channels == 1 || config.channels == 2) && config.bits == 16;
    return usable ? std::optional(config) : std::nullopt;
}

inline std::optional<int64_t> parseClock(std::span<const uint8_t> payload) {
    return payload.size() < 8 ? std::nullopt : std::optional(readAt<int64_t>(payload, 0));
}

}  // namespace camarasc::protocol
