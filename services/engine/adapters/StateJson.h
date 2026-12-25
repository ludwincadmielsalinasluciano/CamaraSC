#pragma once
#include <optional>
#include <string>

#include "domain/Settings.h"
#include "domain/Status.h"

namespace camarasc::engine {

/// Lo que le toca al motor de un mensaje `state`. Nulo si es otro mensaje o no se entiende.
std::optional<Settings> parseState(const std::string& json);
std::string toReport(const Status& status);
std::string helloMessage();

}  // namespace camarasc::engine
