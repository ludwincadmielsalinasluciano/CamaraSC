#include "Engine.h"

#include "Clock.h"

namespace camarasc::engine {

namespace {
constexpr int64_t kStandbyAfterUs = 2'000'000;
constexpr int64_t kStandbyEveryUs = 500'000;
constexpr double kUsPerMs = 1000.0;
}  // namespace

void Engine::onPacket(const protocol::PacketHeader& header, std::span<const uint8_t> payload, bool moreVideo) {
    using protocol::PacketType;
    const std::lock_guard guard(lock_);
    Source& source = sources_[header.source];
    switch (header.type) {
        case PacketType::VideoConfig:
            return onVideoConfig(header.source, payload);
        case PacketType::VideoFrame:
            return onVideoFrame(header, payload, moreVideo);
        case PacketType::AudioConfig:
            source.audio = protocol::parseAudioConfig(payload);
            return;
        case PacketType::AudioChunk:
            if (isActive(header.source) && source.audio) {
                outputs_.publishAudio(*source.audio, payload, {header.timeUs, source.clockOffsetUs});
            }
            return;
        case PacketType::Clock:
            source.clockOffsetUs = protocol::parseClock(payload).value_or(source.clockOffsetUs);
            return;
        case PacketType::SourceGone:
            sources_.erase(header.source);
            if (isActive(header.source)) restartDecoder();
            return;
        default:
            return;  // Un tipo desconocido es de una versión más nueva.
    }
}

void Engine::onVideoConfig(uint16_t source, std::span<const uint8_t> payload) {
    auto config = protocol::parseVideoConfig(payload);
    if (!config) return;
    auto& known = sources_[source].video;
    // Girar el teléfono cambia cómo se dibuja, no cómo se descomprime.
    const bool sameStream = known && known->hasSameStream(*config);
    known = std::move(config);
    if (isActive(source) && !sameStream) restartDecoder();
}

void Engine::onVideoFrame(const protocol::PacketHeader& header, std::span<const uint8_t> payload, bool moreVideo) {
    const Source& source = sources_[header.source];
    if (!isActive(header.source) || !source.video) return;
    if (!decoderReady_) decoderReady_ = decoder_.open(*source.video);
    if (waitingKeyframe_ && (header.flags & protocol::kKeyframeFlag) == 0) return;
    waitingKeyframe_ = false;

    const int64_t startedUs = nowUs();
    // Si detrás ya espera otro cuadro, este se descomprime (los siguientes lo necesitan) pero no se dibuja.
    const bool decoded = decoder_.decode(payload, header.timeUs, [&](const DecodedFrame& frame) {
        if (moreVideo)
            rate_.drop();
        else
            onDecoded(frame, source.video->rotation, source.clockOffsetUs, startedUs);
    });
    if (!decoded) waitingKeyframe_ = true;
}

void Engine::onDecoded(const DecodedFrame& frame, int rotation, int64_t clockOffsetUs, int64_t startedUs) {
    const auto transform = makeTransform(frame.size, rotation, settings_.output, settings_.view);
    if (!compositor_.compose(frame, transform, settings_.output)) return rate_.drop();
    outputs_.publish(compositor_, settings_.output, {frame.captureUs, clockOffsetUs});
    sourceSize_ = frame.size;
    visible_ = visiblePart(frame.size, rotation, settings_.output, settings_.view);
    lastFrameUs_ = nowUs();
    const int64_t latencyUs = lastFrameUs_ - (frame.captureUs + clockOffsetUs);
    rate_.add(static_cast<double>(lastFrameUs_ - startedUs) / kUsPerMs, static_cast<double>(latencyUs) / kUsPerMs);
}

void Engine::apply(const Settings& settings) {
    const std::lock_guard guard(lock_);
    const bool sourceChanged = settings.activeSource != settings_.activeSource;
    settings_ = settings;
    if (sourceChanged) restartDecoder();
}

void Engine::restartDecoder() {
    decoderReady_ = false;
    waitingKeyframe_ = settings_.activeSource.has_value();
}

void Engine::tick(int64_t now) {
    const std::lock_guard guard(lock_);
    outputs_.beat();
    const bool silent = now - lastFrameUs_ > kStandbyAfterUs;
    if (!silent || now - lastStandbyUs_ < kStandbyEveryUs) return;
    lastStandbyUs_ = now;
    sourceSize_ = {};
    visible_ = {};
    if (compositor_.composeStandby(settings_.output)) outputs_.publish(compositor_, settings_.output, {now, 0});
}

Status Engine::takeStatus(int64_t now) {
    const std::lock_guard guard(lock_);
    const double elapsedMs = static_cast<double>(now - lastStatusUs_) / kUsPerMs;
    lastStatusUs_ = now;
    return {.rate = rate_.take(elapsedMs),
            .source = sourceSize_,
            .visible = visible_,
            .decoder = decoder_.description(),
            .waitingKeyframe = waitingKeyframe_,
            .programInUse = outputs_.programInUse(),
            .virtualCameraInUse = outputs_.virtualCameraInUse()};
}

}  // namespace camarasc::engine
