#pragma once
#include "Settings.h"

namespace camarasc::engine {

/// Lleva un punto de la salida (0..1) al punto de la imagen original (0..1) que se debe ver ahí.
/// Un resultado fuera de 0..1 es fondo.
struct ViewTransform {
    float xx = 1, xy = 0, x0 = 0;
    float yx = 0, yy = 1, y0 = 0;

    struct Point {
        float x;
        float y;
    };
    Point apply(Point p) const { return {xx * p.x + xy * p.y + x0, yx * p.x + yy * p.y + y0}; }
};

/// `sourceRotation` es lo que hay que girar la imagen del teléfono para verla derecha.
ViewTransform makeTransform(Size source, int sourceRotation, Size output, const View& view);

}  // namespace camarasc::engine
