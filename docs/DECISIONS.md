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
- **También (2026-12-25):** `CAMARASC_USB=no` hace que `link` no use el cable. Sin eso, la prueba completa invitaba al teléfono real que estuviera conectado, y al aceptar se quedaba buscando una PC que ya no existía.

## D-014 — Cada servicio pertenece al `control` que lo abrió (2026-12-24)
- **Decisión:** `link` y `engine` se cierran en cuanto aparece otro `control`, o tras 10 segundos sin el suyo. La ventana sí sigue a cualquiera.
- **Motivo:** al matar `control` con la ventana abierta, los servicios viejos se quedaban con el nuevo, ocupaban el puerto y los nuevos no podían abrir.
- **También:** un servicio que truena termina con código 1. Antes, el programa instalado enseñaba un aviso de Windows y nadie lo reabría.

## D-015 — El teléfono pregunta antes de aceptar una PC desconocida (2026-12-24)
- **Decisión:** una invitación que llega por el enlace `camarasc://` pide permiso en pantalla. Escanear el código QR no lo pide.
- **Motivo:** ese enlace lo puede abrir cualquier app del teléfono, y aceptarlo da la cámara y el micrófono.
- **También (2026-12-25):** si vuelve a invitar la PC de siempre, se quita la pregunta pendiente de otra. Y si la PC rechaza un código viejo justo cuando llega una invitación nueva, la nueva se conserva; antes se borraban las dos.

## D-016 — La vista previa nunca hace esperar a la salida (2026-12-25)
- **Decisión:** la vista previa se pide a la tarjeta de video y se recoge en el cuadro siguiente, solo si ya está. `engine` trabaja con prioridad alta en la tarjeta.
- **Motivo:** esperarla detenía todo cuando otro programa usaba la tarjeta. Con el teléfono real y la tarjeta ocupada, la salida bajaba a 7 cuadros por segundo; ahora se queda en 26, sin tirar ninguno (M-002).
- **Consecuencia:** la vista previa va un cuadro atrás. OBS y la cámara virtual no.

## D-017 — Un cuadro va tarde solo si detrás espera más video (2026-12-25)
- **Decisión:** `engine` decide si salta un cuadro mirando si ya llegó otro de video. Antes contaba los bytes pendientes.
- **Motivo:** los paquetes de sonido también contaban, y se tiraban cuadros que iban a tiempo.

## D-018 — Cada control manual se detecta por separado (2026-12-25)
- **Decisión:** exposición y enfoque manuales se ofrecen si el teléfono anuncia los controles que cada uno necesita, sin exigir la etiqueta `MANUAL_SENSOR`.
- **Motivo:** el Galaxy A34 no anuncia esa etiqueta, pero obedece ISO, obturador y enfoque. Se comprobó en los datos de cada toma y en la imagen.

## D-019 — El compresor del teléfono trabaja a su velocidad máxima (2026-12-25)
- **Decisión:** se le pide el ritmo más alto que admite (`KEY_OPERATING_RATE`, hasta 240), aunque se manden 30 cuadros.
- **Motivo:** si no, se toma su tiempo entre cuadros. Fue lo único que bajó el retraso del teléfono de forma clara; quitar la reducción de ruido o cambiar el tipo de toma ganó 4 ms o nada.

## D-020 — Un solo reintento para recuperar la cámara (2026-12-25)
- **Decisión:** `CameraRig` ignora los avisos de una cámara que ya soltó, y nunca tiene más de un reintento pendiente.
- **Motivo:** cuando otra app tiene la cámara, Android avisa dos veces de cada intento fallido. Cada aviso programaba otro reintento y se duplicaban cada segundo: la app terminaba abriendo y cerrando la cámara diez veces por segundo, y la imagen no volvía nunca.
- **Cómo se revisa:** solo con un teléfono. Con CamaraSC transmitiendo, se abre la app Cámara más de 10 segundos y se cierra.

## D-021 — El programa armado vigila lo que lleva dentro (2026-12-25)
- **Decisión:** `createDistributable` declara como entrada el motor, las DLL y la app de Android.
- **Motivo:** Compose no los vigila. Si solo cambiaba el motor, Gradle decía que todo estaba al día y el instalador salía con el viejo.

## D-022 — De fábrica se ve la toma completa (2026-12-25)
- **Decisión:** «Llenar la pantalla» viene apagado. Si la forma del teléfono y la de la salida no coinciden, quedan franjas negras.
- **Motivo:** la salida es horizontal y el teléfono suele estar de pie. Llenarla dejaba ver solo el 32 % de la toma, y parecía que la cámara estaba mal.
- **Consecuencia:** con el teléfono acostado no cambia nada: la imagen ya llenaba sin recortar.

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

## M-002 — Primer teléfono real (2026-12-25)

Galaxy A34 5G (SM-A346M, Android 17) con la PC de M-001. Cámara trasera, 1080p a 30, H.264, cuarto con poca luz. El retraso va desde que la cámara captura hasta que el cuadro está listo para OBS; no incluye a OBS ni a la pantalla.

| Conexión | Cuadros por segundo | Perdidos | Retraso p50 | Retraso p99 |
|---|---|---|---|---|
| Cable, antes de los cambios | 30.0 | 0 | 122 ms | 133 ms |
| Cable | 30.0 | 0 | 107 ms | 126 a 132 ms |
| WiFi (802.11ac, −50 dBm) | 30.0 | 0 | 110 ms | 135 ms |

**La meta de 100 ms por cable no se alcanza por unos 7 ms.** Entre 85 y 90 ms son del teléfono: la cámara de Samsung entrega cada imagen unos 2 o 3 cuadros después de tomarla. La PC y el cable suman el resto. Falta compararlo con Camo.

**Con la tarjeta de video ocupada** por un desenfoque 4K en otro programa:

| Motor | Cuadros por segundo | Retraso p50 | Retraso p99 | Tirados |
|---|---|---|---|---|
| Antes de D-016 | 7.0 | 230 ms | 501 ms | 24 |
| Después | 26.4 | 133 ms | 291 ms | 0 |

Con un modelo de inteligencia artificial ocupando la tarjeta al 98 %, la salida baja a unos 18 cuadros por segundo y 200 ms de retraso, y vuelve a la normalidad en cuanto termina. Conviene no transmitir a la vez que eso.

**Arranque del programa armado:** 4.9 s hasta tener los servicios y 8.6 s hasta la imagen del teléfono. Con la PC saturada tardó 34 s. Los cinco procesos usan unos 630 MB.

**Cortes.** Segundos sin imagen:

| Qué pasa | Vuelve sola |
|---|---|
| Se sale de la app o se apaga la pantalla | No se corta |
| Se desconecta el cable y hay WiFi | 0.2 s, por WiFi. Al reconectar el cable regresa a él |
| Se desconecta y conecta el cable, sin WiFi | 4.8 s, casi todos de Windows reconociendo el teléfono |
| Se cae `engine` | 0.2 s |
| Se cae `link` | 3.2 s |
| Otra app usa la cámara | Unos 2 s después de que la suelta |
| Se cierra la app a la fuerza | Al abrirla o al reconectar el cable |

**Límites de este teléfono.** Samsung no deja usar a otras apps el gran angular ni el macro. El video normal llega a 30 cuadros por segundo y no ofrece estabilización.

**No medido:** OBS, la cámara virtual registrada en Windows, el emparejamiento por QR y el retraso de Camo.
