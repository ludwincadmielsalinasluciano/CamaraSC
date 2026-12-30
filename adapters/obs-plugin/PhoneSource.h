#pragma once
#include <atomic>
#include <chrono>
#include <memory>
#include <thread>
#include <vector>

#include "LipSync.h"
#include "framebus/FrameBus.h"

struct obs_source;
struct obs_source_info;

namespace camarasc::obs {

/// La fuente "Teléfono (CamaraSC)" de OBS. Lee la imagen y el audio que publica el motor.
class PhoneSource {
public:
    explicit PhoneSource(obs_source* source);
    ~PhoneSource();
    PhoneSource(const PhoneSource&) = delete;
    PhoneSource& operator=(const PhoneSource&) = delete;

    /// La descripción que OBS necesita para ofrecerla en su lista.
    static const obs_source_info& info();

private:
    using Consume = void (PhoneSource::*)(const FrameInfo&, const std::vector<uint8_t>&);
    enum class Order { LatestOnly, InOrder };

    void follow(const wchar_t* busName, Order order, Consume consume);
    std::unique_ptr<FrameBusReader> connect(const wchar_t* busName) const;
    void showVideo(const FrameInfo& info, const std::vector<uint8_t>& data);
    void playAudio(const FrameInfo& info, const std::vector<uint8_t>& data);

    obs_source* source_;
    LipSync lipSync_;
    std::atomic<bool> running_{true};
    std::thread video_;
    std::thread audio_;
};

}  // namespace camarasc::obs
