CREATE TABLE images(
        image_id TEXT PRIMARY KEY,city_id TEXT NOT NULL,city_ref_json TEXT NOT NULL,
        storage_key TEXT NOT NULL,mime_type TEXT NOT NULL,size_bytes INTEGER NOT NULL,
        width INTEGER NOT NULL,height INTEGER NOT NULL,caption TEXT,created_at INTEGER NOT NULL,
        uploader_session_id TEXT NOT NULL,idempotency_key TEXT NOT NULL,sha256 TEXT NOT NULL,
        thumbnail_key TEXT NOT NULL,UNIQUE(uploader_session_id,idempotency_key));
