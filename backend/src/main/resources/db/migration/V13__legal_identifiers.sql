-- Identifiants légaux marocains d'un contact, facultatifs (un particulier n'en a pas) :
-- ICE = Identifiant Commun de l'Entreprise (toujours 15 chiffres), IF = Identifiant Fiscal, RC = Registre de Commerce.
ALTER TABLE partner
    ADD COLUMN ice            VARCHAR(15) CHECK (ice ~ '^[0-9]{15}$'),
    ADD COLUMN tax_id         VARCHAR(15) CHECK (tax_id ~ '^[0-9]{1,15}$'),
    ADD COLUMN trade_register VARCHAR(50);

-- La facture garde l'ICE du client tel qu'il était le jour de l'émission, comme son nom.
ALTER TABLE invoice ADD COLUMN partner_ice VARCHAR(15);
