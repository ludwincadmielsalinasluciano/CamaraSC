#pragma once
// Lo que el motor necesita del mundo exterior. Los adaptadores lo cumplen con FFmpeg y Direct3D.

#include <cstdint>
#include <functional>
#include <span>
#include <string>
#include <vector>

#include "domain/ViewTransform.h"
#include "protocol/MediaPacket.h"

namespace camarasc::engine {

/// Un cuadro ya descomprimido. La imagen vive en la tarjeta de video hasta el siguiente cuadro.
struct DecodedFrame {
    void* texture = nullptr;  ///< ID3D11Texture2D en NV12, o nulo si está en `planes`.
    uint32_t slice = 0;
    std::span<const uint8_t> planes;  ///< NV12 en memoria, cuando descomprime el procesador.
    Size size;
    bool fullRange = false;
    bool bt601 = false;
    int64_t captureUs = 0;
};

class VideoDecoder {
public:
    virtual ~VideoDecoder() = default;
    using OnFrame = std::function<void(const DecodedFrame&)>;

    virtual bool open(const protocol::VideoConfig& config) = 0;
    virtual bool decode(std::span<const uint8_t> packet, int64_t captureUs, const OnFrame& onFrame) = 0;
    virtual std::string description() const = 0;
};

/// Arma la imagen final y la entrega en memoria, en el tamaño y formato que se pida.
class Compositor {
public:
    virtual ~Compositor() = default;
    virtual bool compose(const DecodedFrame& frame, const ViewTransform& transform, Size output) = 0;
    virtual bool composeStandby(Size output) = 0;
    /// NV12 sin relleno entre renglones.
    virtual bool readNv12(Size size, std::vector<uint8_t>& out) = 0;
    /// Pide la imagen en BGRA sin detenerse a esperarla.
    virtual bool startBgra(Size size) = 0;
    /// La última que se pidió, sin relleno entre renglones. Falso si la tarjeta de video no ha terminado.
    virtual bool takeBgra(std::vector<uint8_t>& out) = 0;
};

}  // namespace camarasc::engine
