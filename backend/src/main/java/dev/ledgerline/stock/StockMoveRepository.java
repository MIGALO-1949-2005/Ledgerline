package dev.ledgerline.stock;

import java.math.BigDecimal;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import dev.ledgerline.product.Product;

public interface StockMoveRepository extends JpaRepository<StockMove, Long> {

	// Stock d'un produit = somme des entrées - somme des sorties. La base fait le calcul (SUM), pas Java.
	@Query("""
			select coalesce(sum(case when m.type = dev.ledgerline.stock.StockMove.Type.IN then m.quantity else -m.quantity end), 0)
			from StockMove m where m.product.id = :productId""")
	BigDecimal available(Long productId);

	// Le stock de TOUS les produits en une seule requête : LEFT JOIN pour garder ceux sans mouvement (stock 0).
	@Query("""
			select p, coalesce(sum(case when m.type = dev.ledgerline.stock.StockMove.Type.IN then m.quantity else -m.quantity end), 0)
			from Product p left join StockMove m on m.product = p
			group by p
			order by p.reference""")
	List<Object[]> levels();

	List<StockMove> findTop50ByProductOrderByIdDesc(Product product);

	// Par produit : ce qui reste à livrer sur les commandes dont le stock sort au BL ([id produit, quantité]).
	// Lignes déjà entièrement livrées : 0, elles ne comptent pas.
	@Query("""
			select ql.product.id, sum(ql.quantity - coalesce((select sum(dl.quantity) from DeliveryLine dl where dl.quoteLine = ql), 0))
			from SalesOrder o join o.quote q join q.lines ql
			where o.stockAtDelivery = true
			group by ql.product.id""")
	List<Object[]> toDeliver();

	// Pour une commande : [nombre de sorties, nombre de sorties avec un coût, coût total arrondi ligne par ligne].
	// Si une sortie n'a pas de coût (mouvement d'avant les coûts), le coût de la commande est inconnu.
	@Query("""
			select count(m), count(m.unitCost), coalesce(sum(round(m.quantity * m.unitCost, 2)), 0)
			from StockMove m where m.salesOrder.id = :orderId""")
	List<Object[]> costOfOrder(Long orderId);

}
