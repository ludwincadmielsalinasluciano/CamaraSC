# Contrato: teléfono ↔ PC, y `link` → `engine`

Versión **1**. Implementación: `libs/kotlin/contracts` (mensajes y paquetes), `libs/kotlin/phone-link` (el lado del teléfono), `services/link` (el lado de la PC) y `libs/native/protocol` (C++).

## Conexión

- El teléfono se conecta a la PC por TCP, puerto **9960**, con **TLS 1.3** (1.2 en Android 9 o anterior, que no trae el 1.3). Por USB llega a `127.0.0.1:9960` a través de `adb reverse`; por WiFi, a la dirección de la PC. El resto es idéntico.
- La PC usa un certificado propio. El teléfono solo acepta el que tenga la huella que recibió al emparejar.
- `link` → `engine` usa los mismos paquetes, sin cifrar, por la tubería local `\\.\pipe\CamaraSC.Media`.

## Emparejar

El código QR (WiFi) o `adb` (USB) entregan al teléfono:

```
camarasc://pair?v=1&host=192.168.1.20&port=9960&pin=<huella SHA-256 en hexadecimal>&code=<código de un solo uso>
```

El teléfono presenta `code` en su `hello`. La PC responde con `welcome` y una clave (`key`) que el teléfono guarda para las próximas veces. Un código tiene 128 bits al azar, sirve una vez y caduca a los 5 minutos.

`welcome` también trae `addresses`, las direcciones de la PC en la red: un teléfono emparejado por cable puede conectarse después por WiFi sin escanear nada.

Quien entrega una invitación por el enlace `camarasc://` puede ser el cable o cualquier otra app del teléfono. Por eso el teléfono **pregunta** antes de aceptar una PC que no conoce. Un código escaneado con la cámara no necesita esa pregunta.

### Volver a invitar por el cable

`adb` avisa cuando se conecta un teléfono, pero no cuando el usuario abre la app con el cable ya puesto ni cuando la PC lo acaba de olvidar. Para eso, un teléfono **sin PC** toca a la puerta: abre la conexión por el cable, manda `knock` y se va.

- El teléfono todavía no sabe con quién habla, así que acepta cualquier certificado, `knock` no dice nada de él y no toma en cuenta la respuesta.
- La PC contesta `rejected` (`not-paired`) y, solo si el aviso llegó por el cable, manda otra invitación **por `adb`**, como siempre. El usuario decide en el teléfono.
- La PC no invita a los teléfonos que ya están conectados, ni más de una vez cada 3 segundos. El teléfono no insiste después de un «No».

## Paquete

Cabecera de 16 bytes, little-endian, seguida del contenido:

| Byte | Tipo | Campo |
|---|---|---|
| 0 | u8 | `type` |
| 1 | u8 | `flags`: bit 0 = cuadro clave |
| 2 | u16 | `source`: número de teléfono. Lo pone `link`; el teléfono manda 0 |
| 4 | u32 | `length` del contenido, hasta 16 MiB |
| 8 | i64 | `timeUs`: hora de captura en el reloj del teléfono |

| `type` | Nombre | Contenido |
|---|---|---|
| 1 | Json | Mensaje en UTF-8 (abajo) |
| 2 | VideoConfig | `codec` u8 (1 = H.264, 2 = HEVC), reservado u8, `rotation` u16, `width` u16, `height` u16, y los parámetros del códec en Annex B |
| 3 | VideoFrame | Un cuadro comprimido, Annex B |
| 4 | AudioConfig | `sampleRate` u32, `channels` u16, `bits` u16 |
| 5 | AudioChunk | PCM entrelazado de 16 bits |
| 6 | SourceGone | Vacío. Solo de `link` a `engine` |
| 7 | Clock | `offsetUs` i64. Solo de `link` a `engine` |
| 8 | Ping | `timeUs` lleva la hora de quien pregunta |
| 9 | Pong | Repite el `timeUs` del Ping. Contenido: hora propia, i64 |

Un `type` desconocido se ignora, para que una versión nueva pueda hablar con una vieja.

## Mensajes JSON

El campo `type` dice cuál es. Hay un ejemplo de cada uno en [`examples/phone/`](examples/phone).

| Mensaje | Sentido | Para qué |
|---|---|---|
| `hello` | teléfono → PC | Presentarse, con `code` o `key` |
| `knock` | teléfono → PC | Avisar por el cable que hay un teléfono sin PC |
| `welcome` | PC → teléfono | Aceptado |
| `rejected` | PC → teléfono | Rechazado, con motivo |
| `capabilities` | teléfono → PC | Qué cámaras y controles tiene. En cada tamaño, `speeds` son los cuadros por segundo que sostiene; si no viene, vale `maxFps` |
| `camera.apply` | PC → teléfono | Ajustes que debe usar |
| `phone.status` | teléfono → PC | Batería, temperatura, cuadros por segundo y perdidos. `issue` dice qué falla: `camera-taken`, `camera-failed`, `encoder-failed`, `too-slow` o `microphone-failed` |
| `keyframe.request` | PC → teléfono | Pedir un cuadro completo |

## Atrasos

Si al teléfono se le juntan más de 150 ms de video sin mandar, tira lo pendiente, baja la calidad y sigue con un cuadro clave. Un cuadro que depende de otro perdido nunca se manda.
