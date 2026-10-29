-- Paie (étape 22). Données d'exemple uniquement : jamais de vrais salariés.
CREATE TABLE employee (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name         VARCHAR(150)   NOT NULL,
    job_title    VARCHAR(100),
    cnss_number  VARCHAR(20),
    hired_on     DATE           NOT NULL,
    base_salary  NUMERIC(12, 2) NOT NULL CHECK (base_salary > 0),
    dependents   INT            NOT NULL DEFAULT 0 CHECK (dependents BETWEEN 0 AND 12),
    active       BOOLEAN        NOT NULL DEFAULT true
);

-- Un bulletin est figé : il garde le nom et chaque montant du jour du calcul (la fiche du salarié peut changer).
-- period = le 1er du mois payé ; un salarié n'est payé qu'une fois par mois.
CREATE TABLE payslip (
    id                     BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id            BIGINT         NOT NULL REFERENCES employee (id),
    period                 DATE           NOT NULL CHECK (extract(day FROM period) = 1),
    employee_name          VARCHAR(150)   NOT NULL,
    job_title              VARCHAR(100),
    cnss_number            VARCHAR(20),
    dependents             INT            NOT NULL,
    gross                  NUMERIC(12, 2) NOT NULL,
    cnss                   NUMERIC(12, 2) NOT NULL,
    ipe                    NUMERIC(12, 2) NOT NULL,
    amo                    NUMERIC(12, 2) NOT NULL,
    professional_expenses  NUMERIC(12, 2) NOT NULL,
    taxable_income         NUMERIC(12, 2) NOT NULL,
    ir_before_family       NUMERIC(12, 2) NOT NULL,
    family_deduction       NUMERIC(12, 2) NOT NULL,
    ir                     NUMERIC(12, 2) NOT NULL,
    net                    NUMERIC(12, 2) NOT NULL,
    employer_cnss          NUMERIC(12, 2) NOT NULL,
    employer_ipe           NUMERIC(12, 2) NOT NULL,
    employer_amo           NUMERIC(12, 2) NOT NULL,
    family_allowance       NUMERIC(12, 2) NOT NULL,
    training_tax           NUMERIC(12, 2) NOT NULL,
    created_at             TIMESTAMPTZ    NOT NULL DEFAULT now(),
    UNIQUE (employee_id, period)
);

-- Comptes CGNC de la paie.
INSERT INTO account (code, name) VALUES
    ('4432', 'Rémunérations dues au personnel'),
    ('4441', 'Caisse nationale de sécurité sociale'),
    ('4452', 'État – impôts, taxes et assimilés'),
    ('6171', 'Rémunérations du personnel'),
    ('6174', 'Charges sociales');

ALTER TABLE journal_entry DROP CONSTRAINT journal_entry_source_type_check;
ALTER TABLE journal_entry ADD CONSTRAINT journal_entry_source_type_check
    CHECK (source_type IN ('FACTURE', 'PAIEMENT', 'AVOIR', 'ACHAT', 'ENCAISSEMENT', 'IMPAYE', 'REGLEMENT_FRS', 'INVENTAIRE',
                           'RELEVE', 'CLOTURE', 'AFFECTATION', 'PAIE'));
