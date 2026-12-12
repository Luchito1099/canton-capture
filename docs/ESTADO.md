# Estado del proyecto

Claude Code actualiza este archivo al cerrar cada fase.

| Fase | Estado | Notas |
| --- | --- | --- |
| 0 · Informe y plan | Pendiente | |
| 1 · Captura offline (Android) | Hecha, por probar en teléfono | APK en Releases. Faltan las pruebas de aceptación en el equipo real (modo avión 20 puestos, pantalla apagada 10 min, cierre forzado, batería 6 h) |
| 2 · Backend y subida reanudable | Cliente hecho en la app; servidor pendiente | La app ya implementa la API v1 de la spec (PUT stands, uploads por partes, complete, close) |
| 3 · Pipeline de IA y web de revisión | Pendiente | |
| 4 · Extras | Pendiente | |

## Decisiones tomadas

- Base local con SQLite del sistema en vez de Room (mismo esquema, sin KSP).
- Audio AAC-ADTS: un cierre forzado no corrompe el segmento en curso.
- Video sin pista de audio: el audio del puesto ya se graba de corrido.
- APK compilado y publicado por GitHub Actions en cada push a `main`. Ver `android/README.md`.

## Preguntas abiertas
Ver la última sección de docs/SPEC.md.
