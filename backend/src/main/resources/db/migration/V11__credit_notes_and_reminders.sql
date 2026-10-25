-- Avoir : on n'efface JAMAIS une facture (c'est interdit en comptabilité). Pour l'annuler, on émet un avoir,
-- un document qui « rembourse » son montant. Ici : un avoir annule une facture entière, une seule fois.
CREATE TABLE credit_note (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    invoice_id      BIGINT         NOT NULL UNIQUE REFERENCES invoice (id),
    issued_on       DATE           NOT NULL,
    reason          VARCHAR(200)   NOT NULL,
    total_excl_vat  NUMERIC(12, 2) NOT NULL,
    total_vat       NUMERIC(12, 2) NOT NULL,
    total_incl_vat  NUMERIC(12, 2) NOT NULL,
    CHECK (total_incl_vat = total_excl_vat + total_vat)
);

-- Relances envoyées pour une facture en retard : niveau 1 (rappel), 2 (relance), 3 (mise en demeure).
CREATE TABLE invoice_reminder (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    invoice_id  BIGINT   NOT NULL REFERENCES invoice (id),
    level       SMALLINT NOT NULL CHECK (level BETWEEN 1 AND 3),
    sent_on     DATE     NOT NULL,
    UNIQUE (invoice_id, level)
);
