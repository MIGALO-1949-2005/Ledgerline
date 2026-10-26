-- Comptabilité en partie double, plan comptable marocain (CGNC). Seuls les comptes dont l'appli a besoin
-- sont créés ; la classe est le premier chiffre du numéro (1 financement permanent … 7 produits).
CREATE TABLE account (
    code       VARCHAR(10)  PRIMARY KEY CHECK (code ~ '^[1-7][0-9]+$'),
    name       VARCHAR(100) NOT NULL,
    account_class SMALLINT  NOT NULL GENERATED ALWAYS AS (CAST(substr(code, 1, 1) AS SMALLINT)) STORED
);

INSERT INTO account (code, name) VALUES
    ('3421', 'Clients'),
    ('3455', 'État – TVA récupérable'),
    ('4411', 'Fournisseurs'),
    ('4455', 'État – TVA facturée'),
    ('5141', 'Banques'),
    ('5161', 'Caisses'),
    ('6111', 'Achats de marchandises'),
    ('7111', 'Ventes de marchandises');

-- Une écriture = un document source (facture, paiement, avoir, achat), une seule fois.
CREATE TABLE journal_entry (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    journal      VARCHAR(2)   NOT NULL CHECK (journal IN ('VT', 'AC', 'BQ', 'CA')),
    entry_date   DATE         NOT NULL,
    label        VARCHAR(250) NOT NULL,
    source_type  VARCHAR(10)  NOT NULL CHECK (source_type IN ('FACTURE', 'PAIEMENT', 'AVOIR', 'ACHAT')),
    source_id    BIGINT       NOT NULL,
    UNIQUE (source_type, source_id)
);

-- Chaque ligne est soit au débit, soit au crédit, jamais les deux.
CREATE TABLE journal_line (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    entry_id      BIGINT        NOT NULL REFERENCES journal_entry (id),
    position      INT           NOT NULL,
    account_code  VARCHAR(10)   NOT NULL REFERENCES account (code),
    debit         NUMERIC(12, 2) NOT NULL DEFAULT 0 CHECK (debit >= 0),
    credit        NUMERIC(12, 2) NOT NULL DEFAULT 0 CHECK (credit >= 0),
    CHECK ((debit = 0) <> (credit = 0))
);

CREATE INDEX journal_line_account ON journal_line (account_code);
CREATE INDEX journal_entry_date ON journal_entry (entry_date);

-- Invariant de la partie double, vérifié par la base au moment du COMMIT (contrainte « différée ») :
-- quand toutes les lignes d'une écriture sont là, total débit = total crédit.
CREATE FUNCTION journal_entry_balanced() RETURNS trigger AS $$
BEGIN
    IF (SELECT count(*) < 2 OR sum(debit) <> sum(credit) FROM journal_line WHERE entry_id = NEW.entry_id) THEN
        RAISE EXCEPTION 'Écriture % déséquilibrée : le débit doit égaler le crédit.', NEW.entry_id;
    END IF;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE CONSTRAINT TRIGGER journal_line_balanced
    AFTER INSERT ON journal_line DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION journal_entry_balanced();

-- Une écriture passée ne se modifie ni ne s'efface : on corrige par une nouvelle écriture.
CREATE FUNCTION accounting_read_only() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'Une écriture comptable ne se modifie pas : passe une écriture de correction.';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER journal_entry_no_change BEFORE UPDATE OR DELETE ON journal_entry
    FOR EACH ROW EXECUTE FUNCTION accounting_read_only();
CREATE TRIGGER journal_line_no_change BEFORE UPDATE OR DELETE ON journal_line
    FOR EACH ROW EXECUTE FUNCTION accounting_read_only();
