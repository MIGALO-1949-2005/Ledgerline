-- Opérations que seule la banque connaît (étape 19) : frais, agios, intérêts reçus.
INSERT INTO account (code, name) VALUES
    ('6147', 'Services bancaires'),
    ('6311', 'Intérêts des emprunts et dettes'),
    ('7381', 'Intérêts et produits assimilés');

-- Nouveau document source : la ligne du relevé (une écriture par ligne).
ALTER TABLE journal_entry DROP CONSTRAINT journal_entry_source_type_check;
ALTER TABLE journal_entry ADD CONSTRAINT journal_entry_source_type_check
    CHECK (source_type IN ('FACTURE', 'PAIEMENT', 'AVOIR', 'ACHAT', 'ENCAISSEMENT', 'IMPAYE', 'REGLEMENT_FRS', 'INVENTAIRE',
                           'RELEVE'));
