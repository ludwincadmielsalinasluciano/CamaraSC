# Registro de decisiones técnicas — CamaraSC

Documento de contexto: [PLAN.md](../PLAN.md). Las D son decisiones; las M, mediciones.

## D-001 — Nombre e identificadores (2026-12-24)
- **Decisión:** nombre **CamaraSC**, paquete raíz `com.camarasc`, sin acento en código ni carpetas.
- **Motivo:** coincide con el repositorio y con la forma de las otras apps de la casa.

## D-002 — Licencia GNU GPLv3 (2026-12-24)
- **Decisión:** GPLv3, como MonitoreoSC.
- **Motivo:** el plugin se enlaza con OBS, que es GPL. También permite usar FFmpeg con sus partes GPL.
- **Consecuencia:** quien reciba el programa puede pedir el código. Se puede vender, pero no cerrar.

## D-003 — Servicios en procesos separados, en un solo repositorio (2026-12-24)
- **Decisión:** seis procesos (`control`, `link`, `engine`, `vision`, `broadcast`, `studio`) y dos adaptadores que cargan otros programas (plugin de OBS y cámara virtual).
- **Motivo:** cada corte aísla un fallo real: la red, la tarjeta de video, los modelos de IA, un servidor de transmisión que no responde o la ventana cerrada por error.
- **Se descartó:**
  - *Un solo programa:* más simple y con menos memoria, pero un fallo de la IA o de la red cortaría la transmisión.
  - *Contenedores, o video por red entre servicios:* añaden retraso (M-001), y un contenedor complica el acceso a la cámara, al USB y a la tarjeta de video.
  - *Un repositorio por servicio:* un cambio de contrato necesitaría varios cambios coordinados.
- **Se revisa si:** los tres procesos de Java usan demasiada memoria. En ese caso se unen `control` y `link`.

## D-004 — Órdenes por WebSocket y cuadros por memoria compartida (2026-12-24)
- **Decisión:** `control` es el único servidor de WebSocket, en `127.0.0.1`, con una clave nueva en cada arranque. Los cuadros van en un anillo de memoria compartida con versión, tamaño, formato, número y hora de captura.
- **Motivo:** M-001. El mismo WebSocket sirve para la ventana, Stream Deck y futuras integraciones.
- **Por comprobar:** compartir la textura de la tarjeta de video entre `engine` y `broadcast` evitaría copias. Si no funciona, se usa la memoria compartida ya medida.

## D-005 — Plugin de OBS y cámara virtual (2026-12-24)
- **Decisión:** hacer los dos. El plugin es la salida principal para transmitir.
- **Motivo:** la cámara virtual no lleva audio ni transparencia, y exige Windows 11. El plugin no sirve para Zoom ni Meet.
- **Cámara virtual:** su DLL la cargan servicios de Windows con otra cuenta. Se registra con permiso de administrador y debe vivir fuera de la carpeta del usuario. Cómo comparte memoria con `engine` a través de esa frontera se resuelve en la prueba 0.2.

## D-006 — Una sola conexión para USB y WiFi (2026-12-24)
- **Decisión:** el mismo protocolo cifrado sobre TCP en los dos casos. Por USB pasa por `adb`, que solo admite TCP.
- **Motivo:** un solo código que probar.
- **Se revisa si:** la prueba 0.1 muestra atrasos por WiFi. La alternativa sería UDP con corrección de pérdidas, solo para WiFi.

## D-007 — Sin micrófono virtual propio (2026-12-24)
- **Decisión:** el audio llega a OBS por el plugin. Para otros programas se podrá elegir un cable virtual ya instalado.
- **Motivo:** un micrófono virtual es un driver de Windows. Firmarlo exige un certificado de pago y pasar por Microsoft.

## D-008 — Clean Code con revisión automática (2026-12-24)
- **Decisión:** las reglas del apartado 8 del plan se comprueban en cada cambio con detekt, ktlint, clang-tidy, clang-format y una prueba de capas.
- **Motivo:** una regla que nadie revisa se pierde. Ninguna app de la casa tiene hoy esta revisión.

## D-009 — Camera2 en lugar de CameraX (2026-12-24)
- **Decisión:** la app de Android usa Camera2 directamente. Cambia lo que decía el plan.
- **Motivo:** la imagen va a la vez a la pantalla y al compresor, con ISO, obturador y enfoque manuales. Con CameraX cada control manual pasa por su puente hacia Camera2, y además decide por su cuenta los tamaños.
- **Consecuencia:** más código propio para abrir y recuperar la cámara. Todo está en `CameraRig` y `CameraRequests`.

