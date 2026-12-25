#include "adapters/StateJson.h"

#include <fstream>
#include <nlohmann/json.hpp>
#include <sstream>

#include "testing/Check.h"

using namespace camarasc::engine;

namespace {
std::string example(const std::string& name) {
    std::ifstream file(std::string(CSC_CONTRACT_EXAMPLES) + "/" + name + ".json");
    std::stringstream text;
    text << file.rdbuf();
    return text.str();
}
}  // namespace

CASE("entiende el estado del contrato") {
    const auto settings = parseState(example("state"));
    CHECK(settings.has_value());
    if (!settings) return;
    CHECK((settings->output == Size{1280, 720}));
    CHECK((settings->view == View{true, 90, 2.0F, 0.5F, -0.25F, Fit::Contain}));
    CHECK(settings->activeSource == 2);
    CHECK(!settings->closing);
}

CASE("el informe tiene los mismos campos que el contrato") {
    const auto expected = nlohmann::json::parse(example("report.engine"));
    const auto actual = nlohmann::json::parse(toReport({}));
    CHECK(actual["type"] == expected["type"]);
    for (const auto& [key, value] : expected["engine"].items()) CHECK(actual["engine"].contains(key));
    CHECK(actual["engine"].size() == expected["engine"].size());
}

CASE("ignora lo que no es un estado o viene roto") {
    CHECK(!parseState(example("shutdown")));
    CHECK(!parseState("{"));
    CHECK(!parseState(R"({"type":"state","state":{"output":{"width":"ancho"}}})"));
}

CASE("un teléfono desconectado no sale al aire") {
    CHECK(!parseState(R"({"type":"state","state":{"activePhone":"a","phones":[{"id":"a","source":3,"connected":false}]}})")->activeSource);
}

CASE("la salida se ajusta a medidas pares y posibles") {
    const auto settings = parseState(R"({"type":"state","state":{"output":{"width":1281,"height":90000}}})");
    CHECK((settings->output == Size{1280, 3840}));
}
