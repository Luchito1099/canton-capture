-- Referencia del modelo local. En la app se implementa con Room.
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
