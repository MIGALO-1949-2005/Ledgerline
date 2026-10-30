-- Déclaration et paiement de la TVA (étape 26).
INSERT INTO account (code, name) VALUES
    ('3456', 'État – crédit de TVA'),
    ('4456', 'État – TVA due');

-- Une déclaration par période (mois ou trimestre), sans chevauchement (vérifié par le programme).
-- creditUsed : crédit des déclarations précédentes déduit ici ; newCredit : crédit reporté sur la suivante.
CREATE TABLE vat_declaration (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    period_from  DATE           NOT NULL,
    period_to    DATE           NOT NULL CHECK (period_to >= period_from),
    collected    NUMERIC(14, 2) NOT NULL,
    deductible   NUMERIC(14, 2) NOT NULL,
    credit_used  NUMERIC(14, 2) NOT NULL,
    to_pay       NUMERIC(14, 2) NOT NULL CHECK (to_pay >= 0),
    new_credit   NUMERIC(14, 2) NOT NULL CHECK (new_credit >= 0),
    declared_at  TIMESTAMPTZ    NOT NULL DEFAULT now(),
    paid_on      DATE,
    UNIQUE (period_from, period_to)
);

ALTER TABLE journal_entry DROP CONSTRAINT journal_entry_source_type_check;
ALTER TABLE journal_entry ADD CONSTRAINT journal_entry_source_type_check
    CHECK (source_type IN ('FACTURE', 'PAIEMENT', 'AVOIR', 'ACHAT', 'ENCAISSEMENT', 'IMPAYE', 'REGLEMENT_FRS', 'INVENTAIRE',
                           'RELEVE', 'CLOTURE', 'AFFECTATION', 'PAIE', 'SALAIRE', 'VERS_CNSS', 'VERS_IR', 'DECL_TVA',
                           'PAIE_TVA'));
