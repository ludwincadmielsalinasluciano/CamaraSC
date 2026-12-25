#include "PhoneSource.h"

#include <obs-module.h>

namespace camarasc::obs {

namespace {
constexpr uint32_t kReadTimeoutMs = 100;
constexpr std::chrono::milliseconds kReconnect{300};
constexpr uint64_t kNsPerUs = 1000;

uint64_t captureTimeNs(const FrameInfo& info) { return static_cast<uint64_t>(info.captureUs + info.clockOffsetUs) * kNsPerUs; }

bool isWholeNv12(const FrameInfo& info, size_t bytes) {
    return info.format == FrameFormat::Nv12 && info.width > 0 && info.stride >= info.width &&
           size_t{info.stride} * info.height * 3 / 2 == bytes;
}

bool isPcm(const FrameInfo& info, size_t bytes) {
    return info.format == FrameFormat::PcmS16 && (info.height == 1 || info.height == 2) &&
           size_t{info.width} * info.height * sizeof(int16_t) == bytes;
}
}  // namespace

PhoneSource::PhoneSource(obs_source* source) : source_(source) {
    // Mostrar cada cuadro en cuanto llega, en vez de guardar varios para suavizar.
    obs_source_set_async_unbuffered(source_, true);
    video_ = std::thread([this] { follow(bus::kProgram, Order::LatestOnly, &PhoneSource::showVideo); });
    audio_ = std::thread([this] { follow(bus::kAudio, Order::InOrder, &PhoneSource::playAudio); });
}

PhoneSource::~PhoneSource() {
    running_ = false;
    video_.join();
    audio_.join();
}

void PhoneSource::follow(const wchar_t* busName, Order order, Consume consume) {
    FrameInfo info;
    std::vector<uint8_t> data;
    while (const auto reader = connect(busName)) {
        while (running_) {
            reader->beat();
            const bool arrived =
                order == Order::LatestOnly ? reader->read(info, data, kReadTimeoutMs) : reader->readNext(info, data, kReadTimeoutMs);
            if (arrived)
                (this->*consume)(info, data);
            else if (!reader->writerIsAlive())
                break;  // Quizá el motor volvió con otra memoria.
        }
        if (running_) std::this_thread::sleep_for(kReconnect);
    }
}

std::unique_ptr<FrameBusReader> PhoneSource::connect(const wchar_t* busName) const {
    while (running_) {
        if (auto region = SharedRegion::open(busName)) return std::make_unique<FrameBusReader>(std::move(region));
        std::this_thread::sleep_for(kReconnect);
    }
    return nullptr;
}

void PhoneSource::showVideo(const FrameInfo& info, const std::vector<uint8_t>& data) {
    if (!isWholeNv12(info, data.size())) return;
    obs_source_frame frame{};
    frame.data[0] = const_cast<uint8_t*>(data.data());
    frame.data[1] = frame.data[0] + size_t{info.stride} * info.height;
    frame.linesize[0] = frame.linesize[1] = info.stride;
    frame.width = info.width;
    frame.height = info.height;
    frame.format = VIDEO_FORMAT_NV12;
    frame.timestamp = captureTimeNs(info);
    video_format_get_parameters_for_format(VIDEO_CS_709, VIDEO_RANGE_PARTIAL, frame.format, frame.color_matrix, frame.color_range_min,
                                           frame.color_range_max);
    obs_source_output_video(source_, &frame);
}

void PhoneSource::playAudio(const FrameInfo& info, const std::vector<uint8_t>& data) {
    if (!isPcm(info, data.size())) return;
    obs_source_audio audio{};
    audio.data[0] = data.data();
    audio.frames = info.width;
    audio.speakers = info.height == 1 ? SPEAKERS_MONO : SPEAKERS_STEREO;
    audio.format = AUDIO_FORMAT_16BIT;
    audio.samples_per_sec = info.stride;
    audio.timestamp = captureTimeNs(info);
    obs_source_output_audio(source_, &audio);
}

const obs_source_info& PhoneSource::info() {
    static const obs_source_info description = [] {
        obs_source_info info{};
        info.id = "camarasc_phone";
        info.type = OBS_SOURCE_TYPE_INPUT;
        info.output_flags = OBS_SOURCE_ASYNC_VIDEO | OBS_SOURCE_AUDIO | OBS_SOURCE_DO_NOT_DUPLICATE;
        info.icon_type = OBS_ICON_TYPE_CAMERA;
        info.get_name = [](void*) { return obs_module_text("PhoneSource"); };
        info.create = [](obs_data_t*, obs_source_t* source) -> void* { return new PhoneSource(source); };
        info.destroy = [](void* data) { delete static_cast<PhoneSource*>(data); };
        return info;
    }();
    return description;
}

}  // namespace camarasc::obs
