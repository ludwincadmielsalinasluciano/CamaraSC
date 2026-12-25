#include "FrameBus.h"

#include <windows.h>
#include <sddl.h>

#include <algorithm>
#include <cstring>

namespace camarasc {

namespace {
constexpr uint32_t kMagic = 0x42435343;
constexpr uint32_t kVersion = 1;
constexpr size_t kAlign = 64;
constexpr int kCopyAttempts = 4;
/// SYSTEM y LOCAL SERVICE mandan; quien está frente a la PC puede leer y escribir.
constexpr wchar_t kInteractiveAcl[] = L"D:(A;;GA;;;SY)(A;;GA;;;LS)(A;;GRGW;;;IU)";

size_t slotStride(uint32_t slotBytes) { return (kAlign + slotBytes + kAlign - 1) / kAlign * kAlign; }

/// Permisos para CreateFileMapping y CreateEvent. Se liberan solos.
class SecurityScope {
public:
    explicit SecurityScope(Audience audience) {
        if (audience == Audience::SameUser) return;
        if (ConvertStringSecurityDescriptorToSecurityDescriptorW(kInteractiveAcl, SDDL_REVISION_1, &descriptor_, nullptr)) {
            attributes_ = {sizeof(attributes_), descriptor_, FALSE};
        }
    }
    ~SecurityScope() { LocalFree(descriptor_); }
    SecurityScope(const SecurityScope&) = delete;
    SecurityScope& operator=(const SecurityScope&) = delete;
    SECURITY_ATTRIBUTES* get() { return descriptor_ ? &attributes_ : nullptr; }

private:
    PSECURITY_DESCRIPTOR descriptor_ = nullptr;
    SECURITY_ATTRIBUTES attributes_{};
};

std::wstring eventName(const std::wstring& bus, int parity) { return bus + (parity == 0 ? L".Even" : L".Odd"); }
}  // namespace

struct SharedRegion::Header {
    uint32_t magic;
    uint32_t version;
    uint32_t slotCount;
    uint32_t slotBytes;
    std::atomic<uint64_t> latest;
    std::atomic<uint64_t> writerBeatMs;
    std::atomic<uint32_t> requestWidth;
    std::atomic<uint32_t> requestHeight;
    std::atomic<uint32_t> requestFps;
    uint32_t reserved;
    std::atomic<uint64_t> readerBeatMs;
    uint64_t reserved2;
};

struct SharedRegion::Slot {
    std::atomic<uint64_t> guard;
    uint64_t sequence;
    int64_t captureUs;
    int64_t clockOffsetUs;
    uint32_t width;
    uint32_t height;
    uint32_t stride;
    uint32_t format;
    uint32_t dataBytes;
    uint32_t reserved[3];

