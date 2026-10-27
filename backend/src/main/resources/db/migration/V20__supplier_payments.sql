-- Paiements des factures fournisseurs (en une ou plusieurs fois).
-- shortcut: virement, chèque ou espèces, payés tout de suite ; les effets émis (chèques à débiter, LCN à payer) ne sont pas suivis.
CREATE TABLE supplier_payment (
    id                   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    supplier_invoice_id  BIGINT         NOT NULL REFERENCES supplier_invoice (id),
    amount               NUMERIC(12, 2) NOT NULL CHECK (amount > 0),
    paid_on              DATE           NOT NULL,
    method               VARCHAR(10)    NOT NULL CHECK (method IN ('VIREMENT', 'CHEQUE', 'ESPECES')),
    reference            VARCHAR(100)
);

CREATE INDEX supplier_payment_invoice_idx ON supplier_payment (supplier_invoice_id);
CREATE INDEX supplier_payment_date_idx ON supplier_payment (paid_on);

-- Nouveau document source pour la comptabilité : le règlement d'un fournisseur.
ALTER TABLE journal_entry DROP CONSTRAINT journal_entry_source_type_check;
ALTER TABLE journal_entry ADD CONSTRAINT journal_entry_source_type_check
    CHECK (source_type IN ('FACTURE', 'PAIEMENT', 'AVOIR', 'ACHAT', 'ENCAISSEMENT', 'IMPAYE', 'REGLEMENT_FRS'));
