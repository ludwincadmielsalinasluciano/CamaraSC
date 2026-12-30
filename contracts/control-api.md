# Contrato: API de `control`

Versión **1**. WebSocket en `ws://127.0.0.1:<puerto>/?token=<clave>`. Mensajes JSON; el campo `type` dice cuál es. Hay un ejemplo de cada uno en [`examples/control/`](examples/control).

El puerto y la clave cambian en cada arranque y están en `%LOCALAPPDATA%\CamaraSC\run\control.json`. Cada quien lee ese archivo **cada vez** que se conecta, así encuentra a `control` aunque haya reiniciado. La variable `CAMARASC_DATA` cambia la carpeta; `control` se la pasa a los servicios que abre.

Una conexión sin la clave correcta se rechaza, y también una que venga de una página web (cabecera `Origin`).

## Una sola idea

`control` guarda **un estado** y lo manda completo cada vez que cambia. Cada quien toma de ahí lo que le toca y lo aplica. No hay órdenes sueltas que se puedan perder: quien se reconecta recibe el estado y queda al día.

| Mensaje | Quién lo manda | Para qué |
|---|---|---|
| `hello` | todos, al conectarse | Decir su `role` y versión |
| `state` | `control` | El estado completo, con número de revisión |
| `report.link` | `link` | Teléfonos vistos y datos para emparejar |
| `report.engine` | `engine` | Cuadros por segundo, retraso, si la cámara virtual está en uso y qué parte de la imagen cabe en la salida (`visibleX`, `visibleY`; menos de 1 es que sobra y se puede mover) |
| `view.set` | `studio` y otros | Espejo, giro, acercamiento y encuadre |
| `output.set` | `studio` y otros | Resolución y cuadros por segundo de salida |
| `camera.set` | `studio` y otros | Ajustes de la cámara de un teléfono |
| `source.select` | `studio` y otros | Qué teléfono sale al aire |
| `phone.forget` | `studio` y otros | Desemparejar un teléfono |
| `shutdown` | `studio` | Cerrar todo |

## El estado

| Campo | Qué es | Quién lo cambia |
|---|---|---|
| `output` | Tamaño de la imagen que sale | usuario |
| `view` | Espejo, giro, acercamiento y encuadre | usuario |
| `cameras` | Ajustes pedidos a cada teléfono, ya dentro de lo que ese teléfono permite | usuario |
| `activePhone` | El teléfono al aire. Si no hay otro, el primero que se conecta | usuario |
| `forgotten` | Teléfonos que `link` debe olvidar. Salen de la lista cuando `link` ya no los reporta | usuario |
| `phones`, `pairing` | Teléfonos conocidos e invitaciones vigentes | `link` |
| `engine` | Cuadros por segundo, retraso y qué salidas están en uso | `engine` |
| `services` | Qué servicios están abiertos y cuántas veces se han reiniciado | `control` |
| `closing` | Se está cerrando todo: cada servicio termina por su cuenta | `control` |

## Reglas

- Solo `link` y `engine` mandan `report.*`. Un informe no cambia lo que el usuario eligió.
- Lo que elige el usuario se guarda en disco. Los informes no.
- `control` ignora los campos que no conoce y los mensajes de un `type` desconocido.
- Un valor fuera de rango se ajusta al límite más cercano.
- Un servicio pertenece al `control` que lo abrió. Se cierra en cuanto aparece otro (la clave de `control.json` cambió) o si pasa 10 segundos sin encontrar al suyo. Así nada queda abierto sin dueño ni repetido, y el nuevo `control` lo vuelve a abrir.
- La ventana sí sigue a cualquier `control`.
