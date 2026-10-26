package dev.ledgerline.invoicing;

import java.time.LocalDate;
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

	List<Invoice> findBySalesOrderOrderById(SalesOrder order);

	// Les factures dont au moins un paiement a été vraiment encaissé dans la période (état de TVA, régime de l'encaissement).
	@Query("select distinct i from Invoice i join i.payments p where (p.effectStatus is null and p.paidOn between :from and :to)"
			+ " or (p.effectStatus = dev.ledgerline.invoicing.Payment.EffectStatus.ENCAISSE and p.settledOn between :from and :to)")
	List<Invoice> withPaymentsBetween(LocalDate from, LocalDate to);

	// Verrou pendant un paiement : deux paiements simultanés ne peuvent pas dépasser le reste dû.
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select i from Invoice i where i.id = :id")
	Optional<Invoice> findByIdForUpdate(Long id);

}
