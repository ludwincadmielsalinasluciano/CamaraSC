#include "LipSync.h"

#include <cstdlib>

#include "testing/Check.h"

using camarasc::obs::LipSync;

namespace {
constexpr int64_t kMs = 1'000'000;
constexpr int64_t kFrame = 33 * kMs;
constexpr int64_t kChunk = 10 * kMs;

/// Una transmisión: imagen cada 33 ms, que tarda `delay`, y audio cada 10 ms.
struct Broadcast {
    LipSync sync;
    int64_t now = 5'000 * kMs;
    int64_t nextFrame = now;
    int silenced = 0;
    /// Cuánto después de la toma suena el audio en OBS, con todo y que pega los saltos chicos.
    int64_t heardLate = 0;
    int64_t obsUntil = 0;

    void play(int64_t duration, int64_t delay) {
        for (const int64_t end = now + duration; now < end; now += kChunk) {
            for (; nextFrame <= now; nextFrame += kFrame) sync.onVideo(nextFrame - delay, nextFrame);
            const auto time = sync.onAudio(now, kChunk);
            if (!time) {
                ++silenced;
                continue;
            }
            const int64_t placed = std::abs(*time - obsUntil) < 70 * kMs ? obsUntil : *time;
            obsUntil = placed + kChunk;
            heardLate = placed - now;
        }
    }
};

bool near(int64_t actual, int64_t expected) { return std::abs(actual - expected) <= 2 * kMs; }
}  // namespace

CASE("sin imagen el audio va a la hora de la toma") {
    LipSync sync;
    CHECK(sync.onAudio(1000 * kMs, kChunk) == 1000 * kMs);
    CHECK(sync.onAudio(1010 * kMs, kChunk) == 1010 * kMs);
}

CASE("la voz se atrasa lo mismo que la imagen") {
    Broadcast live;
    live.play(3000 * kMs, 100 * kMs);
    CHECK(near(live.heardLate, 100 * kMs));
    CHECK(live.silenced * kChunk <= 70 * kMs);
}

CASE("un cambio que OBS ignoraría se aplica con un silencio corto") {
    Broadcast live;
    live.play(3000 * kMs, 100 * kMs);
    const int before = live.silenced;
    live.play(3000 * kMs, 150 * kMs);
    CHECK(near(live.heardLate, 150 * kMs));
    CHECK((live.silenced - before) * kChunk <= 70 * kMs);
    live.play(3000 * kMs, 100 * kMs);
    CHECK(near(live.heardLate, 100 * kMs));
}

CASE("los tropiezos sueltos no cortan la voz") {
    Broadcast live;
    live.play(3000 * kMs, 100 * kMs);
    const int before = live.silenced;
    for (int i = 0; i < 20; ++i) {
        live.play(300 * kMs, 110 * kMs);
        live.sync.onVideo(live.now - 400 * kMs, live.now);
        live.sync.onVideo(live.now + 50 * kMs, live.now);
        live.sync.onVideo(live.now - 5000 * kMs, live.now);
    }
    CHECK(live.silenced == before);
    CHECK(near(live.heardLate, 100 * kMs));
}
