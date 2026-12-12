# Spec app de captura Cantón — para Claude Code

Dec 12, 2026 · @Luchito

## Cómo usar este documento

Este documento es la especificación completa de la app: guárdalo en el repo nuevo como `docs/SPEC.md` y pega en Claude Code el prompt de la sección siguiente. El diseño visual de referencia está en el canvas [App de captura rápida — Cantón](https://claude.ai/artifact/TvX4dmbbk81wfpoB6Kb2Y5).

La app tiene una sola idea: **en el puesto se graba todo y no se escribe nada; la IA arma las fichas después**. Cualquier función que agregue un toque más durante la captura va en contra del producto.

Decisiones ya tomadas en esta spec:

| Decisión | Elección | Por qué |
| --- | --- | --- |
| Cliente de captura | App Android nativa (Kotlin) | Grabar audio con pantalla apagada, disparar con el botón de volumen y subir en segundo plano no son confiables en una PWA |
| Revisión de la noche | Páginas web servidas por el backend | Se itera rápido, se ve igual en celular y PC, y no hay que recompilar la app |
| Backend | Proyecto Django nuevo y separado del Dashboard | No toca producción; se integra después por API |
| IA | Toda en el servidor, nunca desde el teléfono | Desde China muchas APIs de IA y de Google no responden; el servidor está fuera |
| Conexión | Offline primero, subida reanudable | En la feria la señal falla; nada se pierde ni se bloquea por falta de red |
| Datos de IA | Cada dato lleva su evidencia (segundo del audio o foto) | Sin evidencia el dato queda vacío y aparece como "falta", nunca inventado |

## Prompt maestro para Claude Code

Pega este bloque tal cual al iniciar la sesión, con `docs/SPEC.md` ya en el repo.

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

Para las sesiones siguientes basta con: *"Lee docs/SPEC.md y docs/ESTADO.md y continúa con la fase N; informe primero."* Pídele a Code que mantenga `docs/ESTADO.md` al día al cerrar cada fase.

## Arquitectura y stack

Son tres piezas: una app Android que captura y guarda en el teléfono, un servidor que recibe y procesa, y una web donde se revisa el resultado.

Recorrido de un puesto, de principio a fin:

1. **Captura (teléfono).** Al abrir un puesto arranca la grabación de audio. Cada foto, video y estrella se guarda con su hora exacta y su desfase en milisegundos desde el inicio del puesto.
2. **Cierre.** "Siguiente puesto" cierra el actual, lo deja en cola de subida y abre el siguiente sin pausa.
3. **Subida.** Un proceso en segundo plano sube por partes cuando hay red: primero datos del puesto, luego audio, fotos y al final video (video solo con wifi).
4. **Proceso (servidor).** Con todos los archivos del puesto arriba, un worker transcribe el audio, lee las fotos, arma proveedor y productos con evidencia, busca duplicados en otros puestos y redacta el mensaje de seguimiento.
5. **Revisión (web).** El resumen del día y la ficha de cada puesto se ven en la web; ahí se confirma o se corrige.

| Pieza | Tecnología propuesta | Notas |
| --- | --- | --- |
| App de captura | Kotlin, Jetpack Compose, CameraX, Room, WorkManager, foreground service de micrófono | Code verifica versiones y permisos vigentes en la Fase 0 |
| Audio | AAC mono 16 kHz, 32–48 kbps, en segmentos de 5 min | Un corte o cierre forzado pierde como máximo el segmento en curso |
| Fotos y video | JPEG a resolución completa; video 720p, clips de hasta 60 s | El original nunca se recomprime en el teléfono |
| Backend | Django + Postgres, API JSON, worker con cola en Redis | Proyecto nuevo, desplegado en Coolify como el resto |
| Archivos | Backblaze B2 (S3) | El teléfono sube al servidor, y el servidor a B2 |
| Transcripción | Modelo de voz a texto con tiempos por segmento, multilingüe (es, en, zh) | Code compara opciones y precios actuales y propone una |
| Visión y estructurado | Modelo multimodal vía API, con salida JSON validada | Mismo criterio: propuesta con costo estimado por puesto |
| Web de revisión | Plantillas Django + HTMX, mismos colores del Dashboard | Instalable como acceso directo; abre desde la app |

Reglas de arquitectura:

- Los IDs de puesto y de archivo son UUID generados en el teléfono. Todas las llamadas son idempotentes: repetir una subida nunca duplica nada.
- El teléfono no borra un archivo hasta que el servidor confirma su hash SHA-256.
- El teléfono no llama a ningún servicio de terceros: solo a tu servidor.
- El pipeline se puede volver a correr sobre un puesto sin perder las correcciones hechas a mano.

## Esquema de datos

El servidor guarda la verdad; el teléfono guarda solo lo capturado y el estado de subida.

### Servidor (Postgres)

```sql
-- Un viaje o feria. Todo cuelga de aquí.
CREATE TABLE trip (
  id          uuid PRIMARY KEY,
  name        text NOT NULL,            -- 'Cantón abril 2027'
  city        text,
  starts_on   date,
  ends_on     date,
  created_at  timestamptz NOT NULL DEFAULT now()
);

-- Una visita a un puesto = una grabación continua.
CREATE TABLE stand (
  id            uuid PRIMARY KEY,        -- generado en el teléfono
  trip_id       uuid NOT NULL REFERENCES trip(id),
  seq           int  NOT NULL,           -- Puesto 1, 2, 3… del día
  day           date NOT NULL,
  started_at    timestamptz NOT NULL,
  ended_at      timestamptz,
  starred       boolean NOT NULL DEFAULT false,
  booth_code    text,                    -- '11.2 C23', leído del letrero
  supplier_id   uuid REFERENCES supplier(id),
  status        text NOT NULL DEFAULT 'uploading',
    -- uploading | uploaded | processing | ready | needs_review | confirmed | failed
  summary       text,                    -- 1-2 líneas escritas por la IA
  missing       text[] NOT NULL DEFAULT '{}',  -- ['lead_time','sample','price:<product_id>']
  device_id     text,
  app_version   text,
  UNIQUE (trip_id, day, seq)
);

-- Cada archivo capturado.
CREATE TABLE media (
  id            uuid PRIMARY KEY,        -- generado en el teléfono
  stand_id      uuid NOT NULL REFERENCES stand(id),
  kind          text NOT NULL,           -- audio | photo | video
  captured_at   timestamptz NOT NULL,
  offset_ms     int  NOT NULL,           -- desde stand.started_at
  duration_ms   int,                     -- audio y video
  segment_idx   int,                     -- audio: orden del segmento
  mime          text NOT NULL,
  bytes         bigint NOT NULL,
  sha256        text NOT NULL,
  storage_key   text,                    -- ruta en B2, null hasta completar
  width int, height int,
  photo_role    text,                    -- sign | card | product | label | qr | other (IA)
  ocr_text      text,
  ai_caption    text,
  uploaded_at   timestamptz
);

-- Marcas de estrella con su momento dentro del puesto.
CREATE TABLE mark (
  id         uuid PRIMARY KEY,
  stand_id   uuid NOT NULL REFERENCES stand(id),
  kind       text NOT NULL DEFAULT 'star',
  offset_ms  int  NOT NULL
);

CREATE TABLE transcript_segment (
  id         bigserial PRIMARY KEY,
  stand_id   uuid NOT NULL REFERENCES stand(id),
  media_id   uuid NOT NULL REFERENCES media(id),
  start_ms   int  NOT NULL,              -- relativo al inicio del puesto
  end_ms     int  NOT NULL,
  lang       text,                       -- es | en | zh
  text       text NOT NULL,
  confidence real
);

CREATE TABLE supplier (
  id          uuid PRIMARY KEY,
  trip_id     uuid NOT NULL REFERENCES trip(id),
  name        text,
  booth_code  text,
  wechat      text,
  phone       text,
  email       text,
  website     text,
  card_media_id uuid REFERENCES media(id),
  sign_media_id uuid REFERENCES media(id)
);

CREATE TABLE product (
  id              uuid PRIMARY KEY,
  stand_id        uuid NOT NULL REFERENCES stand(id),
  supplier_id     uuid REFERENCES supplier(id),
  name            text NOT NULL,
  category_path   text,                  -- 'Deporte > Soportes > Tobillo'
  brand_target    text,                  -- novafit | novashop | klynea | otro
  description     text,
  price           numeric(12,4),         -- precio base tal como se dijo
  currency        text,                  -- USD | CNY
  price_usd       numeric(12,4),         -- normalizado
  fx_rate         numeric(12,6),
  price_tiers     jsonb NOT NULL DEFAULT '[]',  -- [{"min_qty":3000,"price":1.60}]
  moq             int,
  lead_time_days  int,
  accepts_logo    boolean,
  sample_terms    text,
  materials       text,
  starred         boolean NOT NULL DEFAULT false,
  status          text NOT NULL DEFAULT 'ai_draft', -- ai_draft | confirmed | rejected
  confidence      real,
  missing         text[] NOT NULL DEFAULT '{}',
  duplicate_group uuid,                  -- mismo producto visto en otros puestos
  edited_fields   text[] NOT NULL DEFAULT '{}'  -- campos corregidos a mano: la IA no los pisa
);

-- De dónde salió cada dato. Sin fila aquí, el campo debe ser null.
CREATE TABLE product_evidence (
  id          bigserial PRIMARY KEY,
  product_id  uuid NOT NULL REFERENCES product(id) ON DELETE CASCADE,
  field       text NOT NULL,             -- price | moq | lead_time_days | …
  source      text NOT NULL,             -- audio | photo | manual
  media_id    uuid REFERENCES media(id),
  start_ms    int, end_ms int,           -- si es audio
  quote       text                       -- cita textual corta
);

CREATE TABLE product_media (
  product_id uuid REFERENCES product(id) ON DELETE CASCADE,
  media_id   uuid REFERENCES media(id),
  is_cover   boolean NOT NULL DEFAULT false,
  PRIMARY KEY (product_id, media_id)
);

CREATE TABLE followup (
  id         uuid PRIMARY KEY,
  stand_id   uuid NOT NULL REFERENCES stand(id),
  channel    text NOT NULL DEFAULT 'wechat',
  text_en    text,
  text_zh    text,
  asks       text[] NOT NULL DEFAULT '{}',
  copied_at  timestamptz
);

CREATE TABLE job (
  id          bigserial PRIMARY KEY,
  stand_id    uuid NOT NULL REFERENCES stand(id),
  step        text NOT NULL,   -- transcribe | vision | structure | dedupe | followup
  status      text NOT NULL,   -- queued | running | done | failed
  attempts    int  NOT NULL DEFAULT 0,
  model       text,
  cost_usd    numeric(10,4),
  error       text,
  started_at  timestamptz, finished_at timestamptz
);

-- Subidas por partes.
CREATE TABLE upload (
  id            uuid PRIMARY KEY,
  media_id      uuid NOT NULL UNIQUE,
  bytes_total   bigint NOT NULL,
  chunk_size    int NOT NULL,
  chunks_done   int[] NOT NULL DEFAULT '{}',
  completed_at  timestamptz
);
```

### Teléfono (Room / SQLite)

```sql
CREATE TABLE stand_local (
  id TEXT PRIMARY KEY, trip_id TEXT, seq INTEGER, day TEXT,
  started_at INTEGER, ended_at INTEGER, starred INTEGER DEFAULT 0,
  state TEXT   -- capturing | closed | synced
);
CREATE TABLE media_local (
  id TEXT PRIMARY KEY, stand_id TEXT, kind TEXT,
  captured_at INTEGER, offset_ms INTEGER, duration_ms INTEGER, segment_idx INTEGER,
  local_path TEXT, mime TEXT, bytes INTEGER, sha256 TEXT,
  upload_id TEXT, chunks_done TEXT,       -- '0,1,2'
  state TEXT   -- recording | ready | uploading | uploaded | verified
);
CREATE TABLE mark_local (
  id TEXT PRIMARY KEY, stand_id TEXT, kind TEXT, offset_ms INTEGER, synced INTEGER DEFAULT 0
);
```

Un archivo local se borra solo en estado `verified` y cuando el espacio libre baja de un umbral configurable; por defecto se conserva hasta terminar el viaje.

## API de sincronización

La API es pequeña y toda idempotente: el teléfono puede repetir cualquier llamada sin efectos dobles. Autenticación con un token de dispositivo en el encabezado `Authorization: Bearer`; hay un solo usuario.

| Método y ruta | Para qué | Notas |
| --- | --- | --- |
| `PUT /api/v1/stands/{id}` | Crear o actualizar un puesto | Cuerpo: trip\_id, seq, day, started\_at, ended\_at, starred, marks\[\] |
| `POST /api/v1/uploads` | Iniciar la subida de un archivo | Cuerpo: media\_id, stand\_id, kind, mime, bytes, sha256, captured\_at, offset\_ms, duration\_ms, segment\_idx. Devuelve upload\_id y chunk\_size. Si ya existe, devuelve el mismo |
| `GET /api/v1/uploads/{id}` | Saber qué partes ya llegaron | Para reanudar tras un corte |
| `PUT /api/v1/uploads/{id}/chunks/{n}` | Subir una parte | Cuerpo binario; partes de 2 MB por defecto |
| `POST /api/v1/uploads/{id}/complete` | Cerrar la subida | El servidor arma el archivo, verifica SHA-256 y lo pasa a B2. Responde `verified: true` |
| `POST /api/v1/stands/{id}/close` | Avisar que el puesto está completo | Cuerpo: lista de media\_id esperados. Encola el pipeline cuando todos están verificados |
| `GET /api/v1/sync/status` | Estado para la app | Puestos subidos, en proceso y listos del día |
| `GET /api/v1/days/{day}` | Resumen del día | Lo usa la web de revisión |
| `GET /api/v1/stands/{id}` | Puesto completo | Proveedor, productos, evidencia, faltantes, mensaje |
| `PATCH /api/v1/products/{id}` | Corregir un campo | Marca el campo en edited\_fields y crea evidencia `manual` |
| `POST /api/v1/products/{id}/confirm` | Confirmar producto |  |
| `POST /api/v1/stands/{id}/corrections` | Corrección por voz | Sube un audio corto; el servidor lo transcribe y aplica los cambios como propuesta a confirmar |
| `POST /api/v1/stands/{id}/reprocess` | Volver a correr la IA | Respeta edited\_fields |

Reglas de subida en el teléfono:

- Orden de prioridad: datos del puesto, audio, fotos, video. Los puestos con estrella van primero.
- Video solo con wifi, salvo que se active "subir todo con datos".
- Reintentos con espera creciente; una parte fallida no reinicia el archivo.
- La subida corre en WorkManager y sobrevive al cierre de la app y al reinicio del teléfono.

## Pipeline de IA

El pipeline corre por puesto, en cinco pasos independientes y reintentables; cada paso guarda su resultado y su costo en `job`.

1. **transcribe.** Une los segmentos de audio en orden y transcribe con tiempos por segmento. Idiomas esperados: español (tu voz), inglés y chino (proveedor). Guarda en `transcript_segment` con tiempos relativos al inicio del puesto.
2. **vision.** Por cada foto: clasifica el rol (`sign`, `card`, `product`, `label`, `qr`, `other`), extrae el texto visible y escribe una descripción de una línea. De `sign` y `card` saca número de stand, empresa, WeChat, teléfono, correo y web. Los QR se decodifican con librería, no con IA.
3. **structure.** Con la transcripción, las fotos (rol, texto, descripción, desfase en ms) y las estrellas, arma proveedor y productos en el JSON de abajo.
4. **dedupe.** Compara cada producto nuevo con los del mismo viaje. Si es el mismo artículo en otro puesto, comparten `duplicate_group` y la web muestra la comparación de precios.
5. **followup.** Con los faltantes del puesto redacta el mensaje para WeChat en inglés y en chino, citando el número de stand y la fecha de la visita.

Reglas del paso `structure`, que van textuales en el prompt del sistema:

```text
Eres un asistente de compras que ordena la visita a un puesto de feria.
Recibes: transcripción con tiempos, lista de fotos con su texto y descripción, y
marcas de interés. Devuelve SOLO el JSON del esquema indicado.

Reglas:
1. No inventes. Un dato va en el JSON solo si aparece en la transcripción o en
   el texto de una foto. Si no aparece, el campo es null y su nombre va en "missing".
2. Cada dato no nulo lleva evidencia: media_id y, si es audio, start_ms y end_ms,
   más una cita textual de máximo 15 palabras en el idioma original.
3. Los números se copian como se dijeron. No conviertas monedas ni unidades.
   Si la moneda no se dijo, currency es null y "currency" va en missing.
4. Si hay dos precios distintos para lo mismo, el último dicho es el vigente y el
   anterior va en price_tiers solo si se asoció a una cantidad.
5. Separa productos cuando cambia el artículo del que se habla. Asigna cada foto
   de rol product o label al producto del que se hablaba en ese momento
   (offset_ms de la foto frente a los tiempos del audio). Si dudas, déjala sin asignar.
6. La voz en español es del comprador. Cuando el comprador repite un dato en voz
   alta ("ok, uno ochenta y cinco, mínimo mil"), esa repetición es la fuente
   preferida.
7. brand_target: novafit = soportes y accesorios deportivos; klynea = ortopedia y
   apoyo terapéutico; novashop = tecnología, proyectores, pantallas; otro = el resto.
8. confidence entre 0 y 1 por producto. Baja si el audio es confuso o hay
   contradicciones; explícalo en "notes".
```

Esquema de salida de `structure`:

```json
{
  "supplier": {
    "name": "string|null", "booth_code": "string|null", "wechat": "string|null",
    "phone": "string|null", "email": "string|null", "website": "string|null",
    "evidence": [{"field": "booth_code", "media_id": "uuid", "quote": "11.2 C23"}]
  },
  "summary": "1-2 líneas en español",
  "products": [
    {
      "name": "string",
      "category_path": "string|null",
      "brand_target": "novafit|novashop|klynea|otro",
      "description": "string|null",
      "price": "number|null", "currency": "USD|CNY|null",
      "price_tiers": [{"min_qty": 3000, "price": 1.60}],
      "moq": "int|null", "lead_time_days": "int|null",
      "accepts_logo": "bool|null", "sample_terms": "string|null",
      "materials": "string|null",
      "starred": "bool",
      "photo_ids": ["uuid"], "cover_photo_id": "uuid|null",
      "evidence": [
        {"field": "price", "source": "audio", "media_id": "uuid",
         "start_ms": 102000, "end_ms": 106500, "quote": "uno ochenta y cinco"}
      ],
      "missing": ["lead_time_days", "sample_terms"],
      "confidence": 0.0, "notes": "string|null"
    }
  ],
  "unassigned_photo_ids": ["uuid"],
  "stand_missing": ["card", "sign"]
}
```

Validaciones en código después de la IA:

- El JSON se valida contra el esquema; si falla, un reintento y luego `needs_review`.
- Todo campo no nulo sin evidencia válida se anula y pasa a `missing`. Los `media_id` y rangos de tiempo deben existir en el puesto.
- La conversión a USD la hace el código con el tipo de cambio del día, no la IA.
- Los campos en `edited_fields` no se sobrescriben al reprocesar.
- Un puesto queda `needs_review` si la confianza de algún producto es menor a 0.6, si no hay productos o si no se encontró letrero ni tarjeta.

## Pantallas y tokens de diseño

Son tres pantallas: una en la app (captura) y dos en la web (resumen del día y ficha del puesto). El canvas de diseño es la referencia visual; ante la duda, manda el canvas.

### 1. En el puesto (app Android)

- Cámara a pantalla completa, siempre lista. Arriba: indicador "Grabando" con cronómetro, número de puesto y acceso a "Hoy: N puestos".
- Disparador grande: toque = foto, mantener = video (suelta para cortar). Los botones de volumen también disparan foto.
- Estrella "me interesa": marca el puesto y guarda el momento exacto.
- "Siguiente puesto": cierra y abre el siguiente al instante, con vibración de confirmación. Deshacer disponible 5 segundos.
- Contador de fotos del puesto y línea de estado: "Sin señal · todo guardado en el teléfono" o "Subiendo 3 de 12".
- La grabación sigue con la pantalla apagada y con la app en segundo plano, con notificación fija mientras graba.
- Pausa: mantener presionado el indicador "Grabando". Al volver de una pausa larga la app pregunta "¿Mismo puesto o nuevo?".
- Las tarjetas "Escuchando" y "Ya tengo / Falta preguntar" del canvas son de la Fase 4. En las fases 1 a 3 ese espacio queda libre para la cámara.

### 2. Resumen del día (web)

- Totales: puestos, productos, con estrella; avance del proceso de IA.
- "Para decidir": puestos con estrella, con su producto más barato y marca destino.
- "Vuelve mañana": puestos con datos faltantes y qué falta en cada uno.
- "El resto", agrupado por categoría. Filtro por día y por marca destino.

### 3. Ficha del puesto (web)

- Proveedor, stand y contacto, con la foto del letrero y de la tarjeta.
- Un bloque por producto: foto de portada, precio, MOQ, plazo, logo, y botón "Oír donde lo dijo" que reproduce el audio desde el segundo de la evidencia.
- Aviso "Mismo producto, otro puesto" con la comparación de precios.
- "Mensaje listo para WeChat" con botón de copiar, en inglés y chino.
- Acciones: "Corregir por voz", editar un campo tocándolo, y "Está bien" para confirmar.

### Tokens (tomados del Dashboard)

| Token | Valor | Uso |
| --- | --- | --- |
| Fondo oscuro | `#131A2B` | Pantalla de captura, tarjetas destacadas |
| Oscuro secundario | `#1B2438`, `#22304A` | Superficies y bordes sobre oscuro |
| Acento | `#14B8A6` con texto `#06302C` | Acción principal y datos captados |
| Primario | `#00A4A7`, oscuro `#008589` | Enlaces e íconos activos |
| Fondo claro | `#F4F7FB` | Web de revisión |
| Superficie | `#FFFFFF`, borde `#E8EEF6`, borde fuerte `#D0DBE8` | Tarjetas |
| Texto | `#0D1E2E`, secundario `#3A5470` |  |
| Texto sobre oscuro | `#FFFFFF`, secundario `#9AB4CC` |  |
| Aviso | `#DE9400` (sobre oscuro `#FFC24B`) | Faltantes y estrella |
| Error | `#DE3B3D` | Grabación, fallos |
| Radio | 10–12 px en tarjetas, 16 px en el botón principal |  |
| Tipografía | Plus Jakarta Sans; JetBrains Mono para precios, cantidades y stands |  |

Mínimos de uso con una mano: objetivos táctiles de 48 dp o más, disparador de 88 dp, acciones principales en el tercio inferior, texto con contraste 4.5:1.

## Fases y criterios de aceptación

Cada fase entrega algo que se puede probar en el teléfono; ninguna se cierra sin demostrar sus criterios.

### Fase 0 · Informe y plan (sin código)

- Informe con librerías y versiones verificadas, permisos de Android por versión, propuesta de modelos de transcripción y visión con costo estimado por puesto y por día de feria.
- Respuestas o supuestos para las preguntas abiertas de esta spec.

### Fase 1 · Captura offline (Android)

- Puesto nuevo, grabación continua, foto, video, estrella, siguiente puesto, deshacer, pausa.
- Lista simple "Hoy" con los puestos y sus conteos, para comprobar que todo quedó.
- Criterios:
  - En modo avión, 20 puestos seguidos sin un solo fallo ni pérdida.
  - Con la pantalla apagada 10 minutos, el audio queda completo.
  - Forzar el cierre de la app a mitad de puesto pierde como máximo el segmento de audio en curso, y al reabrir el puesto sigue.
  - De pantalla bloqueada a primera foto en menos de 3 segundos.
  - Una jornada simulada de 6 horas consume menos del 60 % de batería.
  - Los botones de volumen disparan foto.

### Fase 2 · Backend y subida reanudable

- Proyecto Django, modelos, API de sync, almacenamiento en B2, despliegue en Coolify con health check y backup diario de la base.
- Criterios:
  - Cortar la red a mitad de un archivo de 200 MB y reanudar sin reiniciar la subida.
  - Repetir cualquier llamada no duplica registros.
  - El hash del archivo en B2 coincide con el del teléfono en el 100 % de los casos de prueba.
  - La app muestra cuánto falta por subir y nunca borra algo sin `verified`.

### Fase 3 · Pipeline de IA y web de revisión

- Los cinco pasos del pipeline, validaciones, reproceso, y las dos pantallas web.
- Criterios, medidos sobre un simulacro de 15 puestos grabado en un mercado ruidoso de Lima:
  - Cero datos sin evidencia en la base.
  - Precio y MOQ correctos en al menos 9 de cada 10 productos donde tú los repetiste en voz alta.
  - "Oír donde lo dijo" cae a menos de 3 segundos del momento real.
  - Cada foto de producto queda en el producto correcto, o sin asignar; nunca en el equivocado en más de 1 de cada 10.
  - Un puesto de 5 minutos queda listo en menos de 5 minutos desde que termina de subir.
  - Costo real por puesto reportado en la web.

### Fase 4 · Extras

- Detección en vivo en el teléfono, sin red: reconocimiento de voz local y lectura de texto en fotos para llenar "Escuchando" y "Ya tengo / Falta preguntar". Si baja la fluidez de la captura o la batería, se descarta.
- Corrección por voz en la web.
- "Enviar a mi Dashboard": exportar proveedores y productos confirmados al módulo de Importaciones, por API. Requiere definir el contrato con el Dashboard.
- Exportar el día a Excel.

### Simulacro obligatorio antes del viaje

Una mañana completa en un mercado ruidoso de Lima, con la app en modo avión la primera mitad. Lo que falle ahí se arregla antes de comprar el pasaje, no en Cantón.

## Riesgos y preguntas abiertas

El mayor riesgo es la transcripción con ruido y tres idiomas mezclados; por eso el audio original y la evidencia son parte del producto y no un extra.

| Riesgo | Qué se hace |
| --- | --- |
| Ruido de feria e idiomas mezclados | Hábito de repetir en voz alta precio, MOQ y plazo. Audio original siempre disponible. Simulacro previo en Lima |
| Red en China | La app solo habla con tu servidor y funciona sin red. Antes de viajar, probar la subida desde una red lenta y confirmar que el dominio responde con roaming o eSIM |
| Batería | Grabar audio consume poco; la cámara abierta consume mucho. La vista previa se apaga con la pantalla y el audio sigue. Llevar batería externa |
| Espacio en el teléfono | La app muestra espacio libre y estimado de horas restantes; avisa por debajo de 5 GB |
| Pérdida del teléfono | Subir cada noche con wifi. Nada se borra del teléfono hasta verificar |
| Grabar a otras personas | Avisar al proveedor que grabas para tus notas. Los audios son privados, con acceso solo por token |
| Costo de IA | Reportado por puesto en `job.cost_usd`; límite diario configurable que pausa el pipeline y avisa |
| Datos inventados por la IA | Regla de evidencia validada en código; lo que no tiene evidencia se anula |

Preguntas que Claude Code debe resolver contigo en la Fase 0:

- [ ] Modelo y versión de Android del teléfono que irá a la feria, y si habrá un segundo teléfono de respaldo.
- [ ] Si la app Android actual del Dashboard usa otro stack (por ejemplo Capacitor o React Native) y conviene reutilizar su entorno de compilación.
- [ ] Dominio del backend y bucket de B2 a usar; si comparte servidor con el Dashboard o va en uno aparte.
- [ ] Proveedor de transcripción y de visión, con el costo estimado por día de feria.
- [ ] Fechas del viaje y fecha límite para el simulacro en Lima.
- [ ] Categorías iniciales de producto y si `brand_target` necesita más marcas.
- [ ] Contrato de datos para "Enviar a mi Dashboard": a qué módulo llega y con qué campos.
