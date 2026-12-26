# CamaraSC

Tu teléfono Android como cámara de la PC: para transmitir con OBS, o para Zoom, Meet y Teams.

La imagen viaja por cable USB o por WiFi, cifrada, y nunca sale de tu red. En la PC eliges lente, zoom, enfoque, exposición, espejo, giro y encuadre.

> **Estado:** Fase 1 en construcción. Funciona con un teléfono real por cable y por WiFi; falta probarla con OBS y registrar la cámara virtual. Qué está probado y qué no: [PLAN.md](PLAN.md#estado).

## Usarla

1. Abre **CamaraSC** en la PC y la app en el teléfono.
2. Apunta la cámara del teléfono al código QR de la ventana. Con el cable y la depuración USB activada no hace falta: el teléfono te pide permiso.
3. En la pestaña **Conexiones**, instala la salida que vayas a usar:
   - **OBS:** agrega la fuente «Teléfono (CamaraSC)». Lleva imagen y sonido.
   - **Cámara virtual:** aparece como «CamaraSC» en cualquier programa. Pide permiso de administrador y Windows 11.

Cerrar la ventana no corta la transmisión: el programa sigue junto al reloj. Para cerrarlo todo, usa **Salir**.

## Cómo está hecha

Cada servicio es un proceso aparte. Si uno se cae, `control` lo vuelve a abrir y los demás siguen.

| Carpeta | Qué hace |
|---|---|
| `apps/phone` | App de Android: cámara, compresión y micrófono |
| `apps/studio` | La ventana de Windows |
| `services/control` | Guarda el estado y vigila a los demás servicios |
| `services/link` | Empareja los teléfonos y recibe su video |
| `services/engine` | Descomprime y arma la imagen en la tarjeta de video |
| `adapters/obs-plugin` | Fuente para OBS |
| `adapters/virtual-camera` | Cámara virtual de Windows |
| `contracts` | Los mensajes entre todos ellos, con ejemplos |

Los detalles están en [PLAN.md](PLAN.md) y el porqué de cada decisión en [docs/DECISIONS.md](docs/DECISIONS.md).

## Compilar

Hace falta JDK 25, el SDK de Android, CMake, Ninja y LLVM-MinGW (los tres últimos se instalan con winget).

Motor, plugin y cámara virtual. La primera vez baja FFmpeg:

```powershell
powershell -ExecutionPolicy Bypass -File tools\build-native.ps1 -Test
```

Programa de Windows, con la app de Android incluida. Queda en `apps\studio\build\compose\binaries\main\app\CamaraSC`:

```powershell
.\gradlew :studio:createDistributable
```

## Probar

| Orden | Qué revisa |
|---|---|
| `.\gradlew check` | Reglas de estilo, arquitectura y todas las pruebas de Kotlin. Incluye la prueba completa, que necesita ffmpeg y CamaraSC cerrado |
| `.\gradlew :end-to-end:test` | Solo la prueba completa: servicios reales con un teléfono simulado |
| La orden de arriba para el motor, con `-Test -Lint` | Pruebas, formato y reglas del C++. Con CamaraSC cerrado |
| `.\gradlew :fake-phone:run` | Conecta un teléfono simulado al CamaraSC que tengas abierto |

## Licencia

[GPLv3](LICENSE). El plugin se enlaza con OBS, que exige una licencia compatible.
