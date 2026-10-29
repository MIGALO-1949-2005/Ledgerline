-- Relevé de la banque, importé ligne par ligne : montant positif = argent reçu, négatif = argent sorti.
-- journal_line_id : la ligne 5141 avec laquelle elle est pointée (étape 18b) ; une écriture ne se pointe qu'une fois.
CREATE TABLE bank_statement_line (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    value_date       DATE           NOT NULL,
    label            VARCHAR(250)   NOT NULL,
    amount           NUMERIC(12, 2) NOT NULL CHECK (amount <> 0),
    imported_at      TIMESTAMPTZ    NOT NULL DEFAULT now(),
    journal_line_id  BIGINT UNIQUE REFERENCES journal_line (id)
);

CREATE INDEX bank_statement_line_date ON bank_statement_line (value_date);
