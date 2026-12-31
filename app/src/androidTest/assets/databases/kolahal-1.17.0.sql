-- kolahal.db as Kolahal 1.17.0 made it: the statements of its source, and a row or two in each table.
PRAGMA user_version = 19;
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
CREATE INDEX IF NOT EXISTS logs_starred ON logs(kind) WHERE starred = 1;
CREATE INDEX IF NOT EXISTS logs_ts ON logs(ts);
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
    service_seen TEXT,
    keeps_internet INTEGER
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
    done_at INTEGER,
    due_day TEXT,
    due_time INTEGER,
    remind INTEGER NOT NULL DEFAULT 0,
    reminder INTEGER,
    description TEXT,
    pinned INTEGER NOT NULL DEFAULT 0,
    position INTEGER,
    tags TEXT
);
CREATE TABLE IF NOT EXISTS notes (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    text TEXT NOT NULL,
    created INTEGER NOT NULL,
    updated INTEGER,
    pinned INTEGER NOT NULL DEFAULT 0
);
CREATE TABLE IF NOT EXISTS reminders (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    at INTEGER NOT NULL,
    text TEXT NOT NULL,
    created INTEGER NOT NULL,
    repeat_rule TEXT,
    repeat_time TEXT,
    opens TEXT
);
CREATE TABLE IF NOT EXISTS reminder_history (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    reminder INTEGER NOT NULL,
    text TEXT NOT NULL,
    at INTEGER NOT NULL,
    handled INTEGER NOT NULL DEFAULT 0,
    opens TEXT
);
CREATE TABLE IF NOT EXISTS planned_runs (
    script INTEGER NOT NULL,
    id TEXT NOT NULL,
    at INTEGER NOT NULL,
    args TEXT,
    started INTEGER
);
INSERT INTO logs VALUES (3, 1790000000000, 'output', 'hn', 'A line', '{"run":"todo"}', 0);
INSERT INTO logs VALUES (4, 1790000001000, 'error', NULL, 'A starred one', NULL, 1);
INSERT INTO scripts VALUES (2, 'hn', 'lua', 'print("hi")', 30, 1, 1, 1790000000000, 'ok', '08:00', '{"internet":true}', 1780000000000, 'internet', 1);
INSERT INTO kv VALUES ('log', 'seen_up_to', '3');
INSERT INTO todos VALUES (5, 'Buy milk', 1, 1770000000000, 1780000000000, NULL, NULL, 0, NULL, NULL, 0, 1, NULL);
INSERT INTO todos VALUES (6, 'Call home', 0, 1770000001000, NULL, '2033-05-18', 600, 1, 8, 'After lunch', 1, 0, 'errands work');
INSERT INTO notes VALUES (7, 'Door code', 1770000000000, 1780000000000, 1);
INSERT INTO reminders VALUES (8, 1999999999000, 'Call home', 1770000000000, NULL, NULL, NULL);
INSERT INTO reminders VALUES (9, 1999999999000, 'Water the plants', 1770000000000, 'day', '09:00', '{"url":"https://example.com/plants"}');
INSERT INTO reminder_history VALUES (1, 4, 'Take the bins out', 1780000000000, 1, '{"pkg":"com.example.app"}');
INSERT INTO planned_runs VALUES (2, 'late', 1999999999000, 'two words', NULL);
