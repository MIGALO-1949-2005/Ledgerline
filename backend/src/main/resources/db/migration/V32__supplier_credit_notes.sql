-- Avoirs fournisseurs (étape 28) : des articles retournés sur une facture fournisseur.
-- supplier_ref : le numéro de l'avoir donné par le fournisseur. Les montants sont figés à la saisie.
CREATE TABLE supplier_credit_note (
    id                   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    supplier_invoice_id  BIGINT         NOT NULL REFERENCES supplier_invoice (id),
    supplier_ref         VARCHAR(50)    NOT NULL,
    issued_on            DATE           NOT NULL,
    reason               VARCHAR(200)   NOT NULL,
    total_excl_vat       NUMERIC(12, 2) NOT NULL CHECK (total_excl_vat > 0),
    total_vat            NUMERIC(12, 2) NOT NULL CHECK (total_vat >= 0),
    total_incl_vat       NUMERIC(12, 2) NOT NULL,
    CHECK (total_incl_vat = total_excl_vat + total_vat)
);

-- Une ligne = une quantité retournée d'une ligne de l'achat (au coût et au taux de TVA de cette ligne).
CREATE TABLE supplier_credit_line (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    credit_note_id    BIGINT         NOT NULL REFERENCES supplier_credit_note (id),
    purchase_line_id  BIGINT         NOT NULL REFERENCES purchase_line (id),
    quantity          NUMERIC(12, 3) NOT NULL CHECK (quantity > 0)
);

CREATE INDEX supplier_credit_note_invoice_idx ON supplier_credit_note (supplier_invoice_id);

ALTER TABLE journal_entry DROP CONSTRAINT journal_entry_source_type_check;
ALTER TABLE journal_entry ADD CONSTRAINT journal_entry_source_type_check
    CHECK (source_type IN ('FACTURE', 'PAIEMENT', 'AVOIR', 'ACHAT', 'ENCAISSEMENT', 'IMPAYE', 'REGLEMENT_FRS', 'INVENTAIRE',
                           'RELEVE', 'CLOTURE', 'AFFECTATION', 'PAIE', 'SALAIRE', 'VERS_CNSS', 'VERS_IR', 'DECL_TVA',
                           'PAIE_TVA', 'AVOIR_FRS'));
