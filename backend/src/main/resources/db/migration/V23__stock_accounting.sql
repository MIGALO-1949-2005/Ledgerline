-- Le stock en comptabilité (méthode de l'inventaire intermittent du CGNC) : les achats restent en charges (6111) ;
-- à chaque inventaire, le compte de stock (3111) est recalé sur la valeur comptée, l'écart passe en 6114.
INSERT INTO account (code, name) VALUES
    ('3111', 'Marchandises'),
    ('6114', 'Variation des stocks de marchandises');

-- Nouveau document source : l'inventaire (une écriture par inventaire).
ALTER TABLE journal_entry DROP CONSTRAINT journal_entry_source_type_check;
ALTER TABLE journal_entry ADD CONSTRAINT journal_entry_source_type_check
    CHECK (source_type IN ('FACTURE', 'PAIEMENT', 'AVOIR', 'ACHAT', 'ENCAISSEMENT', 'IMPAYE', 'REGLEMENT_FRS', 'INVENTAIRE'));
