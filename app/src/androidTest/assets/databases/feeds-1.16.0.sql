-- feeds.db as Kolahal 1.16.0 made it: the statements of its source, and a row or two in each table.
PRAGMA user_version = 7;
CREATE TABLE IF NOT EXISTS feeds (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    url TEXT NOT NULL UNIQUE,
    title TEXT,
    added_at INTEGER NOT NULL,
    last_fetch INTEGER,
    last_status TEXT,
    etag TEXT,
    last_modified TEXT,
    notify INTEGER NOT NULL DEFAULT 0,
    interval_min INTEGER NOT NULL DEFAULT 60,
    enabled INTEGER NOT NULL DEFAULT 1,
    icon TEXT,
    removed INTEGER NOT NULL DEFAULT 0,
    position INTEGER,
    history INTEGER NOT NULL DEFAULT 1,
    tags TEXT
);
CREATE TABLE IF NOT EXISTS items (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    feed_id INTEGER NOT NULL REFERENCES feeds(id) ON DELETE CASCADE,
    guid TEXT NOT NULL,
    title TEXT NOT NULL,
    link TEXT,
    published_text TEXT,
    summary TEXT,
    fetched_at INTEGER NOT NULL,
    read INTEGER NOT NULL DEFAULT 0,
    image TEXT,
    author TEXT,
    duration_s INTEGER,
    comments INTEGER,
    published INTEGER,
    saved INTEGER NOT NULL DEFAULT 0,
    log_only INTEGER NOT NULL DEFAULT 0,
    UNIQUE (feed_id, guid)
);
CREATE INDEX IF NOT EXISTS items_feed_read ON items(feed_id, read);
INSERT INTO feeds VALUES (1, 'https://example.com/a.xml', 'A', 1770000000000, 1780000000000, 'ok', 'etag', 'Mon', 1, 60, 1, 'icon', 0, 1, 0, 'linux tech');
INSERT INTO feeds VALUES (2, 'https://example.com/b.xml', 'B', 1770000000000, NULL, NULL, NULL, NULL, 0, 30, 0, NULL, 1, 0, 1, NULL);
INSERT INTO items VALUES (9, 1, 'guid-1', 'An item', 'https://example.com/1', 'Mon', 'Summary', 1780000000000, 1, 'image', 'Someone', 90, 4, 1780000000000, 1, 0);
INSERT INTO items VALUES (10, 1, 'guid-2', 'Only logged', NULL, NULL, NULL, 1780000000000, 1, NULL, NULL, NULL, NULL, NULL, 0, 1);
