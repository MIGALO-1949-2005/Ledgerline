-- Une facture COPIE tout (client, lignes, montants) : une fois émise, elle ne change plus jamais,
-- même si le produit, le prix ou le client sont modifiés ensuite.
CREATE TABLE invoice (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    sales_order_id  BIGINT         NOT NULL UNIQUE REFERENCES sales_order (id),
    partner_name    VARCHAR(200)   NOT NULL,
    issued_on       DATE           NOT NULL,
    due_on          DATE           NOT NULL,
    total_excl_vat  NUMERIC(12, 2) NOT NULL,
    total_vat       NUMERIC(12, 2) NOT NULL,
    total_incl_vat  NUMERIC(12, 2) NOT NULL,
    CHECK (due_on >= issued_on),
    CHECK (total_incl_vat = total_excl_vat + total_vat)
);

CREATE TABLE invoice_line (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    invoice_id   BIGINT         NOT NULL REFERENCES invoice (id) ON DELETE CASCADE,
    position     INT            NOT NULL,
    reference    VARCHAR(50)    NOT NULL,
    name         VARCHAR(200)   NOT NULL,
    unit         VARCHAR(10)    NOT NULL,
    quantity     NUMERIC(12, 3) NOT NULL CHECK (quantity > 0),
    unit_price   NUMERIC(12, 2) NOT NULL CHECK (unit_price >= 0),
    vat_rate     NUMERIC(5, 2)  NOT NULL CHECK (vat_rate >= 0 AND vat_rate <= 100),
    UNIQUE (invoice_id, position)
);

CREATE TABLE payment (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    invoice_id  BIGINT         NOT NULL REFERENCES invoice (id),
    amount      NUMERIC(12, 2) NOT NULL CHECK (amount > 0),
    paid_on     DATE           NOT NULL,
    method      VARCHAR(10)    NOT NULL CHECK (method IN ('VIREMENT', 'CHEQUE', 'ESPECES', 'CARTE')),
    reference   VARCHAR(100)
);

CREATE INDEX payment_invoice_idx ON payment (invoice_id);
