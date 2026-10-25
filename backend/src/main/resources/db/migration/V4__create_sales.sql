CREATE TABLE quote (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    partner_id  BIGINT       NOT NULL REFERENCES partner (id),
    status      VARCHAR(20)  NOT NULL CHECK (status IN ('BROUILLON', 'ENVOYE', 'ACCEPTE', 'COMMANDE')),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- Prix et TVA sont COPIÉS du produit au moment du devis :
-- si le prix du produit change demain, le devis déjà envoyé ne bouge pas.
CREATE TABLE quote_line (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    quote_id    BIGINT         NOT NULL REFERENCES quote (id) ON DELETE CASCADE,
    position    INT            NOT NULL,
    product_id  BIGINT         NOT NULL REFERENCES product (id),
    quantity    NUMERIC(12, 3) NOT NULL CHECK (quantity > 0),
    unit_price  NUMERIC(12, 2) NOT NULL CHECK (unit_price >= 0),
    vat_rate    NUMERIC(5, 2)  NOT NULL CHECK (vat_rate >= 0 AND vat_rate <= 100),
    UNIQUE (quote_id, position)
);

-- UNIQUE (quote_id) : un devis ne peut devenir qu'une seule commande, même si on clique deux fois.
CREATE TABLE sales_order (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    quote_id    BIGINT      NOT NULL UNIQUE REFERENCES quote (id),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
