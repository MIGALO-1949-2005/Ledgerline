-- Nomenclature : « pour fabriquer 1 unité de product, il faut quantity de component ».
CREATE TABLE bom_line (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    product_id    BIGINT         NOT NULL REFERENCES product (id),
    component_id  BIGINT         NOT NULL REFERENCES product (id),
    quantity      NUMERIC(12, 3) NOT NULL CHECK (quantity > 0),
    UNIQUE (product_id, component_id),
    CHECK (product_id <> component_id)
);

-- Ordre de fabrication : on planifie, puis on termine (consommation des composants + entrée du produit fini).
CREATE TABLE manufacturing_order (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    product_id    BIGINT         NOT NULL REFERENCES product (id),
    quantity      NUMERIC(12, 3) NOT NULL CHECK (quantity > 0),
    status        VARCHAR(20)    NOT NULL CHECK (status IN ('PLANIFIE', 'TERMINE')),
    created_at    TIMESTAMPTZ    NOT NULL DEFAULT now(),
    completed_at  TIMESTAMPTZ
);

-- Besoins en composants COPIÉS de la nomenclature à la création : modifier la nomenclature ensuite
-- ne change pas un ordre déjà planifié.
CREATE TABLE manufacturing_line (
    id                      BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    manufacturing_order_id  BIGINT         NOT NULL REFERENCES manufacturing_order (id) ON DELETE CASCADE,
    component_id            BIGINT         NOT NULL REFERENCES product (id),
    quantity                NUMERIC(12, 3) NOT NULL CHECK (quantity > 0),
    UNIQUE (manufacturing_order_id, component_id)
);

ALTER TABLE stock_move ADD COLUMN manufacturing_order_id BIGINT REFERENCES manufacturing_order (id);
