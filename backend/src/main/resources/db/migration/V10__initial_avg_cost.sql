-- Point de départ du coût moyen pour les produits qui existaient avant l'étape 10a :
-- la moyenne pondérée de leurs achats déjà reçus. Approximation (on ne rejoue pas l'historique),
-- mais bien meilleure qu'un coût à zéro. Les produits jamais achetés gardent 0 jusqu'à leur prochain achat.
UPDATE product p
SET avg_cost = sub.avg_cost
FROM (
    SELECT l.product_id, round(sum(l.quantity * l.unit_cost) / sum(l.quantity), 4) AS avg_cost
    FROM purchase_line l
    JOIN purchase_order po ON po.id = l.purchase_id
    WHERE po.status = 'RECUE'
    GROUP BY l.product_id
) sub
WHERE p.id = sub.product_id
  AND p.avg_cost = 0;
