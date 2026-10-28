-- À partir de maintenant, le stock d'une commande sort au bon de livraison, plus à la commande.
-- Les commandes déjà passées ont fait sortir leur stock à la commande : elles gardent FALSE, pour ne pas
-- le faire sortir une seconde fois à leur livraison. Les nouvelles commandes sont créées avec TRUE.
ALTER TABLE sales_order ADD COLUMN stock_at_delivery BOOLEAN NOT NULL DEFAULT FALSE;

-- Une sortie de stock peut maintenant venir d'un bon de livraison précis.
ALTER TABLE stock_move ADD COLUMN delivery_note_id BIGINT REFERENCES delivery_note (id);
