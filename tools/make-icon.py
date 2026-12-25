"""Arma el icono de Windows con los dibujos que deja la prueba de pantallas.

    ./gradlew :studio:test
    python tools/make-icon.py

Cada tamaño se dibuja aparte, así Windows no lo encoge ni lo emborrona. Necesita Pillow.
"""
import pathlib

from PIL import Image

STUDIO = pathlib.Path(__file__).resolve().parent.parent / "apps" / "studio"
drawings = sorted((Image.open(f) for f in (STUDIO / "build/pantallas/icono").glob("*.png")), key=lambda i: -i.width)
target = STUDIO / "icono" / "CamaraSC.ico"
target.parent.mkdir(exist_ok=True)
drawings[0].save(target, append_images=drawings[1:], sizes=[i.size for i in drawings])
print(target)
