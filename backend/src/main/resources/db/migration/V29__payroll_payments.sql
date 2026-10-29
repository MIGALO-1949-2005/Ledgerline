-- Paiement des salaires et versements (étape 23).
-- paid_on : jour où le net a été viré au salarié (null = pas encore payé).
ALTER TABLE payslip ADD COLUMN paid_on DATE;

-- Le versement d'un mois à la CNSS (cotisations salarié + employeur) ou à l'État (IR retenu) : une seule fois par mois.
CREATE TABLE payroll_remittance (
    id       BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    period   DATE           NOT NULL CHECK (extract(day FROM period) = 1),
    kind     VARCHAR(4)     NOT NULL CHECK (kind IN ('CNSS', 'IR')),
    amount   NUMERIC(14, 2) NOT NULL CHECK (amount >= 0),
    paid_on  DATE           NOT NULL,
    UNIQUE (period, kind)
);

ALTER TABLE journal_entry DROP CONSTRAINT journal_entry_source_type_check;
ALTER TABLE journal_entry ADD CONSTRAINT journal_entry_source_type_check
    CHECK (source_type IN ('FACTURE', 'PAIEMENT', 'AVOIR', 'ACHAT', 'ENCAISSEMENT', 'IMPAYE', 'REGLEMENT_FRS', 'INVENTAIRE',
                           'RELEVE', 'CLOTURE', 'AFFECTATION', 'PAIE', 'SALAIRE', 'VERS_CNSS', 'VERS_IR'));
