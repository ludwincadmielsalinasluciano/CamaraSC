#pragma once
#include <array>
#include <cstddef>
#include <cstdint>
#include <mutex>
#include <optional>

namespace camarasc::obs {

/// Junta la voz con los labios. OBS muestra cada imagen en cuanto llega, unos 100 ms después de la toma, pero pone el
/// audio en la hora que se le diga: con la hora de la toma, la voz se adelanta. Aquí se mide lo que tarda la imagen y
/// se atrasa el audio lo mismo. Los tiempos son del reloj de OBS, en nanosegundos.
class LipSync {
public:
    void onVideo(int64_t capturedNs, int64_t shownNs);
    /// A qué hora debe sonar el audio. Nada si hay que callarlo para que OBS acepte una corrección.
    std::optional<int64_t> onAudio(int64_t capturedNs, int64_t durationNs);

private:
    void correct();

    static constexpr size_t kRemembered = 60;
    std::mutex lock_;
    std::array<int64_t, kRemembered> delays_{};
    size_t measured_ = 0;
    int64_t correction_ = 0;
    bool changing_ = false;
    /// Dónde termina el audio que OBS ya tiene.
    std::optional<int64_t> playedUntil_;
};

}  // namespace camarasc::obs
