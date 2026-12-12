# Prompt maestro para Claude Code

Pega el bloque de abajo al iniciar la sesión, desde la raíz de este repo.

```text
Vas a construir "Cantón Capture": una app para registrar proveedores y productos
en la Feria de Cantón caminando, sin escribir. La especificación completa está en
docs/SPEC.md. Léela entera antes de hacer nada.

PRINCIPIO DEL PRODUCTO (no negociable)
- En el puesto el usuario solo hace 3 cosas: disparar foto/video, marcar estrella,
  pasar al siguiente puesto. Cero texto, cero formularios, cero esperas.
- El audio se graba de corrido por puesto. La IA arma las fichas después, en el
  servidor.
- Offline primero: capturar nunca depende de red ni de IA. Nada se pierde si la
  app se cierra, el teléfono se reinicia o se corta la subida.
- Cada dato que extrae la IA guarda su evidencia (media_id + rango de tiempo o
  foto + cita textual). Sin evidencia el campo queda null y se lista como faltante.
  Prohibido inventar o completar por contexto.

CÓMO TRABAJAMOS
- Informe primero, yo apruebo. Antes de escribir código de cada fase entrégame un
  mini-informe: qué vas a hacer, archivos, librerías elegidas con su versión
  actual verificada en la documentación oficial, riesgos y cómo lo vas a probar.
  Espera mi OK.
- No asumas APIs de memoria: verifica en la doc vigente todo lo de Android
  (foreground service de micrófono, CameraX, WorkManager, permisos por versión)
  y los modelos y precios de transcripción y visión antes de proponerlos.
- Commits convencionales, pequeños, uno por cambio lógico. Mini-reporte al cerrar
  cada fase: qué quedó, qué no, cómo probarlo paso a paso en mi teléfono.
- Si algo de la spec es inviable o hay una opción claramente mejor, dímelo con
  alternativas antes de desviarte. No agregues funciones que no están en la spec.
- Secretos solo por variables de entorno. Nunca en el repo ni en la app.

REPO (monorepo)
- android/   app Kotlin (captura)
- server/    Django + Postgres + worker (sync, pipeline IA, web de revisión)
- docs/      SPEC.md, decisiones (ADR cortos), runbook de despliegue en Coolify

ORDEN DE TRABAJO
Fase 0: informe general y plan (sin código). Incluye preguntas abiertas de la spec.
Fase 1: captura offline en Android.
Fase 2: backend + subida reanudable.
Fase 3: pipeline de IA + web de revisión de la noche.
Fase 4: extras (detección en vivo en el teléfono, mensaje WeChat, envío al Dashboard).
Cada fase tiene criterios de aceptación en la spec: no la des por cerrada sin
demostrarlos.

EMPIEZA AHORA por la Fase 0: lee docs/SPEC.md y entrégame el informe. No escribas
código todavía.
```

Sesiones siguientes:

```text
Lee docs/SPEC.md y docs/ESTADO.md y continúa con la fase N; informe primero.
```