## D-010 — Un solo programa que se abre a sí mismo como cada servicio (2026-12-24)
- **Decisión:** `CamaraSC.exe` es la ventana, y con `--servicio=control` o `--servicio=link` es ese servicio, en su propio proceso. `engine.exe` va aparte porque es C++.
- **Motivo:** tres programas de Java instalados por separado repetirían el mismo entorno de Java en el disco. Los procesos siguen siendo independientes: si uno se cae, los demás siguen.

## D-011 — El estado se reparte completo; no hay órdenes sueltas (2026-12-24)
- **Decisión:** `control` manda el estado entero en cada cambio y cada servicio lo compara con lo que tiene.
- **Motivo:** quien se cae y vuelve queda al día con un solo mensaje. La prueba completa lo comprueba matando `engine` y `link` a media transmisión.

## D-012 — Primero Android y Windows; después iPhone y Mac (2026-12-24)
- **Decisión:** se termina el plan con Android y Windows, y luego se agregan iPhone, iPad y Mac.
- **Preparado desde ahora:** las reglas del lado del teléfono (`libs/kotlin/phone-link`, parte común) y los contratos no dependen de Android ni de Windows.

## D-013 — Una dirección de red solo para pruebas (2026-12-24)
- **Decisión:** `CAMARASC_LISTEN=127.0.0.1` hace que `link` solo acepte conexiones de la propia PC.
- **Motivo:** las pruebas abren los servicios de verdad, y así Windows no pregunta por el firewall.

## D-014 — Cada servicio pertenece al `control` que lo abrió (2026-12-24)
- **Decisión:** `link` y `engine` se cierran en cuanto aparece otro `control`, o tras 10 segundos sin el suyo. La ventana sí sigue a cualquiera.
- **Motivo:** al matar `control` con la ventana abierta, los servicios viejos se quedaban con el nuevo, ocupaban el puerto y los nuevos no podían abrir.
- **También:** un servicio que truena termina con código 1. Antes, el programa instalado enseñaba un aviso de Windows y nadie lo reabría.

## D-015 — El teléfono pregunta antes de aceptar una PC desconocida (2026-12-24)
- **Decisión:** una invitación que llega por el enlace `camarasc://` pide permiso en pantalla. Escanear el código QR no lo pide.
- **Motivo:** ese enlace lo puede abrir cualquier app del teléfono, y aceptarlo da la cámara y el micrófono.

## M-001 — Mediciones iniciales en la PC de desarrollo (2026-12-24)

Ryzen 7 7735HS con gráficos integrados Radeon, 13.7 GB de memoria útil, Windows 11 compilación 26300. LLVM-MinGW (clang 23.1.7) y FFmpeg 9.0.2.

**Pasar cuadros NV12 entre dos procesos.** Desde que se empieza a escribir hasta que el otro proceso tiene su copia. 15 segundos por fila, sin otra carga preparada.

| Cuadros | Camino | p50 | p99 | Máximo | Procesador de los dos procesos (de un núcleo) |
|---|---|---|---|---|---|
| 1080p60 | Memoria compartida | 0.34 ms | 0.64 ms | 2.57 ms | 2.7 % |
| 1080p60 | TCP local | 0.90 ms | 6.93 ms | 11.21 ms | 6.1 % |
| 4K30 | Memoria compartida | 1.49 ms | 2.52 ms | 9.37 ms | 5.6 % |
| 4K30 | TCP local | 3.65 ms | 13.44 ms | 39.73 ms | 11.6 % |
| 4K60 | Memoria compartida | 1.45 ms | 2.37 ms | 9.54 ms | 8.0 % |
| 4K60 | TCP local | 3.56 ms | 11.89 ms | 26.28 ms | 22.9 % |

**Tarjeta de video.** Velocidad máxima con una imagen de prueba, 10 segundos de video y sin OBS abierto. Con OBS habrá menos margen.

| Tarea | Cuadros por segundo |
|---|---|
| Comprimir 1080p en H.264 (AMF) | 303 |
| Comprimir 1080p en HEVC (AMF) | 328 |
| Comprimir 4K en HEVC (AMF) | 90 a 95 |
| Descomprimir 1080p H.264 (D3D11VA) | unos 770 |
| Descomprimir 4K HEVC (D3D11VA) | 158 |

**Cámara virtual.** `MFIsVirtualCameraTypeSupported` responde que sí en esta PC y `MFCreateVirtualCamera` existe. LLVM-MinGW no trae su cabecera ni la incluye en su librería, así que hay que declararla y pedirla a `mfsensorgroup.dll` al arrancar. **No se creó ninguna cámara:** eso es la prueba 0.2.

**No medido:** nada con teléfono (no estaba conectado) ni con OBS (no se encontró instalado).
