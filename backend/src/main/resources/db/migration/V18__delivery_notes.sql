-- Bons de livraison : une commande peut partir en plusieurs livraisons partielles.
-- invoice_id NULL = livraison pas encore facturée.
CREATE TABLE delivery_note (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    sales_order_id  BIGINT NOT NULL REFERENCES sales_order (id),
    delivered_on    DATE   NOT NULL,
    invoice_id      BIGINT REFERENCES invoice (id)
);

CREATE INDEX delivery_note_order_idx ON delivery_note (sales_order_id);

-- Chaque ligne livre une partie d'une ligne de la commande (= ligne du devis commandé).
CREATE TABLE delivery_line (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    delivery_note_id  BIGINT         NOT NULL REFERENCES delivery_note (id),
    quote_line_id     BIGINT         NOT NULL REFERENCES quote_line (id),
    quantity          NUMERIC(12, 3) NOT NULL CHECK (quantity > 0),
    UNIQUE (delivery_note_id, quote_line_id)
);

-- Une commande livrée en plusieurs fois peut avoir plusieurs factures (une par lot de livraisons facturées).
ALTER TABLE invoice DROP CONSTRAINT invoice_sales_order_id_key;
CREATE INDEX invoice_sales_order_idx ON invoice (sales_order_id);

-- La facture garde les numéros des bons de livraison qu'elle facture (copie figée, imprimée sur le PDF).
ALTER TABLE invoice ADD COLUMN delivery_refs VARCHAR(250);
