-- kolahal.db as Kolahal 1.0.0 made it: the statements of its source, and a row or two in each table.
PRAGMA user_version = 11;
CREATE TABLE IF NOT EXISTS logs (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    ts INTEGER NOT NULL,
    kind TEXT NOT NULL,
    source TEXT,
    text TEXT NOT NULL,
    ctx TEXT,
    starred INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS logs_kind_ts ON logs(kind, ts);
CREATE TABLE IF NOT EXISTS scripts (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    name TEXT NOT NULL UNIQUE,
    lang TEXT NOT NULL,
    code TEXT NOT NULL,
    interval_min INTEGER NOT NULL DEFAULT 0,
    enabled INTEGER NOT NULL DEFAULT 1,
    notify INTEGER NOT NULL DEFAULT 0,
    last_run INTEGER,
    last_status TEXT,
    at_times TEXT,
    access TEXT,
    changed_at INTEGER,
    service_seen TEXT
);
CREATE TABLE IF NOT EXISTS kv (
    scope TEXT NOT NULL,
    k TEXT NOT NULL,
    v TEXT,
    PRIMARY KEY (scope, k)
);
CREATE TABLE IF NOT EXISTS todos (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    text TEXT NOT NULL,
    done INTEGER NOT NULL DEFAULT 0,
    created INTEGER NOT NULL,
    done_at INTEGER
);
CREATE TABLE IF NOT EXISTS notes (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    text TEXT NOT NULL,
    created INTEGER NOT NULL,
    updated INTEGER
);
CREATE TABLE IF NOT EXISTS reminders (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    at INTEGER NOT NULL,
    text TEXT NOT NULL,
    created INTEGER NOT NULL,
    repeat_rule TEXT,
    repeat_time TEXT
);
CREATE INDEX IF NOT EXISTS logs_starred ON logs(kind) WHERE starred = 1;
INSERT INTO logs VALUES (3, 1790000000000, 'output', 'hn', 'A line', '{"run":"todo"}', 0);
INSERT INTO logs VALUES (4, 1790000001000, 'error', NULL, 'A starred one', NULL, 1);
INSERT INTO scripts VALUES (2, 'hn', 'lua', 'print("hi")', 30, 1, 1, 1790000000000, 'ok', '08:00', NULL, 1780000000000, NULL);
INSERT INTO kv VALUES ('log', 'seen_up_to', '3');
INSERT INTO todos VALUES (5, 'Buy milk', 1, 1770000000000, 1780000000000);
INSERT INTO todos VALUES (6, 'Call home', 0, 1770000001000, NULL);
INSERT INTO notes VALUES (7, 'Door code', 1770000000000, 1780000000000);
INSERT INTO reminders VALUES (8, 1999999999000, 'Water the plants', 1770000000000, 'daily', '09:00');
