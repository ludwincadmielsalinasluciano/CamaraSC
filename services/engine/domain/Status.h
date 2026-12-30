#pragma once
#include <string>

#include "domain/RateMeter.h"
#include "domain/Settings.h"
#include "domain/ViewTransform.h"

namespace camarasc::engine {

/// Cómo va el motor, para que `control` lo reparta.
struct Status {
    RateMeter::Reading rate;
    Size source;
    Visible visible;
    std::string decoder;
    bool waitingKeyframe = false;
    bool programInUse = false;
    bool virtualCameraInUse = false;
};

}  // namespace camarasc::engine
