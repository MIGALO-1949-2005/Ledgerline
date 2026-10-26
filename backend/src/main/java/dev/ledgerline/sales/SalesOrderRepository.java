package dev.ledgerline.sales;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import jakarta.persistence.LockModeType;

public interface SalesOrderRepository extends JpaRepository<SalesOrder, Long> {

	List<SalesOrder> findAllByOrderByIdDesc();

	Optional<SalesOrder> findByQuote(Quote quote);

	// Projection : seulement deux colonnes, pas des factures entières.
	interface OrderInvoice {
		Long getOrderId();

		Long getInvoiceId();
	}

	// Les factures de chaque commande facturée, en une seule requête.
	@Query("select i.salesOrder.id as orderId, i.id as invoiceId from Invoice i order by i.id")
	List<OrderInvoice> invoiceIds();

	// Verrou pendant une livraison : deux BL simultanés ne livrent pas deux fois le reste.
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select o from SalesOrder o where o.id = :id")
	Optional<SalesOrder> findByIdForUpdate(Long id);

}
