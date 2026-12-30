# CamaraSC: plan

Fecha: 2026-12-24. En construcción: Fase 1. Estado al 2026-12-29.

## Estado

| Pieza | Hecha | Probada con | Falta probar |
|---|---|---|---|
| `control` y `link` | Sí | Un teléfono real, por cable y por WiFi, con cortes provocados; olvidarlo y volver a invitarlo por el cable | El código QR con un teléfono real |
| `engine` | Sí | Video real, también con la tarjeta de video ocupada | OBS abierto a la vez |
| Ventana (`studio`) | Sí | Programa armado, con video en vivo; salir a mitad de la apertura | Uso diario |
| App de Android | Sí | Galaxy A34 (Android 17): lentes, controles, sonido, cortes y avisos | Otros teléfonos, una hora seguida, y que el micrófono y el compresor vuelvan tras fallar |
| Plugin de OBS | Sí | Un OBS simulado, también con el teléfono transmitiendo | OBS de verdad (prueba 0.3) |
| Cámara virtual | Sí | Dentro de un programa de prueba | Registrarla en Windows (prueba 0.2) |

Mediciones con el teléfono real: [M-002 y M-003](docs/DECISIONS.md). El retraso por cable (prueba 0.1) es de 101 ms hasta la salida para OBS; falta medirlo dentro de OBS y compararlo con Camo. Después de Android y Windows vienen iPhone, iPad y Mac.

## 1. Qué es

Tu teléfono Android se vuelve la cámara de la PC. En la PC ajustas la imagen, armas escenas y la mandas a OBS, a cualquier programa de videollamadas, a un archivo o directo a YouTube y otras plataformas. La referencia es Camo Studio 2.10.

**Recomendación:** hacerla empezando por OBS. OBS ya transmite, graba y mezcla, así que con la Fase 1 terminada ya podrás transmitir. Todo lo demás de Camo se suma después sin frenar eso.

## 2. Arquitectura

### Microservicios, pero sin red para el video

Un cuadro de 1080p sin comprimir pesa 3.1 MB y hay 60 por segundo. Si cada servicio se lo pasara al siguiente por red, como en los microservicios de una web, se sumaría retraso en cada paso. Lo medí en tu PC, entre dos procesos:

| Cuadros | Memoria compartida, p99 | Red local (TCP), p99 |
|---|---|---|
| 1080p a 60 | 0.6 ms | 6.9 ms |
| 4K a 60 | 2.4 ms | 11.9 ms |

Por eso son **servicios separados (cada uno es su propio programa) con dos caminos distintos**:

- **Órdenes y estado:** mensajes JSON por WebSocket, solo dentro de la PC.
- **Video y audio:** memoria compartida, sin pasar por la red.

```mermaid
flowchart LR
    subgraph Teléfono
        CAM[App CamaraSC]
    end
    subgraph PC
        LINK[link]
        ENGINE[engine]
        VISION[vision]
        BROADCAST[broadcast]
        CONTROL[control]
        STUDIO[studio]
    end
    OBS[Plugin de OBS]
    VCAM[Cámara virtual]
    WEB[Archivo / YouTube / Twitch]

    CAM == "video comprimido<br/>USB o WiFi" ==> LINK
    LINK ==> ENGINE
    ENGINE <== "imagen chica / máscara" ==> VISION
    ENGINE ==> OBS
    ENGINE ==> VCAM
    ENGINE ==> BROADCAST ==> WEB
    CONTROL -. órdenes y estado .- LINK
    CONTROL -.- ENGINE
    CONTROL -.- VISION
    CONTROL -.- BROADCAST
    STUDIO -.- CONTROL
```

Las líneas gruesas llevan video. Las punteadas, órdenes.

### Los servicios

