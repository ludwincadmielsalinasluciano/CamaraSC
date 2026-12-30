#include "StateJson.h"

#include <algorithm>
#include <nlohmann/json.hpp>

namespace camarasc::engine {

namespace {
using nlohmann::json;
constexpr int kApiVersion = 1;
constexpr uint32_t kMinSide = 160;
constexpr uint32_t kMaxSide = 3840;

/// El video comprimido y NV12 necesitan medidas pares.
uint32_t evenSide(uint32_t side) { return std::clamp(side, kMinSide, kMaxSide) & ~1U; }

View parseView(const json& view) {
    View parsed;
    parsed.mirror = view.value("mirror", parsed.mirror);
    parsed.rotation = view.value("rotation", parsed.rotation);
    parsed.zoom = view.value("zoom", parsed.zoom);
    parsed.panX = view.value("panX", parsed.panX);
    parsed.panY = view.value("panY", parsed.panY);
    parsed.fit = view.value("fit", "contain") == "fill" ? Fit::Fill : Fit::Contain;
    return parsed;
}

std::optional<uint16_t> findActiveSource(const json& state) {
    const auto active = state.find("activePhone");
    const auto phones = state.find("phones");
    if (active == state.end() || !active->is_string() || phones == state.end()) return std::nullopt;
    for (const auto& phone : *phones) {
        if (phone.value("id", "") == active->get<std::string>() && phone.value("connected", false)) {
            return phone.value("source", uint16_t{0});
        }
    }
    return std::nullopt;
}
}  // namespace

std::optional<Settings> parseState(const std::string& text) {
    try {
        const json message = json::parse(text);
        if (message.value("type", "") != "state") return std::nullopt;
        const json& state = message.at("state");
        Settings settings;
        settings.closing = state.value("closing", false);
        if (state.contains("output")) {
            const json& output = state["output"];
            settings.output = {evenSide(output.value("width", 1920U)), evenSide(output.value("height", 1080U))};
        }
        if (state.contains("view")) settings.view = parseView(state["view"]);
        settings.activeSource = findActiveSource(state);
        return settings;
    } catch (const json::exception&) {
        return std::nullopt;
    }
}

std::string toReport(const Status& status) {
    return json{{"type", "report.engine"},
                {"engine",
                 {{"fps", status.rate.fps},
                  {"workMs", status.rate.workMs},
                  {"latencyMs", status.rate.latencyMs},
                  {"dropped", status.rate.dropped},
                  {"width", status.source.width},
                  {"height", status.source.height},
                  {"visibleX", status.visible.x},
                  {"visibleY", status.visible.y},
                  {"decoder", status.decoder},
                  {"waitingKeyframe", status.waitingKeyframe},
                  {"obsInUse", status.programInUse},
                  {"virtualCameraInUse", status.virtualCameraInUse}}}}
        .dump();
}

std::string helloMessage() { return json{{"type", "hello"}, {"role", "engine"}, {"version", kApiVersion}}.dump(); }

}  // namespace camarasc::engine
