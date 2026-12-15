CREATE INDEX idx_cache_expiry ON weather_cache(expires_at);

CREATE INDEX idx_cities_sort ON cities(sort_order,created_at);

CREATE INDEX idx_history_time ON query_history(queried_at DESC);

CREATE TABLE android_metadata (locale TEXT);

CREATE TABLE cities(city_id TEXT PRIMARY KEY, provider TEXT NOT NULL,
                provider_city_id TEXT NOT NULL, name TEXT NOT NULL, admin_area TEXT, country_code TEXT,
                latitude REAL NOT NULL, longitude REAL NOT NULL, timezone TEXT NOT NULL,
                sort_order INTEGER NOT NULL, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL,
                UNIQUE(provider,provider_city_id));

CREATE TABLE query_history(history_id INTEGER PRIMARY KEY AUTOINCREMENT,
                city_id TEXT REFERENCES cities(city_id) ON DELETE SET NULL, city_snapshot_json TEXT NOT NULL,
                queried_at INTEGER NOT NULL, temperature_c REAL, source TEXT NOT NULL);

CREATE TABLE user_settings(settings_id INTEGER PRIMARY KEY CHECK(settings_id=1),
                current_city_id TEXT REFERENCES cities(city_id) ON DELETE SET NULL,
                comfortable_min_c REAL NOT NULL DEFAULT 15, comfortable_max_c REAL NOT NULL DEFAULT 28,
                email_masked TEXT, email_binding_status TEXT NOT NULL DEFAULT 'UNBOUND',
                email_enabled_confirmed INTEGER NOT NULL DEFAULT 0,email_subscription_revision INTEGER,
                email_last_synced_at INTEGER,updated_at INTEGER NOT NULL DEFAULT 0,
                CHECK(comfortable_min_c>=-20 AND comfortable_max_c<=45 AND comfortable_min_c<comfortable_max_c));

CREATE TABLE weather_cache(city_id TEXT NOT NULL REFERENCES cities(city_id) ON DELETE CASCADE,
                data_kind TEXT NOT NULL, payload_json TEXT NOT NULL, schema_version INTEGER NOT NULL,
                snapshot_id TEXT NOT NULL, source TEXT NOT NULL, observed_at INTEGER NOT NULL,
                fetched_at INTEGER NOT NULL, expires_at INTEGER NOT NULL, PRIMARY KEY(city_id,data_kind));