| Servicio | Hace una sola cosa | Lenguaje | Si se cae |
|---|---|---|---|
| `control` | Guarda escenas y ajustes, arranca y vigila a los demás, y ofrece la API | Kotlin | El video sigue. Al volver, los servicios se reconectan |
| `link` | Encuentra los teléfonos, los empareja y recibe su video | Kotlin | Se queda el último cuadro y luego una imagen de espera |
| `engine` | Descomprime, ajusta y compone la imagen en la tarjeta de video, y mezcla el audio | C++ | OBS y la cámara virtual muestran la imagen de espera hasta que reinicia |
| `vision` | Inteligencia artificial: separar el fondo y encontrar la cara | C++ | El video sigue sin esos efectos |
| `broadcast` | Graba y transmite | C++ | Se corta esa grabación. OBS y las llamadas siguen |
| `studio` | La ventana que usas | Kotlin | La transmisión sigue. Se vuelve a abrir la ventana |

Hay dos piezas más que no son servicios, porque las carga otro programa: el **plugin de OBS** (lo carga OBS) y la **cámara virtual** (la carga Windows). Solo leen cuadros ya listos. Mientras menos hagan, menos pueden tumbar a OBS.

### Cuatro reglas que lo mantienen fácil de cambiar

1. **Los servicios no se dan órdenes entre sí.** Todo pasa por `control`, el único que guarda el estado.
2. **Solo se conocen por el contrato** (`contracts/`): mensajes con versión y ejemplos. Las pruebas de Kotlin y de C++ leen los mismos ejemplos, así que un cambio incompatible falla antes de publicarse.
3. **Un cuadro atrasado se tira.** Nadie espera a nadie; siempre se usa el más reciente.
4. **Un servicio nuevo necesita una razón:** que falle por separado, que lo cargue otro programa o que use otro lenguaje. Si no la tiene, es un módulo dentro de uno que ya existe.

El costo es la memoria: `control`, `link` y `studio` son tres programas de Java. Se mide en la Fase 1. Si pesan demasiado, `control` y `link` se juntan en un solo programa sin tocar los contratos.

## 3. Del teléfono a la PC

| | Decisión |
|---|---|
| Cámara | Camera2, con ISO, enfoque y obturador manuales donde el teléfono los permita |
| Compresión | H.264 o HEVC con el chip del teléfono, sin cuadros B |
| USB | Por `adb`, con la depuración USB activada. Camo pide lo mismo en Windows |
| WiFi | La misma conexión por la red local. Si se atrasa, se tiran cuadros y baja la calidad |
| Emparejar | Código QR una sola vez |
| Seguridad | Video cifrado desde la primera versión. Es la cámara y el micrófono de tu casa |

**El cable será el modo principal.** En las pruebas de MonitoreoSC, tu WiFi se congelaba solo de vez en cuando.

## 4. Las dos salidas a OBS

| | Plugin de OBS | Cámara virtual |
|---|---|---|
| Para qué | Transmitir | Zoom, Meet, Teams, navegador, y OBS si no quieres instalar el plugin |
| Audio del teléfono | Sí, sincronizado | No |
| Fondo transparente | Sí | No |
| Varias cámaras | Cada teléfono puede ser su propia fuente | Una imagen ya compuesta |
| Requiere | OBS | Windows 11 y permiso de administrador al instalar |

## 5. Funciones de Camo y en qué fase entran

| Función | Fase |
|---|---|
| Conexión por USB y WiFi, reconexión sola | 1 |
| Cámara virtual y plugin de OBS | 1 |
| Elegir lente, zoom, enfoque, exposición, ISO, obturador, balance de blancos y linterna | 1 |
| Resolución y cuadros por segundo, hasta 1080p a 60 | 1 |
| Espejo, giro, recorte y encuadre | 1 |
| Micrófono del teléfono en OBS | 1 |
| Brillo, contraste, saturación, tono, gamma, nitidez, intensidad de color (*vibrance*) | 2 |
| Filtros (LUT) con intensidad, y perfiles guardados | 2 |
| 4K, estabilización y poca luz, según el teléfono | 2 |
| Webcams y capturadoras como fuente | 2 |
| Escenas y editor: texto, logos, imágenes, video, GIF, máscaras, grupos, transiciones | 3 |
| Varias cámaras a la vez y pantalla dividida | 3 |
| Captura de pantalla y páginas web como capa | 3 |
| Horizontal y vertical al mismo tiempo | 3 |
| Fondo desenfocado, reemplazado o quitado; pantalla verde | 4 |
| Modo retrato, luz a contraluz (*Spotlight*), retoque | 4 |
| Encuadre automático que sigue la cara, y gestos con emojis | 4 |
| Grabar, también cada cámara por separado | 5 |
| Transmitir a YouTube, Twitch, Kick, Facebook o RTMP propio, a varias a la vez | 5 |
| Chat en pantalla | 5 |
| Mezclador: micrófonos, sonido de la PC y por programa; reducción de ruido | 5 |
| Stream Deck, API y control desde una IA | 6 |
| Importar escenas de OBS | 6 |
| iPhone, iPad y Mac | Al terminar el plan con Android y Windows |

