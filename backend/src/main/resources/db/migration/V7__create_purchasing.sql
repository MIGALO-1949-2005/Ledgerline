-- Commande fournisseur : le miroir de la commande client. On achète au fournisseur, puis on réceptionne.
CREATE TABLE purchase_order (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    partner_id   BIGINT      NOT NULL REFERENCES partner (id),
    status       VARCHAR(20) NOT NULL CHECK (status IN ('BROUILLON', 'ENVOYEE', 'RECUE')),
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    received_at  TIMESTAMPTZ
);

-- Coût d'achat saisi à la commande (ce n'est PAS le prix de vente du produit).
CREATE TABLE purchase_line (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    purchase_id  BIGINT         NOT NULL REFERENCES purchase_order (id) ON DELETE CASCADE,
    position     INT            NOT NULL,
    product_id   BIGINT         NOT NULL REFERENCES product (id),
    quantity     NUMERIC(12, 3) NOT NULL CHECK (quantity > 0),
    unit_cost    NUMERIC(12, 2) NOT NULL CHECK (unit_cost >= 0),
    vat_rate     NUMERIC(5, 2)  NOT NULL CHECK (vat_rate >= 0 AND vat_rate <= 100),
    UNIQUE (purchase_id, position)
);

-- Une entrée de stock peut venir d'une réception d'achat (comme une sortie vient d'une commande client).
ALTER TABLE stock_move ADD COLUMN purchase_order_id BIGINT REFERENCES purchase_order (id);
