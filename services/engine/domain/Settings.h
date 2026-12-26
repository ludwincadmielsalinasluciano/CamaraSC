#pragma once
#include <cstdint>
#include <optional>

namespace camarasc::engine {

/// Cómo se acomoda la imagen cuando no tiene la forma de la salida.
enum class Fit { Fill, Contain };

struct View {
    bool mirror = false;
    int rotation = 0;  ///< Grados en el sentido del reloj: 0, 90, 180 o 270.
    float zoom = 1.0F;
    float panX = 0.0F;  ///< De -1 (borde izquierdo) a 1 (derecho).
    float panY = 0.0F;
    Fit fit = Fit::Contain;
    bool operator==(const View&) const = default;
};

struct Size {
    uint32_t width = 0;
    uint32_t height = 0;
    bool operator==(const Size&) const = default;
};

/// Lo que el motor necesita saber del estado que guarda `control`.
struct Settings {
    Size output{1920, 1080};
    View view;
    std::optional<uint16_t> activeSource;
    bool closing = false;
    bool operator==(const Settings&) const = default;
};

}  // namespace camarasc::engine
