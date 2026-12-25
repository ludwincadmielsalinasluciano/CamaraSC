#pragma once
#include <windows.h>

#include <cstdint>

namespace camarasc::engine {

/// Microsegundos del reloj de alta precisión de Windows. Es el mismo que usa System.nanoTime en Java.
inline int64_t nowUs() {
    static const int64_t frequency = [] {
        LARGE_INTEGER value;
        QueryPerformanceFrequency(&value);
        return value.QuadPart;
    }();
    LARGE_INTEGER counter;
    QueryPerformanceCounter(&counter);
    constexpr int64_t kMicros = 1'000'000;
    return counter.QuadPart / frequency * kMicros + counter.QuadPart % frequency * kMicros / frequency;
}

}  // namespace camarasc::engine
