#pragma once
// Pruebas mínimas sin dependencias: cada CASE se registra solo y main() los corre todos.

#include <cstdio>
#include <functional>
#include <string>
#include <vector>

namespace camarasc::testing {

struct Case {
    std::string name;
    std::function<void()> body;
};

inline std::vector<Case>& cases() {
    static std::vector<Case> all;
    return all;
}

inline int& failures() {
    static int count = 0;
    return count;
}

struct Registrar {
    Registrar(const char* name, std::function<void()> body) { cases().push_back({name, std::move(body)}); }
};

inline int runAll() {
    for (const auto& test : cases()) {
        const int before = failures();
        test.body();
        std::printf("%s %s\n", failures() == before ? "  bien " : "  FALLA", test.name.c_str());
        std::fflush(stdout);
    }
    std::printf("%zu pruebas, %d fallas\n", cases().size(), failures());
    return failures() == 0 ? 0 : 1;
}

}  // namespace camarasc::testing

#define CSC_JOIN2(a, b) a##b
#define CSC_JOIN(a, b) CSC_JOIN2(a, b)
#define CASE(name)                                                                                             \
    static void CSC_JOIN(test_, __LINE__)();                                                                   \
    static const camarasc::testing::Registrar CSC_JOIN(registrar_, __LINE__)(name, CSC_JOIN(test_, __LINE__)); \
    static void CSC_JOIN(test_, __LINE__)()
#define CHECK(condition)                                                                 \
    do {                                                                                 \
        if (!(condition)) {                                                              \
            ++camarasc::testing::failures();                                             \
            std::printf("    %s:%d no se cumple: %s\n", __FILE__, __LINE__, #condition); \
        }                                                                                \
    } while (false)
