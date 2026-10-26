-- Facture fournisseur : le document que le fournisseur nous envoie pour un achat réceptionné.
-- Son numéro est celui du fournisseur (on le recopie, on ne l'invente pas) ; un même fournisseur
-- ne peut pas nous envoyer deux fois la même facture.
CREATE TABLE supplier_invoice (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    purchase_order_id  BIGINT         NOT NULL UNIQUE REFERENCES purchase_order (id),
    partner_id         BIGINT         NOT NULL REFERENCES partner (id),
    supplier_ref       VARCHAR(50)    NOT NULL,
    issued_on          DATE           NOT NULL,
    due_on             DATE           NOT NULL,
    total_excl_vat     NUMERIC(12, 2) NOT NULL,
    total_vat          NUMERIC(12, 2) NOT NULL,
    total_incl_vat     NUMERIC(12, 2) NOT NULL,
    UNIQUE (partner_id, supplier_ref),
    CHECK (total_incl_vat = total_excl_vat + total_vat),
    -- Loi 69-21 sur les délais de paiement : au plus 120 jours après la facture.
    CHECK (due_on >= issued_on AND due_on <= issued_on + 120)
);

CREATE INDEX supplier_invoice_due_idx ON supplier_invoice (due_on);
