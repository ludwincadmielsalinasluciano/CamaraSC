#pragma once
// Memoria compartida de cuadros. Contrato: contracts/frame-bus.md

#include <atomic>
#include <cstddef>
#include <cstdint>
#include <memory>
#include <string>
#include <vector>

namespace camarasc {

enum class FrameFormat : uint32_t { Nv12 = 1, Bgra = 2, PcmS16 = 3 };

/// Descripción de un cuadro. En audio: width = muestras, height = canales, stride = frecuencia.
struct FrameInfo {
    uint64_t sequence = 0;
    int64_t captureUs = 0;
    int64_t clockOffsetUs = 0;
    uint32_t width = 0;
    uint32_t height = 0;
    uint32_t stride = 0;
    FrameFormat format = FrameFormat::Nv12;
    uint32_t dataBytes = 0;
};

/// Tamaño que pide el lector dueño del bus (la cámara virtual). Todo en cero si no pide nada.
struct FrameRequest {
    uint32_t width = 0;
    uint32_t height = 0;
    uint32_t fps = 0;
};

struct BusSpec {
    std::wstring name;
    uint32_t slotCount = 4;
    uint32_t slotBytes = 0;
};

namespace bus {
inline constexpr wchar_t kProgram[] = L"Local\\CamaraSC.Program";
inline constexpr wchar_t kPreview[] = L"Local\\CamaraSC.Preview";
inline constexpr wchar_t kAudio[] = L"Local\\CamaraSC.Audio";
inline constexpr wchar_t kVirtualCamera[] = L"Global\\CamaraSC.VirtualCamera";
inline constexpr wchar_t kVirtualCameraLocal[] = L"Local\\CamaraSC.VirtualCamera";

inline constexpr uint32_t nv12Bytes(uint32_t width, uint32_t height) { return width * height * 3 / 2; }
/// Hasta 4K. La memoria que no se usa no ocupa lugar físico.
inline constexpr uint32_t kMaxVideoBytes = nv12Bytes(3840, 2160);
inline constexpr uint32_t kMaxPreviewBytes = 960 * 960 * 4;
inline constexpr uint32_t kMaxAudioBytes = 48000 * 2 * 2 / 10;
inline constexpr uint64_t kStaleAfterMs = 1000;
}  // namespace bus

/// Quién puede abrir la memoria: solo esta cuenta, o también el usuario sentado frente a la PC.
enum class Audience { SameUser, InteractiveUsers };

/// La zona de memoria y sus avisos. La comparten el escritor y los lectores.
class SharedRegion {
public:
    static std::shared_ptr<SharedRegion> create(const BusSpec& spec, Audience audience = Audience::SameUser);
    static std::shared_ptr<SharedRegion> open(const std::wstring& name);
    ~SharedRegion();
    SharedRegion(const SharedRegion&) = delete;
    SharedRegion& operator=(const SharedRegion&) = delete;

    struct Header;
    struct Slot;
    Header& header() const { return *header_; }
    Slot& slotFor(uint64_t sequence) const;
    void signal(uint64_t sequence) const;
    bool waitFor(uint64_t sequence, uint32_t timeoutMs) const;
    uint32_t slotCount() const { return slotCount_; }
    uint32_t slotBytes() const { return slotBytes_; }

private:
    SharedRegion() = default;
    bool map();
    bool adoptLayout();

    void* mapping_ = nullptr;
    void* events_[2] = {nullptr, nullptr};
    Header* header_ = nullptr;
    size_t mappedBytes_ = 0;
    // Copias propias: otro proceso puede cambiar las de la memoria compartida en cualquier momento.
    uint32_t slotCount_ = 0;
    uint32_t slotBytes_ = 0;
};

class FrameBusWriter {
public:
    explicit FrameBusWriter(std::shared_ptr<SharedRegion> region) : region_(std::move(region)) {}

    /// Copia el cuadro y lo publica. Devuelve false si no cabe.
    bool publish(FrameInfo info, const void* data);
    /// Señal de vida, para que los lectores distingan "sin cuadros nuevos" de "se cayó".
    void beat();

    FrameRequest request() const;
    bool readerIsAlive() const;

private:
    std::shared_ptr<SharedRegion> region_;
};

class FrameBusReader {
public:
    explicit FrameBusReader(std::shared_ptr<SharedRegion> region) : region_(std::move(region)) {}

    /// Copia el cuadro más reciente si es distinto del último leído. Espera hasta timeoutMs.
    bool read(FrameInfo& info, std::vector<uint8_t>& data, uint32_t timeoutMs);
    /// Igual que read, pero en orden y sin saltarse lo que todavía está en memoria. Para audio.
    bool readNext(FrameInfo& info, std::vector<uint8_t>& data, uint32_t timeoutMs);
    bool writerIsAlive() const;

    void ask(const FrameRequest& request);
    void beat();

private:
    bool copySlot(uint64_t sequence, FrameInfo& info, std::vector<uint8_t>& data) const;

    std::shared_ptr<SharedRegion> region_;
    uint64_t last_ = 0;
};

}  // namespace camarasc
