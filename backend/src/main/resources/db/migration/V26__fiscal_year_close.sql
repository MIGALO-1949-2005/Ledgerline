-- Clôture d'exercice (étape 20) : une année comptable = du 1er janvier au 31 décembre.
INSERT INTO account (code, name) VALUES
    ('1161', 'Report à nouveau'),
    ('1191', 'Résultat net de l''exercice');

-- Deux nouveaux documents sources : la clôture d'une année (31/12) et l'affectation de son résultat (01/01 suivant).
ALTER TABLE journal_entry DROP CONSTRAINT journal_entry_source_type_check;
ALTER TABLE journal_entry ADD CONSTRAINT journal_entry_source_type_check
    CHECK (source_type IN ('FACTURE', 'PAIEMENT', 'AVOIR', 'ACHAT', 'ENCAISSEMENT', 'IMPAYE', 'REGLEMENT_FRS', 'INVENTAIRE',
                           'RELEVE', 'CLOTURE', 'AFFECTATION'));

-- Les années closes, dans l'ordre. result : produits − charges de l'année (négatif = perte).
CREATE TABLE fiscal_year_close (
    year       INT            PRIMARY KEY,
    result     NUMERIC(14, 2) NOT NULL,
    closed_at  TIMESTAMPTZ    NOT NULL DEFAULT now()
);

-- Verrou : plus aucune écriture datée d'une année close (le programme le vérifie aussi, avec un message clair).
CREATE FUNCTION journal_entry_open_year() RETURNS trigger AS $$
DECLARE
    last_closed INT := (SELECT max(year) FROM fiscal_year_close);
BEGIN
    IF last_closed IS NOT NULL AND NEW.entry_date <= make_date(last_closed, 12, 31) THEN
        RAISE EXCEPTION 'Exercice % clôturé : aucune écriture au % ou avant.', last_closed, make_date(last_closed, 12, 31);
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER journal_entry_open_year BEFORE INSERT ON journal_entry
    FOR EACH ROW EXECUTE FUNCTION journal_entry_open_year();