**Lo que no se puede copiar tal cual**

- **Filtros AR de Snap:** son tecnología de Snap y dependen de su licencia. Se podrían hacer efectos propios.
- **Micrófono virtual para Zoom o Meet:** Windows pide un driver firmado, con certificado de pago. En OBS no hace falta, porque el plugin ya lleva el audio. Para llamadas se puede usar VB-CABLE.
- **iPhone:** por cable no existe `adb`, así que necesita otro camino. Además hace falta compilar en una Mac, que GitHub presta gratis a repositorios públicos. Con una cuenta gratuita de Apple la app caduca cada 7 días; sin ese límite, la de pago.
- **Nombre, diseño, escenas y textos de Camo:** todo eso será propio.

## 6. Fase 0: comprobar antes de construir

Son prototipos chicos y desechables. Camo ya está instalado en tu PC, así que sirve de vara: mismo teléfono, mismo cable, misma luz.

| Prueba | Cómo | Se aprueba si |
|---|---|---|
| **0.1 Retraso** | El teléfono graba un cronómetro en la pantalla y se compara con lo que sale en OBS. Por cable y por WiFi, y lo mismo con Camo | Por cable ≤ 100 ms, o no peor que Camo |
| **0.2 Cámara virtual** | Un programa aparte le manda cuadros | Se ve en OBS, Chrome y la app Cámara, y se recupera si ese programa se reinicia |
| **0.3 Plugin** | Uno mínimo, compilado con LLVM-MinGW | OBS lo carga y muestra cuadros 10 minutos sin fallar |
| **0.4 Teléfono** | 60 minutos a 1080p conectado | No baja de 30 cuadros ni se apaga por calor |

**Si algo falla**

- **0.1:** se revisa tramo por tramo (cámara, compresión, cable, OBS) antes de seguir.
- **0.2:** queda el plugin como salida principal, y la cámara virtual de OBS para las llamadas.
- **0.3:** se instala Visual Studio Build Tools solo para el plugin. OBS solo documenta ese compilador.
- **0.4:** se limita la calidad según la temperatura.

Ya comprobado en tu PC: Windows admite cámaras virtuales propias, y la tarjeta de video comprime 1080p a unos 300 cuadros por segundo. En 4K llega a unos 95, así que 4K a 60 deja poco margen. Detalles en [M-001](docs/DECISIONS.md).

## 7. Fases

Cada una termina en algo que puedes usar.

1. **Transmitir con OBS.** Teléfono, `link`, `engine`, `control`, ventana básica, plugin y cámara virtual. *Lista cuando:* transmites 60 minutos por cable sin cortes, y al desconectar y conectar el teléfono vuelve solo.
2. **Imagen.** Ajustes, filtros, perfiles, 4K y webcams. *Lista cuando:* cambiar un ajuste se ve al instante y no pierde cuadros.
3. **Escenas.** Editor, capas y varias cámaras. *Lista cuando:* una escena con 2 cámaras, texto y video se mantiene a 1080p60.
4. **Inteligencia artificial.** `vision` y sus efectos. *Lista cuando:* el fondo se quita a 30 cuadros por segundo con OBS transmitiendo a la vez.
5. **Grabar y transmitir sin OBS.** `broadcast` y el mezclador. *Lista cuando:* 2 horas a dos plataformas, y si se cae una la otra sigue.
6. **Extensiones.** Stream Deck y API abierta.

## 8. Clean Code: reglas que se revisan solas

