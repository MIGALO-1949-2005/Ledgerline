package dev.ledgerline.sales;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface DeliveryNoteRepository extends JpaRepository<DeliveryNote, Long> {

	List<DeliveryNote> findBySalesOrderOrderById(SalesOrder order);

	// Les livraisons d'une commande qu'aucune facture n'a encore reprises.
	List<DeliveryNote> findBySalesOrderAndInvoiceIdIsNullOrderById(SalesOrder order);

	// Facture « directe » de la commande (faite sans BL) : elle couvre déjà toute la commande.
	@Query("select i.id from Invoice i where i.salesOrder = :order and i.deliveryRefs is null")
	List<Long> directInvoiceIds(SalesOrder order);

	// Quantité livrée par ligne de devis, toutes commandes confondues : [id de la ligne, quantité].
	@Query("select l.quoteLine.id, sum(l.quantity) from DeliveryLine l group by l.quoteLine.id")
	List<Object[]> deliveredByQuoteLine();

}
