#include "LipSync.h"

#include <algorithm>
#include <cstdlib>

namespace camarasc::obs {

namespace {
constexpr int64_t kNsPerMs = 1'000'000;
/// Más que esto no es retraso: son relojes que todavía no se ponen de acuerdo.
constexpr int64_t kLongestDelayNs = 1000 * kNsPerMs;
/// Una diferencia menor no se nota, y corregirla cortaría el audio por nada.
constexpr int64_t kNoticeableNs = 30 * kNsPerMs;
/// OBS pega el audio al anterior si el salto es menor que esto (TS_SMOOTHING_THRESHOLD), así que lo ignoraría.
constexpr int64_t kObsNoticesNs = 70 * kNsPerMs;
constexpr size_t kEnough = 15;
}  // namespace

void LipSync::onVideo(int64_t capturedNs, int64_t shownNs) {
    const int64_t delay = shownNs - capturedNs;
    if (delay <= 0 || delay > kLongestDelayNs) return;
    const std::lock_guard guard(lock_);
    delays_[measured_ % kRemembered] = delay;
    ++measured_;
    if (measured_ >= kEnough) correct();
}

/// Con la mediana, un cuadro que se atrasó por casualidad no mueve el audio.
void LipSync::correct() {
    auto sorted = delays_;
    const size_t count = std::min(measured_, kRemembered);
    auto* const middle = sorted.data() + count / 2;
    std::nth_element(sorted.data(), middle, sorted.data() + count);
    if (std::abs(*middle - correction_) < kNoticeableNs) return;
    correction_ = *middle;
    changing_ = true;
}

std::optional<int64_t> LipSync::onAudio(int64_t capturedNs, int64_t durationNs) {
    const std::lock_guard guard(lock_);
    const int64_t wanted = capturedNs + correction_;
    const bool jumps = !playedUntil_ || std::abs(wanted - *playedUntil_) >= kObsNoticesNs;
    if (changing_ && !jumps) return std::nullopt;
    changing_ = false;
    playedUntil_ = (jumps ? wanted : *playedUntil_) + durationNs;
    return wanted;
}

}  // namespace camarasc::obs
