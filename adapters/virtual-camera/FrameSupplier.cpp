#include "FrameSupplier.h"

#include <algorithm>
#include <cstring>
#include <thread>

namespace camarasc {

namespace {
constexpr uint32_t kSlots = 3;
constexpr uint8_t kStandbyLuma = 24;
constexpr uint8_t kNeutralChroma = 128;
constexpr uint32_t kMinWaitMs = 50;

/// En el servicio de Windows la memoria es global. Si carga la cámara un programa común, solo suya.
std::shared_ptr<SharedRegion> createRegion() {
    BusSpec spec{bus::kVirtualCamera, kSlots, bus::kMaxVideoBytes};
    if (auto region = SharedRegion::create(spec, Audience::InteractiveUsers)) return region;
    spec.name = bus::kVirtualCameraLocal;
    return SharedRegion::create(spec);
}
}  // namespace

FrameSupplier::FrameSupplier(uint32_t width, uint32_t height, uint32_t fps) : request_{width, height, fps} {
    if (auto region = createRegion()) {
        reader_ = std::make_unique<FrameBusReader>(std::move(region));
        reader_->ask(request_);
    }
    showStandby();
}

void FrameSupplier::waitForFrame() {
    const uint32_t waitMs = std::max(kMinWaitMs, 2000 / std::max(request_.fps, 1U));
    if (!reader_) {
        std::this_thread::sleep_for(std::chrono::milliseconds(waitMs));
        return;
    }
    reader_->beat();
    FrameInfo info;
    if (reader_->read(info, incoming_, waitMs)) {
        const bool fits = info.format == FrameFormat::Nv12 && info.width == request_.width && info.height == request_.height &&
                          info.stride == request_.width && incoming_.size() == bus::nv12Bytes(request_.width, request_.height);
        if (fits) current_.swap(incoming_);
    } else if (!reader_->writerIsAlive()) {
        showStandby();
    }
}

void FrameSupplier::keepAlive() {
    if (reader_) reader_->beat();
}

void FrameSupplier::copyTo(uint8_t* target, int32_t targetStride) const {
    const uint32_t rows = request_.height + request_.height / 2;
    for (uint32_t row = 0; row < rows; ++row) {
        std::memcpy(target + int64_t{row} * targetStride, current_.data() + size_t{row} * request_.width, request_.width);
    }
}

void FrameSupplier::showStandby() {
    const size_t lumaBytes = size_t{request_.width} * request_.height;
    current_.assign(bus::nv12Bytes(request_.width, request_.height), kNeutralChroma);
    std::fill_n(current_.begin(), lumaBytes, kStandbyLuma);
}

}  // namespace camarasc
