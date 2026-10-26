-- Au Maroc, la TVA n'a que cinq taux. La base refuse tout autre taux sur un produit ;
-- devis, factures et achats copient le taux du produit, ils restent donc dans la liste.
ALTER TABLE product ADD CONSTRAINT product_vat_rate_ma CHECK (vat_rate IN (0, 7, 10, 14, 20));
