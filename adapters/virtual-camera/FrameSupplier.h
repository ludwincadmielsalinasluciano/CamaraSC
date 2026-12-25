#pragma once
#include <cstdint>
#include <memory>
#include <vector>

#include "framebus/FrameBus.h"

namespace camarasc {

/// Trae los cuadros que prepara el motor, o una imagen oscura si el motor no está.
class FrameSupplier {
public:
    FrameSupplier(uint32_t width, uint32_t height, uint32_t fps);

    /// Espera un cuadro nuevo hasta el límite. Si no llega, se queda con el que ya tenía.
    void waitForFrame();
    /// Avisa al motor que la cámara sigue en uso aunque nadie pida cuadros en este momento.
    void keepAlive();
    /// Copia el cuadro actual en NV12, renglón por renglón.
    void copyTo(uint8_t* target, int32_t targetStride) const;

private:
    void showStandby();

    FrameRequest request_;
    std::unique_ptr<FrameBusReader> reader_;
    std::vector<uint8_t> incoming_;
    std::vector<uint8_t> current_;
};

}  // namespace camarasc
