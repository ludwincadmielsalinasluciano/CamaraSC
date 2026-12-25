#pragma once
#include <atomic>
#include <cstdint>

struct obs_source_info;

/// Lo último que el plugin le entregó al OBS de mentira.
struct FakeObsState {
    const obs_source_info* source = nullptr;
    bool sizeMatches = false;
    bool unbuffered = false;
    std::atomic<uint32_t> width{0};
    std::atomic<uint32_t> height{0};
    std::atomic<int> firstLuma{-1};
    std::atomic<int> firstChroma{-1};
    std::atomic<uint64_t> videoTimeNs{0};
    std::atomic<int> videoFrames{0};
    std::atomic<uint32_t> sampleRate{0};
    std::atomic<uint64_t> audioTimeNs{0};
    std::atomic<uint32_t> audioSamples{0};
};
