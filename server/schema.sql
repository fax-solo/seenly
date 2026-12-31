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
