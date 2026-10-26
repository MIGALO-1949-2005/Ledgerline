-- « ENCAISSEMENT » (12 lettres) ne tenait pas dans VARCHAR(10). Une migration déjà appliquée ne se modifie
-- jamais : on corrige par une nouvelle migration.
ALTER TABLE journal_entry ALTER COLUMN source_type TYPE VARCHAR(16);
