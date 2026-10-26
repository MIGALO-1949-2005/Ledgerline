-- Chèques et LCN (lettres de change normalisées) : un « effet » n'est pas de l'argent tant qu'il n'est pas encaissé.
-- effect_status NULL = paiement direct (virement, espèces, carte, et chèques reçus avant cette étape) ;
-- sinon : EN_PORTEFEUILLE → REMIS (déposé à la banque) → ENCAISSE ou IMPAYE.
ALTER TABLE payment DROP CONSTRAINT payment_method_check;
ALTER TABLE payment ADD CONSTRAINT payment_method_check CHECK (method IN ('VIREMENT', 'CHEQUE', 'ESPECES', 'CARTE', 'LCN'));
ALTER TABLE payment
    ADD COLUMN effect_status VARCHAR(16) CHECK (effect_status IN ('EN_PORTEFEUILLE', 'REMIS', 'ENCAISSE', 'IMPAYE')),
    ADD COLUMN due_on        DATE,
    ADD COLUMN settled_on    DATE,
    ADD CONSTRAINT payment_effect_dates CHECK (
        (effect_status IS NULL AND due_on IS NULL AND settled_on IS NULL)
        OR (effect_status IS NOT NULL AND due_on IS NOT NULL AND due_on >= paid_on
            AND (settled_on IS NULL) = (effect_status IN ('EN_PORTEFEUILLE', 'REMIS'))));

CREATE INDEX payment_effect_idx ON payment (effect_status, due_on) WHERE effect_status IS NOT NULL;

-- Comptes CGNC des effets : le chèque reçu attend en 5111, la LCN acceptée en 3425, jusqu'à l'encaissement.
INSERT INTO account (code, name) VALUES
    ('3425', 'Clients – effets à recevoir'),
    ('5111', 'Chèques et valeurs à encaisser');

-- Nouveau journal OD (opérations diverses) et deux nouveaux documents sources : l'encaissement et l'impayé d'un effet.
-- Ces contraintes sont remplacées : les écritures existantes respectent déjà les nouvelles listes.
ALTER TABLE journal_entry DROP CONSTRAINT journal_entry_journal_check;
ALTER TABLE journal_entry ADD CONSTRAINT journal_entry_journal_check CHECK (journal IN ('VT', 'AC', 'BQ', 'CA', 'OD'));
ALTER TABLE journal_entry DROP CONSTRAINT journal_entry_source_type_check;
ALTER TABLE journal_entry ADD CONSTRAINT journal_entry_source_type_check
    CHECK (source_type IN ('FACTURE', 'PAIEMENT', 'AVOIR', 'ACHAT', 'ENCAISSEMENT', 'IMPAYE'));
