#pragma once
#include <cstdint>

namespace camarasc::engine {

/// Cuadros por segundo y promedios del último periodo.
class RateMeter {
public:
    void add(double workMs, double latencyMs) {
        ++count_;
        workMs_ += workMs;
        latencyMs_ += latencyMs;
    }
    void drop() { ++dropped_; }

    struct Reading {
        double fps = 0;
        double workMs = 0;
        double latencyMs = 0;
        uint32_t dropped = 0;
    };
    /// Entrega lo medido y empieza otro periodo.
    Reading take(double elapsedMs) {
        Reading reading;
        reading.dropped = dropped_;
        if (count_ > 0 && elapsedMs > 0) reading = {count_ * 1000.0 / elapsedMs, workMs_ / count_, latencyMs_ / count_, dropped_};
        *this = {};
        return reading;
    }

private:
    uint32_t count_ = 0;
    uint32_t dropped_ = 0;
    double workMs_ = 0;
    double latencyMs_ = 0;
};

}  // namespace camarasc::engine
