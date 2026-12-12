-- Referencia del modelo. En el proyecto real se implementa como modelos y migraciones de Django.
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
  supplier_id   uuid,                    -- FK a supplier, se agrega al final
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

-- stand y supplier se referencian entre sí: la FK se agrega al final.
ALTER TABLE stand ADD CONSTRAINT stand_supplier_fk FOREIGN KEY (supplier_id) REFERENCES supplier(id);

CREATE INDEX ON media (stand_id, offset_ms);
CREATE INDEX ON transcript_segment (stand_id, start_ms);
CREATE INDEX ON product (stand_id);
CREATE INDEX ON product (duplicate_group);
CREATE INDEX ON job (stand_id, step);