    uint8_t* data() { return reinterpret_cast<uint8_t*>(this) + kAlign; }
};

std::shared_ptr<SharedRegion> SharedRegion::create(const BusSpec& spec, Audience audience) {
    static_assert(sizeof(Header) == kAlign && sizeof(Slot) == kAlign, "El contrato fija 64 bytes por cabecera");
    SecurityScope security(audience);
    const uint64_t bytes = kAlign + uint64_t{spec.slotCount} * slotStride(spec.slotBytes);
    std::shared_ptr<SharedRegion> region(new SharedRegion());
    region->mapping_ = CreateFileMappingW(INVALID_HANDLE_VALUE, security.get(), PAGE_READWRITE, static_cast<DWORD>(bytes >> 32),
                                          static_cast<DWORD>(bytes), spec.name.c_str());
    const bool existed = GetLastError() == ERROR_ALREADY_EXISTS;
    for (int parity = 0; parity < 2; ++parity) {
        region->events_[parity] = CreateEventW(security.get(), TRUE, FALSE, eventName(spec.name, parity).c_str());
    }
    if (!region->map()) return nullptr;
    if (existed) return region->adoptLayout() ? region : nullptr;
    region->slotCount_ = spec.slotCount;
    region->slotBytes_ = spec.slotBytes;
    Header& header = region->header();
    header.version = kVersion;
    header.slotCount = spec.slotCount;
    header.slotBytes = spec.slotBytes;
    std::atomic_thread_fence(std::memory_order_release);
    header.magic = kMagic;
    return region;
}

std::shared_ptr<SharedRegion> SharedRegion::open(const std::wstring& name) {
    std::shared_ptr<SharedRegion> region(new SharedRegion());
    region->mapping_ = OpenFileMappingW(FILE_MAP_READ | FILE_MAP_WRITE, FALSE, name.c_str());
    if (!region->mapping_) return nullptr;
    for (int parity = 0; parity < 2; ++parity) {
        region->events_[parity] = OpenEventW(SYNCHRONIZE | EVENT_MODIFY_STATE, FALSE, eventName(name, parity).c_str());
    }
    return region->map() && region->adoptLayout() ? region : nullptr;
}

SharedRegion::~SharedRegion() {
    if (header_) UnmapViewOfFile(header_);
    for (void* event : events_) {
        if (event) CloseHandle(event);
    }
    if (mapping_) CloseHandle(mapping_);
}

bool SharedRegion::map() {
    if (!mapping_ || !events_[0] || !events_[1]) return false;
    header_ = static_cast<Header*>(MapViewOfFile(mapping_, FILE_MAP_READ | FILE_MAP_WRITE, 0, 0, 0));
    MEMORY_BASIC_INFORMATION memory{};
    if (!header_ || !VirtualQuery(header_, &memory, sizeof(memory))) return false;
    mappedBytes_ = memory.RegionSize;
    return true;
}

bool SharedRegion::adoptLayout() {
    if (header_->magic != kMagic || header_->version != kVersion) return false;
    slotCount_ = header_->slotCount;
    slotBytes_ = header_->slotBytes;
    return slotCount_ > 0 && kAlign + uint64_t{slotCount_} * slotStride(slotBytes_) <= mappedBytes_;
}

SharedRegion::Slot& SharedRegion::slotFor(uint64_t sequence) const {
    auto* base = reinterpret_cast<uint8_t*>(header_) + kAlign;
    return *reinterpret_cast<Slot*>(base + (sequence % slotCount_) * slotStride(slotBytes_));
}

void SharedRegion::signal(uint64_t sequence) const {
    SetEvent(events_[sequence % 2]);
    ResetEvent(events_[(sequence + 1) % 2]);
}

bool SharedRegion::waitFor(uint64_t sequence, uint32_t timeoutMs) const {
    return WaitForSingleObject(events_[sequence % 2], timeoutMs) == WAIT_OBJECT_0;
}

bool FrameBusWriter::publish(FrameInfo info, const void* data) {
    auto& header = region_->header();
    if (info.dataBytes > region_->slotBytes()) return false;
    const uint64_t sequence = header.latest.load(std::memory_order_relaxed) + 1;
    auto& slot = region_->slotFor(sequence);
    // Impar mientras se escribe. "| 1" también repara un espacio que otro escritor dejó a medias.
    const uint64_t writing = slot.guard.load(std::memory_order_relaxed) | 1;
    slot.guard.store(writing, std::memory_order_relaxed);
    std::atomic_thread_fence(std::memory_order_release);
    slot.sequence = sequence;
    slot.captureUs = info.captureUs;
    slot.clockOffsetUs = info.clockOffsetUs;
    slot.width = info.width;
    slot.height = info.height;
    slot.stride = info.stride;
    slot.format = static_cast<uint32_t>(info.format);
    slot.dataBytes = info.dataBytes;
    std::memcpy(slot.data(), data, info.dataBytes);
    slot.guard.store(writing + 1, std::memory_order_release);
    header.latest.store(sequence, std::memory_order_release);
    beat();
    region_->signal(sequence);
    return true;
}

void FrameBusWriter::beat() { region_->header().writerBeatMs.store(GetTickCount64(), std::memory_order_relaxed); }

FrameRequest FrameBusWriter::request() const {
    const auto& header = region_->header();
    return {header.requestWidth.load(), header.requestHeight.load(), header.requestFps.load()};
}

bool FrameBusWriter::readerIsAlive() const { return GetTickCount64() - region_->header().readerBeatMs.load() < bus::kStaleAfterMs; }

bool FrameBusReader::read(FrameInfo& info, std::vector<uint8_t>& data, uint32_t timeoutMs) {
    const auto& header = region_->header();
    if (header.latest.load(std::memory_order_acquire) == last_) region_->waitFor(last_ + 1, timeoutMs);
    for (int attempt = 0; attempt < kCopyAttempts; ++attempt) {
        const uint64_t latest = header.latest.load(std::memory_order_acquire);
        if (latest == last_ || latest == 0) return false;
        if (copySlot(latest, info, data)) {
            last_ = latest;
            return true;
        }
    }
    return false;
}

bool FrameBusReader::readNext(FrameInfo& info, std::vector<uint8_t>& data, uint32_t timeoutMs) {
    const auto& header = region_->header();
    if (header.latest.load(std::memory_order_acquire) == last_) region_->waitFor(last_ + 1, timeoutMs);
    for (int attempt = 0; attempt < kCopyAttempts; ++attempt) {
        const uint64_t latest = header.latest.load(std::memory_order_acquire);
        if (latest == last_ || latest == 0) return false;
        // Al empezar, o si ya se pasó por encima de lo que seguía, se toma lo más nuevo.
        const bool lost = last_ == 0 || latest < last_ || latest - last_ >= region_->slotCount();
        const uint64_t next = lost ? latest : last_ + 1;
        if (copySlot(next, info, data)) {
            last_ = next;
            return true;
        }
        last_ = next;
    }
    return false;
}

bool FrameBusReader::copySlot(uint64_t sequence, FrameInfo& info, std::vector<uint8_t>& data) const {
    auto& slot = region_->slotFor(sequence);
    const uint64_t before = slot.guard.load(std::memory_order_acquire);
    if (before % 2 != 0 || slot.sequence != sequence) return false;
    info = {slot.sequence, slot.captureUs, slot.clockOffsetUs, slot.width, slot.height, slot.stride, static_cast<FrameFormat>(slot.format),
            slot.dataBytes};
    if (info.dataBytes > region_->slotBytes()) return false;
    data.resize(info.dataBytes);
    std::memcpy(data.data(), slot.data(), info.dataBytes);
    std::atomic_thread_fence(std::memory_order_acquire);
    return slot.guard.load(std::memory_order_relaxed) == before;
}

bool FrameBusReader::writerIsAlive() const { return GetTickCount64() - region_->header().writerBeatMs.load() < bus::kStaleAfterMs; }

void FrameBusReader::ask(const FrameRequest& request) {
    auto& header = region_->header();
    header.requestWidth.store(request.width);
    header.requestHeight.store(request.height);
    header.requestFps.store(request.fps);
    beat();
}

void FrameBusReader::beat() { region_->header().readerBeatMs.store(GetTickCount64(), std::memory_order_relaxed); }

}  // namespace camarasc
