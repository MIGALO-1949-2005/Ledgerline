-- Immobilisations et amortissements (étape 30).
INSERT INTO account (code, name) VALUES
    ('2340', 'Matériel de transport'),
    ('2351', 'Mobilier de bureau'),
    ('2355', 'Matériel informatique'),
    ('2834', 'Amortissements du matériel de transport'),
    ('2835', 'Amortissements du mobilier, matériel de bureau et aménagements divers'),
    ('6193', 'Dotations d''exploitation aux amortissements des immobilisations corporelles');

-- Un bien durable acheté (payé par la banque) : son coût HT est amorti sur sa durée d'utilisation.
CREATE TABLE fixed_asset (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name              VARCHAR(150)   NOT NULL,
    category          VARCHAR(20)    NOT NULL CHECK (category IN ('INFORMATIQUE', 'MOBILIER', 'TRANSPORT')),
    acquired_on       DATE           NOT NULL,
    cost              NUMERIC(14, 2) NOT NULL CHECK (cost > 0),
    vat_rate          NUMERIC(5, 2)  NOT NULL,
    vat               NUMERIC(14, 2) NOT NULL CHECK (vat >= 0),
    useful_life_years INT            NOT NULL CHECK (useful_life_years BETWEEN 1 AND 50)
);

-- La dotation d'une année, passée en comptabilité : une seule par bien et par année.
CREATE TABLE depreciation (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    fixed_asset_id  BIGINT         NOT NULL REFERENCES fixed_asset (id),
    year            INT            NOT NULL,
    amount          NUMERIC(14, 2) NOT NULL CHECK (amount > 0),
    UNIQUE (fixed_asset_id, year)
);

ALTER TABLE journal_entry DROP CONSTRAINT journal_entry_source_type_check;
ALTER TABLE journal_entry ADD CONSTRAINT journal_entry_source_type_check
    CHECK (source_type IN ('FACTURE', 'PAIEMENT', 'AVOIR', 'ACHAT', 'ENCAISSEMENT', 'IMPAYE', 'REGLEMENT_FRS', 'INVENTAIRE',
                           'RELEVE', 'CLOTURE', 'AFFECTATION', 'PAIE', 'SALAIRE', 'VERS_CNSS', 'VERS_IR', 'DECL_TVA',
                           'PAIE_TVA', 'AVOIR_FRS', 'IMMO', 'AMORT'));
