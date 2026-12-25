#include <windows.h>

#include <algorithm>
#include <atomic>
#include <thread>

#include "FrameBus.h"
#include "testing/Check.h"

using namespace camarasc;

namespace {
BusSpec spec(const wchar_t* name, uint32_t slots = 4, uint32_t bytes = 4096) {
    return {L"Local\\CamaraSC.Test." + std::wstring(name) + std::to_wstring(GetCurrentProcessId()), slots, bytes};
}
FrameInfo info(uint32_t bytes) { return {.captureUs = 7, .clockOffsetUs = 3, .width = 8, .height = 4, .stride = 8, .dataBytes = bytes}; }
}  // namespace

CASE("el lector recibe lo que se publicó") {
    auto region = SharedRegion::create(spec(L"basic"));
    FrameBusWriter writer(region);
    FrameBusReader reader(SharedRegion::open(spec(L"basic").name));
    const std::vector<uint8_t> sent(48, 9);
    CHECK(writer.publish(info(48), sent.data()));
    FrameInfo got;
    std::vector<uint8_t> data;
    CHECK(reader.read(got, data, 0));
    CHECK(data == sent);
    CHECK(got.sequence == 1 && got.captureUs == 7 && got.clockOffsetUs == 3 && got.width == 8);
    CHECK(!reader.read(got, data, 0));
}

CASE("un lector atrasado salta al cuadro más reciente") {
    auto region = SharedRegion::create(spec(L"skip"));
    FrameBusWriter writer(region);
    FrameBusReader reader(region);
    for (uint8_t i = 1; i <= 10; ++i) writer.publish(info(1), &i);
    FrameInfo got;
    std::vector<uint8_t> data;
    CHECK(reader.read(got, data, 0));
    CHECK(got.sequence == 10 && data[0] == 10);
}

CASE("readNext entrega en orden y se recupera si se queda atrás") {
    auto region = SharedRegion::create(spec(L"order"));
    FrameBusWriter writer(region);
    FrameBusReader reader(region);
    FrameInfo got;
    std::vector<uint8_t> data;
    uint8_t value = 1;
    writer.publish(info(1), &value);
    CHECK(reader.readNext(got, data, 0) && got.sequence == 1);
    for (value = 2; value <= 4; ++value) writer.publish(info(1), &value);
    CHECK(reader.readNext(got, data, 0) && got.sequence == 2);
    CHECK(reader.readNext(got, data, 0) && got.sequence == 3);
    for (value = 5; value <= 30; ++value) writer.publish(info(1), &value);
    CHECK(reader.readNext(got, data, 0) && got.sequence == 30);
}

CASE("rechaza un cuadro que no cabe") {
    FrameBusWriter writer(SharedRegion::create(spec(L"big", 2, 16)));
    const std::vector<uint8_t> data(17);
    CHECK(!writer.publish(info(17), data.data()));
}

CASE("un escritor nuevo continúa la cuenta del anterior") {
    auto keepAlive = SharedRegion::create(spec(L"restart"));
    uint8_t value = 1;
    FrameBusWriter(SharedRegion::create(spec(L"restart"))).publish(info(1), &value);
    FrameBusWriter(SharedRegion::create(spec(L"restart"))).publish(info(1), &value);
    FrameInfo got;
    std::vector<uint8_t> data;
    CHECK(FrameBusReader(keepAlive).read(got, data, 0) && got.sequence == 2);
}

CASE("abrir un bus que no existe no falla feo") { CHECK(SharedRegion::open(L"Local\\CamaraSC.NoExiste") == nullptr); }

CASE("no usa una memoria con su nombre que hizo otro programa") {
    const auto wanted = spec(L"taken");
    const HANDLE other = CreateFileMappingW(INVALID_HANDLE_VALUE, nullptr, PAGE_READWRITE, 0, 1, wanted.name.c_str());
    CHECK(other != nullptr);
    CHECK(SharedRegion::create(wanted) == nullptr);
    CHECK(SharedRegion::open(wanted.name) == nullptr);
    CloseHandle(other);
    CHECK(SharedRegion::create(wanted) != nullptr);
}

CASE("el pedido de tamaño y las señales de vida llegan al escritor") {
    auto region = SharedRegion::create(spec(L"ask"));
    FrameBusWriter writer(region);
    FrameBusReader reader(region);
    CHECK(!writer.readerIsAlive());
    CHECK(!reader.writerIsAlive());
    reader.ask({1280, 720, 30});
    writer.beat();
    CHECK(writer.readerIsAlive() && writer.request().width == 1280 && writer.request().fps == 30);
    CHECK(reader.writerIsAlive());
}

CASE("nunca entrega un cuadro mezclado con otro") {
    constexpr uint32_t kBytes = 200000;
    auto region = SharedRegion::create(spec(L"torn", 3, kBytes));
    std::atomic<bool> done{false};
    std::atomic<int> mixed{0};
    std::atomic<int> seen{0};
    auto consume = [&] {
        FrameBusReader reader(region);
        FrameInfo got;
        std::vector<uint8_t> data;
        while (!done) {
            if (!reader.read(got, data, 5)) continue;
            ++seen;
            const auto expected = static_cast<uint8_t>(got.sequence);
            if (!std::all_of(data.begin(), data.end(), [&](uint8_t b) { return b == expected; })) ++mixed;
        }
    };
    std::thread first(consume), second(consume);
    FrameBusWriter writer(region);
    for (int i = 1; i <= 20000; ++i) {
        const std::vector<uint8_t> frame(kBytes, static_cast<uint8_t>(i));
        writer.publish(info(kBytes), frame.data());
    }
    done = true;
    first.join();
    second.join();
    CHECK(mixed == 0);
    CHECK(seen > 100);
}

int main() { return camarasc::testing::runAll(); }
