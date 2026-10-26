-- Coût moyen pondéré d'un produit : ce que coûte, en moyenne, une unité qui est en stock.
-- 4 décimales : un coût unitaire peut être plus fin que le centime (ex. 0.1835 par vis).
ALTER TABLE product ADD COLUMN avg_cost NUMERIC(14, 4) NOT NULL DEFAULT 0 CHECK (avg_cost >= 0);

-- Coût unitaire d'un mouvement, figé au moment du mouvement (comme le prix sur un devis).
-- Vide pour les mouvements faits avant cette étape : leur coût est inconnu.
ALTER TABLE stock_move ADD COLUMN unit_cost NUMERIC(14, 4) CHECK (unit_cost >= 0);
