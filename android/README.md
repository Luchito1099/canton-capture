# App Android · Cantón Capture

Fase 1 (captura offline) + cliente de subida reanudable de la Fase 2.

## Instalar

Cada push a `main` compila el APK en GitHub Actions y lo publica en **Releases**
(`canton-capture-0.1.N.apk`). En el teléfono: descargar el APK, permitir "instalar apps
desconocidas" para el navegador o el gestor de archivos, e instalar. Android 8.0 o superior.

## Cómo se usa

1. Al abrir: dar permisos de cámara, micrófono y notificaciones.
2. **Empezar puesto 1**: arranca la grabación de audio continua (notificación fija).
3. En el puesto: tocar el disparador = foto; mantenerlo = video (hasta 60 s, sin audio:
   el audio ya lo graba el puesto); botones de volumen = foto; ★ = "me interesa" con su momento.
4. **Siguiente puesto**: cierra el actual y abre el siguiente al instante, con vibración.
   "Deshacer" visible 5 segundos.
5. Pausa: mantener presionado el indicador "Grabando". Si la pausa pasó de 10 minutos, al
   seguir pregunta "¿Mismo puesto o nuevo?".
6. **Hoy: N puestos** abre la lista del día con conteos, estado de subida y "Terminar el día".
7. **Ajustes** (desde Hoy): URL `https://` del servidor, token del dispositivo, nombre del viaje,
   "Subir todo con datos móviles". Sin servidor configurado, todo queda en el teléfono.

## Decisiones técnicas

| Tema | Elección | Por qué |
| --- | --- | --- |
| Audio | `MediaRecorder` AAC-ADTS mono 16 kHz 40 kbps, segmentos de 5 min | ADTS no necesita cierre: un corte deja el segmento legible hasta el último segundo |
| Segundo plano | Foreground service tipo `microphone` + wake lock parcial | La grabación sigue con pantalla apagada; Android 14+ exige el tipo |
| Cámara | CameraX: Preview + ImageCapture (JPEG completo) + VideoCapture 720p | Ligada al ciclo de vida: con pantalla apagada se libera y el audio sigue |
| Video sin audio | El micrófono lo usa la grabación del puesto | Evita conflicto entre dos grabadores |
| Base local | SQLite del sistema (WAL), mismo esquema que `docs/schema/telefono_sqlite.sql` | Tres tablas; sin procesador de anotaciones |
| Escrituras | Un solo hilo para la base | Orden estricto, sin carreras entre cámara, audio y botones |
| Subida | WorkManager, partes de 2 MB, reanuda con `GET /uploads/{id}` | Sobrevive a cierre de app y reinicio; nunca borra sin `verified` |
| Pantalla bloqueada | `showWhenLocked` | Si la app estaba al frente, vuelve directo a la cámara |

Archivos capturados: almacenamiento privado de la app (`files/media/<puesto>/`).
Se conservan todos hasta terminar el viaje (la spec no pide borrado automático en la Fase 1).

## Compilar localmente

Requiere JDK 17 y Android SDK (compileSdk 36):

```bash
cd android && ./gradlew assembleDebug
```
