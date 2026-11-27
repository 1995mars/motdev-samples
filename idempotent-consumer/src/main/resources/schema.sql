DROP TABLE IF EXISTS inbox;
DROP TABLE IF EXISTS loyalty_points;

-- The side effect: points credited when an order is paid.
CREATE TABLE loyalty_points (
  user_id BIGINT PRIMARY KEY,
  points  BIGINT NOT NULL DEFAULT 0
);

-- One row per message this consumer has applied. Same database, same transaction as the effect.
CREATE TABLE inbox (
  consumer     TEXT        NOT NULL,
  message_id   TEXT        NOT NULL,
  processed_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (consumer, message_id)
);
