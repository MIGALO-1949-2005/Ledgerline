-- Seuil d'alerte : en dessous (ou égal), le produit est « à commander ».
ALTER TABLE product ADD COLUMN min_stock NUMERIC(12, 3) NOT NULL DEFAULT 0 CHECK (min_stock >= 0);

-- On ne stocke jamais « le stock » : on stocke chaque mouvement, et le stock = entrées - sorties.
-- Ainsi on sait toujours POURQUOI le stock a bougé (historique complet).
CREATE TABLE stock_move (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    product_id      BIGINT         NOT NULL REFERENCES product (id),
    type            VARCHAR(3)     NOT NULL CHECK (type IN ('IN', 'OUT')),
    quantity        NUMERIC(12, 3) NOT NULL CHECK (quantity > 0),
    reason          VARCHAR(200)   NOT NULL,
    sales_order_id  BIGINT         REFERENCES sales_order (id),
    created_at      TIMESTAMPTZ    NOT NULL DEFAULT now()
);

CREATE INDEX stock_move_product_idx ON stock_move (product_id);
