package dev.ledgerline.sales;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface SalesOrderRepository extends JpaRepository<SalesOrder, Long> {

	List<SalesOrder> findAllByOrderByIdDesc();

	Optional<SalesOrder> findByQuote(Quote quote);

	// Projection : seulement deux colonnes, pas des factures entières.
	interface OrderInvoice {
		Long getOrderId();

		Long getInvoiceId();
	}

	// La facture de chaque commande facturée, en une seule requête.
	@Query("select i.salesOrder.id as orderId, i.id as invoiceId from Invoice i")
	List<OrderInvoice> invoiceIds();

}
