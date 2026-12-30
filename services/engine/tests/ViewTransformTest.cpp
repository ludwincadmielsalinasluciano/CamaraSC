#include "domain/ViewTransform.h"

#include <cmath>

#include "testing/Check.h"

using namespace camarasc::engine;

namespace {
constexpr Size kWide{1920, 1080};
constexpr Size kTall{1080, 1920};

bool lands(const ViewTransform& transform, ViewTransform::Point from, ViewTransform::Point expected) {
    const auto point = transform.apply(from);
    return std::abs(point.x - expected.x) < 0.001F && std::abs(point.y - expected.y) < 0.001F;
}
}  // namespace

CASE("sin ajustes la imagen queda igual") {
    const auto transform = makeTransform(kWide, 0, kWide, {});
    CHECK(lands(transform, {0, 0}, {0, 0}) && lands(transform, {1, 1}, {1, 1}));
}

CASE("el espejo cambia izquierda por derecha") {
    const auto transform = makeTransform(kWide, 0, kWide, {.mirror = true});
    CHECK(lands(transform, {0, 0}, {1, 0}) && lands(transform, {1, 1}, {0, 1}));
}

CASE("girar 90 a la derecha pone arriba lo que estaba a la izquierda") {
    const auto transform = makeTransform(kWide, 90, kTall, {});
    CHECK(lands(transform, {0, 0}, {0, 1}));  // Arriba a la izquierda se ve lo de abajo a la izquierda.
    CHECK(lands(transform, {1, 0}, {0, 0}));
}

CASE("girar 180 y 270") {
    CHECK(lands(makeTransform(kWide, 180, kWide, {}), {0, 0}, {1, 1}));
    CHECK(lands(makeTransform(kWide, 270, kTall, {}), {0, 0}, {1, 0}));
}

CASE("el giro del teléfono y el del usuario se suman") {
    CHECK(lands(makeTransform(kWide, 270, kWide, {.rotation = 90}), {0.25F, 0.75F}, {0.25F, 0.75F}));
}

CASE("llenar recorta los lados que sobran") {
    const auto transform = makeTransform(kTall, 0, kWide, {.fit = Fit::Fill});
    const float visible = 1080.0F / (1920.0F * 1920.0F / 1080.0F);
    CHECK(lands(transform, {0, 0}, {0, 0.5F - visible / 2}));
    CHECK(lands(transform, {1, 1}, {1, 0.5F + visible / 2}));
}

CASE("de fábrica se ve completa la toma de un teléfono de pie") {
    const auto transform = makeTransform(kWide, 90, kWide, {});
    const float side = (1920.0F - 1080.0F * 1080.0F / 1920.0F) / 2 / 1920.0F;  // Lo que ocupa cada franja negra.
    CHECK(lands(transform, {side, 0}, {0, 1}) && lands(transform, {1 - side, 0}, {0, 0}));
    CHECK(lands(transform, {side, 1}, {1, 1}) && lands(transform, {1 - side, 1}, {1, 0}));
}

CASE("contener muestra todo y deja fondo") {
    const auto transform = makeTransform(kTall, 0, kWide, {.fit = Fit::Contain});
    CHECK(transform.apply({0, 0.5F}).x < 0);
    CHECK(lands(transform, {0.5F, 0}, {0.5F, 0}) && lands(transform, {0.5F, 1}, {0.5F, 1}));
}

CASE("acercar y mover nunca se sale de la imagen") {
    const auto transform = makeTransform(kWide, 0, kWide, {.zoom = 2, .panX = 5, .panY = -5});
    CHECK(lands(transform, {0, 0}, {0.5F, 0}) && lands(transform, {1, 1}, {1, 0.5F}));
}

CASE("dice qué parte de la imagen cabe, para poder moverla") {
    const auto fits = [](Visible actual, float x, float y) { return std::abs(actual.x - x) < 0.001F && std::abs(actual.y - y) < 0.001F; };
    CHECK(fits(visiblePart(kWide, 0, kWide, {}), 1, 1));
    CHECK(fits(visiblePart(kWide, 0, kWide, {.zoom = 2}), 0.5F, 0.5F));
    // Un teléfono de pie en una salida acostada: "llenar" deja fuera lo de arriba y lo de abajo.
    CHECK(fits(visiblePart(kWide, 90, kWide, {.fit = Fit::Fill}), 1, 1080.0F * 1080.0F / (1920.0F * 1920.0F)));
    CHECK(fits(visiblePart(kWide, 90, kWide, {.fit = Fit::Contain}), 1, 1));
    CHECK(fits(visiblePart({}, 0, kWide, {}), 1, 1));
}

CASE("el espejo no cambia qué parte se ve al mover") {
    const auto transform = makeTransform(kWide, 0, kWide, {.mirror = true, .zoom = 2, .panX = 1});
    CHECK(lands(transform, {0, 0}, {1, 0.25F}) && lands(transform, {1, 0}, {0.5F, 0.25F}));
}
