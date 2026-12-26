#include "BusOutputs.h"

#include <algorithm>

namespace camarasc::engine {

namespace {
constexpr uint32_t kVideoSlots = 4;
constexpr uint32_t kAudioSlots = 32;
constexpr uint32_t kPreviewSide = 960;
constexpr std::chrono::milliseconds kPreviewInterval{30};

std::unique_ptr<FrameBusWriter> createBus(const wchar_t* name, uint32_t slots, uint32_t bytes) {
    auto region = SharedRegion::create({name, slots, bytes});
    return region ? std::make_unique<FrameBusWriter>(std::move(region)) : nullptr;
}

/// El tamaño más grande con la misma forma que cabe en la vista previa.
Size previewSize(Size output) {
    const uint32_t longest = std::max(output.width, output.height);
    if (longest <= kPreviewSide) return output;
    return {output.width * kPreviewSide / longest, output.height * kPreviewSide / longest};
}

FrameInfo describe(Size size, uint32_t stride, FrameFormat format, size_t bytes, FrameTime time) {
    return {.captureUs = time.captureUs,
            .clockOffsetUs = time.clockOffsetUs,
            .width = size.width,
            .height = size.height,
            .stride = stride,
            .format = format,
            .dataBytes = static_cast<uint32_t>(bytes)};
}
}  // namespace

std::unique_ptr<BusOutputs> BusOutputs::create() {
    std::unique_ptr<BusOutputs> created(new BusOutputs());
    created->program_ = createBus(bus::kProgram, kVideoSlots, bus::kMaxVideoBytes);
    created->preview_ = createBus(bus::kPreview, kVideoSlots, bus::kMaxPreviewBytes);
    created->audio_ = createBus(bus::kAudio, kAudioSlots, bus::kMaxAudioBytes);
    return created->program_ && created->preview_ && created->audio_ ? std::move(created) : nullptr;
}

void BusOutputs::publish(Compositor& compositor, Size output, FrameTime time) {
    readySize_ = {};
    if (programInUse()) publishNv12(*program_, compositor, output, time);
    if (camera_) {
        const FrameRequest asked = camera_->request();
        publishNv12(*camera_, compositor, {asked.width, asked.height}, time);
    }
    publishPreview(compositor, output, time);
}

bool BusOutputs::publishNv12(FrameBusWriter& writer, Compositor& compositor, Size size, FrameTime time) {
    if (size.width == 0 || size.height == 0 || bus::nv12Bytes(size.width, size.height) > bus::kMaxVideoBytes) return false;
    if (size != readySize_ && !compositor.readNv12(size, video_)) return false;
    readySize_ = size;
    return writer.publish(describe(size, size.width, FrameFormat::Nv12, video_.size(), time), video_.data());
}

void BusOutputs::publishPreview(Compositor& compositor, Size output, FrameTime time) {
    if (pendingPreview_) {
        if (!compositor.takeBgra(small_)) return;
        preview_->publish(*pendingPreview_, small_.data());
        pendingPreview_.reset();
    }
    const auto now = std::chrono::steady_clock::now();
    if (!preview_->readerIsAlive() || now < nextPreview_) return;
    nextPreview_ = now + kPreviewInterval;
    const Size size = previewSize(output);
    if (compositor.startBgra(size)) {
        pendingPreview_ = describe(size, size.width * 4, FrameFormat::Bgra, size_t{size.width} * size.height * 4, time);
    }
}

void BusOutputs::publishAudio(const protocol::AudioConfig& config, std::span<const uint8_t> samples, FrameTime time) {
    const auto frames = static_cast<uint32_t>(samples.size() / (size_t{config.channels} * sizeof(int16_t)));
    audio_->publish(describe({frames, config.channels}, config.sampleRate, FrameFormat::PcmS16, samples.size(), time), samples.data());
}

void BusOutputs::beat() {
    for (auto* writer : {program_.get(), preview_.get(), audio_.get(), camera_.get()}) {
        if (writer) writer->beat();
    }
    followCamera();
}

void BusOutputs::followCamera() {
    if (camera_ && !camera_->readerIsAlive()) camera_.reset();
    if (camera_) return;
    auto region = SharedRegion::open(bus::kVirtualCamera);
    if (!region) region = SharedRegion::open(bus::kVirtualCameraLocal);
    if (!region) return;
    auto writer = std::make_unique<FrameBusWriter>(std::move(region));
    if (writer->readerIsAlive()) camera_ = std::move(writer);
}

}  // namespace camarasc::engine
