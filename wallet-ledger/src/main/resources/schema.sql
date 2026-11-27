CREATE TABLE accounts (
  id            BIGINT  PRIMARY KEY,
  owner_id      BIGINT  NOT NULL,
  kind          TEXT    NOT NULL CHECK (kind IN ('CUSTOMER', 'SYSTEM')),
  currency      CHAR(3) NOT NULL,
  balance_minor BIGINT  NOT NULL DEFAULT 0,
  CHECK (kind = 'SYSTEM' OR balance_minor >= 0)
);

CREATE TABLE transfers (
  id              UUID        PRIMARY KEY,
  from_account_id BIGINT      NOT NULL REFERENCES accounts(id),
  to_account_id   BIGINT      NOT NULL REFERENCES accounts(id),
  amount_minor    BIGINT      NOT NULL CHECK (amount_minor > 0),
  currency        CHAR(3)     NOT NULL,
  status          TEXT        NOT NULL,
  created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE ledger_entries (
  id           BIGSERIAL   PRIMARY KEY,
  transfer_id  UUID        NOT NULL REFERENCES transfers(id),
  account_id   BIGINT      NOT NULL REFERENCES accounts(id),
  amount_minor BIGINT      NOT NULL CHECK (amount_minor <> 0),
  currency     CHAR(3)     NOT NULL,
  created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE idempotency_keys (
  customer_id  BIGINT      NOT NULL,
  operation    TEXT        NOT NULL,
  idem_key     TEXT        NOT NULL,
  request_hash TEXT        NOT NULL,
  transfer_id  UUID        REFERENCES transfers(id),
  created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (customer_id, operation, idem_key)
);

CREATE TABLE outbox (
  id           BIGSERIAL   PRIMARY KEY,
  aggregate_id UUID        NOT NULL,
  event_type   TEXT        NOT NULL,
  payload      JSONB       NOT NULL,
  created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
  published_at TIMESTAMPTZ
);
