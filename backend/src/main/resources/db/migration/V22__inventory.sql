-- Inventaire physique : on compte le stock réel. La feuille garde, pour chaque produit compté, le stock
-- théorique (calculé), le stock compté et le coût moyen du moment ; chaque écart devient un mouvement.
CREATE TABLE inventory (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    counted_on  DATE        NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE inventory_line (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    inventory_id  BIGINT         NOT NULL REFERENCES inventory (id),
    position      INT            NOT NULL,
    product_id    BIGINT         NOT NULL REFERENCES product (id),
    expected      NUMERIC(12, 3) NOT NULL,
    counted       NUMERIC(12, 3) NOT NULL CHECK (counted >= 0),
    unit_cost     NUMERIC(14, 4) NOT NULL CHECK (unit_cost >= 0),
    UNIQUE (inventory_id, product_id)
);

-- Le mouvement d'écart sait de quel inventaire il vient.
ALTER TABLE stock_move ADD COLUMN inventory_id BIGINT REFERENCES inventory (id);
