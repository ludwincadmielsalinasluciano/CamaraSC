# Contrato: memoria compartida de cuadros y audio

Versión **1**. Implementación: `libs/native/framebus` (C++) y `libs/kotlin/framebus` (Kotlin, solo lectura).

Un escritor y cualquier cantidad de lectores. Nadie espera a nadie: el escritor nunca se detiene por un lector lento, y el lector siempre toma lo más reciente.

## Buses

| Nombre | Contenido | Lo crea | Lo leen |
|---|---|---|---|
| `Local\CamaraSC.Program` | Imagen final, NV12 | `engine` | Plugin de OBS, `broadcast` |
| `Local\CamaraSC.Preview` | Imagen final reducida, BGRA | `engine` | `studio` |
| `Local\CamaraSC.Audio` | Audio del teléfono, PCM de 16 bits | `engine` | Plugin de OBS, `broadcast` |
| `Global\CamaraSC.VirtualCamera` | Imagen final, NV12 | la cámara virtual | la cámara virtual |

El último va al revés: la cámara virtual corre en un servicio de Windows, y solo ese servicio puede crear memoria visible para otras cuentas. `engine` lo abre cuando existe y escribe en él. Así solo se copian cuadros mientras alguien usa la cámara.

## Distribución (little-endian)

Cabecera del bus, 64 bytes:

| Byte | Tipo | Campo |
|---|---|---|
| 0 | u32 | `magic` = `0x42435343` (`CSCB`) |
| 4 | u32 | `version` = 1 |
| 8 | u32 | `slotCount` |
| 12 | u32 | `slotBytes`: datos que caben en cada espacio |
| 16 | u64 | `latest`: número del último cuadro publicado, 0 si no hay |
| 24 | u64 | `writerBeatMs`: última señal de vida del escritor (`GetTickCount64`) |
| 32 | u32 | `requestWidth`: tamaño que pide la cámara virtual, 0 si nada |
| 36 | u32 | `requestHeight` |
| 40 | u32 | `requestFps` |
| 44 | u32 | reservado |
| 48 | u64 | `readerBeatMs`: última señal de vida de algún lector. Sin lectores, `engine` no copia cuadros |
| 56 | u64 | reservado |

Después van `slotCount` espacios. Cada uno mide `64 + slotBytes`, redondeado a 64:

| Byte | Tipo | Campo |
|---|---|---|
| 0 | u64 | `guard`: impar mientras se escribe |
| 8 | u64 | `sequence` |
| 16 | i64 | `captureUs`: hora de captura, en el reloj del teléfono |
| 24 | i64 | `clockOffsetUs`: cuánto sumar para pasar al reloj de la PC |
| 32 | u32 | `width` (audio: cuadros de muestra) |
| 36 | u32 | `height` (audio: canales) |
| 40 | u32 | `stride` (audio: muestras por segundo) |
| 44 | u32 | `format`: 1 = NV12, 2 = BGRA, 3 = PCM s16 |
| 48 | u32 | `dataBytes` |
| 52 | — | reservado |
| 64 | | datos |

El cuadro número `n` va en el espacio `n % slotCount`.

## Leer sin bloquear

1. Leer `latest`. Si no cambió, esperar.
2. Leer `guard`. Si es impar, volver al paso 1.
3. Copiar los datos.
4. Leer `guard` otra vez. Si cambió, el escritor pasó por encima: volver al paso 1.

## Avisos

Dos eventos de reinicio manual, `<nombre>.Even` y `<nombre>.Odd`. Al publicar `n`, el escritor enciende el de su paridad y apaga el otro. Quien ya tiene `n` espera el de `n + 1`. La espera lleva siempre un límite de tiempo: el aviso ahorra procesador, pero el dato que manda es `latest`.

Si `writerBeatMs` lleva más de 1 segundo sin cambiar, el escritor se da por caído.
