-- Accounts and saved libraries. Runs on Cloudflare D1 and, for tests, on plain SQLite.
CREATE TABLE IF NOT EXISTS account (
  id INTEGER PRIMARY KEY,
  name TEXT NOT NULL UNIQUE,
  salt TEXT NOT NULL,
  login TEXT NOT NULL,          -- scrambled login key; the password never reaches the server
  recovery TEXT NOT NULL,       -- scrambled recovery key
  created INTEGER NOT NULL,
  seq INTEGER NOT NULL DEFAULT 0,
  bytes INTEGER NOT NULL DEFAULT 0,
  items INTEGER NOT NULL DEFAULT 0,
  push TEXT                     -- the upload that moved seq last; the rest of its batch checks it
);

CREATE TABLE IF NOT EXISTS session (
  token TEXT PRIMARY KEY,       -- scrambled
  account INTEGER NOT NULL REFERENCES account(id) ON DELETE CASCADE,
  device TEXT NOT NULL,
  created INTEGER NOT NULL,
  used INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS session_account ON session(account);

CREATE TABLE IF NOT EXISTS item (
  account INTEGER NOT NULL REFERENCES account(id) ON DELETE CASCADE,
  kind TEXT NOT NULL,
  key TEXT NOT NULL,
  seq INTEGER NOT NULL,
  body TEXT,                    -- null: deleted
  PRIMARY KEY (account, kind, key)
);
CREATE INDEX IF NOT EXISTS item_seq ON item(account, seq);

CREATE TABLE IF NOT EXISTS attempt (
  who TEXT PRIMARY KEY,
  count INTEGER NOT NULL,
  until INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS attempt_until ON attempt(until);

-- A code the browser extension shows for ten minutes; the phone types it in to link that browser.
CREATE TABLE IF NOT EXISTS browser_code (
  code TEXT PRIMARY KEY,        -- scrambled
  token TEXT NOT NULL UNIQUE,   -- scrambled token the browser keeps and uses once linked
  device TEXT NOT NULL,
  until INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS browser_code_until ON browser_code(until);

-- Linked browsers. Their token can only hand in what was watched, never read or change anything.
CREATE TABLE IF NOT EXISTS browser (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  token TEXT NOT NULL UNIQUE,   -- scrambled
  account INTEGER NOT NULL REFERENCES account(id) ON DELETE CASCADE,
  device TEXT NOT NULL,
  created INTEGER NOT NULL,
  used INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS browser_account ON browser(account);

-- What browsers handed in, until a phone has it. Then only the id stays, against counting twice.
CREATE TABLE IF NOT EXISTS watched (
  seq INTEGER PRIMARY KEY AUTOINCREMENT,
  account INTEGER NOT NULL REFERENCES account(id) ON DELETE CASCADE,
  id TEXT NOT NULL,
  body TEXT,                    -- null: a phone has it
  UNIQUE (account, id)
);
CREATE INDEX IF NOT EXISTS watched_waiting ON watched(account, seq) WHERE body IS NOT NULL;
