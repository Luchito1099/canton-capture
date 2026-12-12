# Cantón Capture

App para registrar proveedores y productos en la Feria de Cantón caminando y sin escribir:
en el puesto se graba todo, la IA arma las fichas después.

## Cómo empezar

1. Crea un repo nuevo con el contenido de esta carpeta.
2. Abre Claude Code en la raíz.
3. Pega el prompt de `PROMPT.md`. Code empieza por la Fase 0 (informe, sin código).

## Qué hay aquí

| Ruta | Contenido |
| --- | --- |
| `PROMPT.md` | Prompt maestro para Claude Code |
| `docs/SPEC.md` | Especificación completa |
| `docs/ESTADO.md` | Avance por fase (lo mantiene Code) |
| `docs/schema/` | Modelo de datos del servidor y del teléfono |
| `docs/ai/` | Prompt del paso `structure` y ejemplo de su salida JSON |
| `docs/design/` | Tokens de diseño y marcado de las 3 pantallas |
| `android/` | App Kotlin (vacío, lo crea Code en la Fase 1) |
| `server/` | Django + worker (vacío, lo crea Code en la Fase 2) |
