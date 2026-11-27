DROP TABLE IF EXISTS orders;
DROP TABLE IF EXISTS products;

-- No CHECK (stock >= 0) on purpose: the naive checkout has to be able to show the bug.
-- In production, add the CHECK as a last line of defence.
CREATE TABLE products (
  id    BIGINT PRIMARY KEY,
  stock INT    NOT NULL
);

CREATE TABLE orders (
  id         BIGSERIAL   PRIMARY KEY,
  product_id BIGINT      NOT NULL REFERENCES products(id),
  user_id    BIGINT      NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- One unit per user per product.
CREATE UNIQUE INDEX orders_one_per_user ON orders (product_id, user_id);
