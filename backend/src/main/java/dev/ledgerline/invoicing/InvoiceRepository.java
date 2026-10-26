package dev.ledgerline.invoicing;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import dev.ledgerline.sales.SalesOrder;
import jakarta.persistence.LockModeType;

// JpaSpecificationExecutor : findAll(filtre, page) avec une requête construite à la demande (voir InvoiceFilter).
public interface InvoiceRepository extends JpaRepository<Invoice, Long>, JpaSpecificationExecutor<Invoice> {

	Optional<Invoice> findBySalesOrder(SalesOrder order);

	// Verrou pendant un paiement : deux paiements simultanés ne peuvent pas dépasser le reste dû.
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select i from Invoice i where i.id = :id")
	Optional<Invoice> findByIdForUpdate(Long id);

}
