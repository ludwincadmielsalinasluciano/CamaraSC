#include "ViewTransform.h"

#include <algorithm>
#include <utility>

namespace camarasc::engine {

namespace {
constexpr int kFullTurn = 360;
constexpr float kMaxZoom = 8.0F;

/// Una dimensión: `position = scale * salida + offset`.
struct Axis {
    float scale;
    float offset;
};

/// `visible` es la fracción de la imagen que cabe en la salida; mayor que 1 si sobra lugar.
Axis makeAxis(float visible, float pan) {
    const float room = std::max(0.0F, 1.0F - visible) / 2.0F;
    const float center = 0.5F + std::clamp(pan, -1.0F, 1.0F) * room;
    return {visible, center - visible / 2.0F};
}

/// Cómo queda la imagen en la salida. Mayor que 1 si sobra lugar.
struct Placement {
    int turn;
    Visible visible;
};

Placement place(Size source, int sourceRotation, Size output, const View& view) {
    const int turn = ((sourceRotation + view.rotation) % kFullTurn + kFullTurn) % kFullTurn;
    auto width = static_cast<float>(source.width);
    auto height = static_cast<float>(source.height);
    if (turn % 180 != 0) std::swap(width, height);

    const float byWidth = static_cast<float>(output.width) / width;
    const float byHeight = static_cast<float>(output.height) / height;
    const float scale =
        (view.fit == Fit::Fill ? std::max(byWidth, byHeight) : std::min(byWidth, byHeight)) * std::clamp(view.zoom, 1.0F, kMaxZoom);
    return {turn, {byWidth / scale, byHeight / scale}};
}

bool isEmpty(Size size) { return size.width == 0 || size.height == 0; }

ViewTransform rotate(Axis x, Axis y, int turn) {
    switch (turn) {
        case 90:
            return {0, y.scale, y.offset, -x.scale, 0, 1 - x.offset};
        case 180:
            return {-x.scale, 0, 1 - x.offset, 0, -y.scale, 1 - y.offset};
        case 270:
            return {0, -y.scale, 1 - y.offset, x.scale, 0, x.offset};
        default:
            return {x.scale, 0, x.offset, 0, y.scale, y.offset};
    }
}
}  // namespace

Visible visiblePart(Size source, int sourceRotation, Size output, const View& view) {
    if (isEmpty(source) || isEmpty(output)) return {};
    const Visible visible = place(source, sourceRotation, output, view).visible;
    return {std::min(visible.x, 1.0F), std::min(visible.y, 1.0F)};
}

ViewTransform makeTransform(Size source, int sourceRotation, Size output, const View& view) {
    if (isEmpty(source) || isEmpty(output)) return {};
    const Placement placement = place(source, sourceRotation, output, view);
    Axis x = makeAxis(placement.visible.x, view.panX);
    const Axis y = makeAxis(placement.visible.y, view.panY);
    // El espejo va al final: voltea lo que se ve, sin cambiar qué parte se ve.
    if (view.mirror) x = {-x.scale, x.offset + x.scale};
    return rotate(x, y, placement.turn);
}

}  // namespace camarasc::engine