| Regla | Cómo se vigila |
|---|---|
| Cada servicio tiene tres capas: `domain` (reglas), `ports` (lo que necesita) y `adapters` (USB, FFmpeg, Windows). `domain` no conoce a las otras | Una prueba falla si se rompe |
| Una clase, una responsabilidad. Funciones de hasta 30 líneas (40 en C++, 45 en pantallas) y archivos de hasta 300 | detekt, clang-tidy y la prueba de arquitectura |
| Nombres que se explican solos, en inglés como en tus otras apps. Documentos en español | Revisión |
| Sin números mágicos ni código repetido | detekt y clang-tidy |
| Los errores tienen tipo y dicen qué hacer. Ninguno se calla | Revisión y pruebas |
| `domain` se prueba sin teléfono ni tarjeta de video. Cada fallo corregido deja su prueba | GitHub Actions en cada cambio |
| Formato automático | ktlint y clang-format |

El límite de 300 líneas viene de la experiencia: en MonitoreoSC, `MonitorHub.kt` llegó a 925.

## 9. Repositorio

Un solo repositorio, para que un cambio de contrato y los servicios que lo usan entren juntos.

```
contracts/          mensajes, versión y ejemplos
apps/
  phone/            app de Android
  studio/           ventana de Windows
services/
  control/  link/   Kotlin
  engine/  vision/  broadcast/   C++
adapters/
  obs-plugin/  virtual-camera/  stream-deck/
libs/
  kotlin/           contratos, lado del teléfono, cliente de control, estilo de la casa
  native/           memoria compartida y protocolo
docs/DECISIONS.md
tools/              compilar, teléfono simulado, prueba completa y de arquitectura
```

**De MonitoreoSC se aprovecha:** la paleta y el Liquid Glass (`StagePalette`, `LiquidGlass`), la búsqueda por red (`Discovery`), el WiFi de baja latencia, el código QR, el ajuste entre relojes (`ClockFollower`) y el script de compilación.

**Se añade:** FFmpeg (descomprimir, comprimir, grabar y transmitir), Direct3D 11 (componer) y ONNX Runtime (inteligencia artificial, desde la Fase 4).

## 10. Otros riesgos

- **El teléfono manda.** ISO y enfoque manual, varios lentes a la vez y 60 cuadros dependen del modelo. El programa solo mostrará lo que ese teléfono permita.
- **La app debe abrirse en el teléfono.** Android no deja encender la cámara desde segundo plano. Una vez abierta, se maneja desde la PC.
- **OBS y CamaraSC comparten la tarjeta de video.** La tuya es integrada. Los efectos se miden siempre con OBS transmitiendo.
- **Una actualización de OBS puede romper el plugin.** Se fija la versión probada, y la cámara virtual queda de respaldo.

## 11. Lo que falta de tu lado

1. **Instalar OBS** en esta PC, para las pruebas 0.1 a 0.3.
2. **Conectar el Galaxy A34 por USB**, con la depuración activada.
3. **Permiso de administrador** una vez, para registrar la cámara virtual.

## Fuentes

- Camo: [novedades por versión](https://camo.com/support/camo/release-notes), [planes](https://camo.com/pricing), [Studio](https://camo.com/studio), [conexión de Android](https://reincubate.com/support/camo/camo-getting-started)
- Windows: [cámara virtual](https://learn.microsoft.com/en-us/windows/win32/api/mfvirtualcamera/nf-mfvirtualcamera-mfcreatevirtualcamera), [ejemplo VCamSample](https://github.com/smourier/VCamSample), [driver de audio virtual](https://learn.microsoft.com/en-us/samples/microsoft/windows-driver-samples/sysvad-virtual-audio-device-driver-sample)
- OBS: [fuentes de video](https://docs.obsproject.com/reference-sources), [plantilla de plugins](https://github.com/obsproject/obs-plugintemplate), [plugin de DroidCam](https://github.com/dev47apps/droidcam-obs-plugin)
- Android: [Camera2](https://developer.android.com/reference/android/hardware/camera2/package-summary), [códecs](https://developer.android.com/reference/android/media/MediaFormat), [cámara en segundo plano](https://developer.android.com/develop/background-work/services/fgs/service-types)
