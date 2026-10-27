package dev.ledgerline.purchasing;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import dev.ledgerline.partner.Partner;
import jakarta.persistence.LockModeType;

public interface SupplierInvoiceRepository extends JpaRepository<SupplierInvoice, Long> {

	Optional<SupplierInvoice> findByPurchaseOrder(PurchaseOrder purchase);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select f from SupplierInvoice f where f.id = :id")
	Optional<SupplierInvoice> findByIdForUpdate(Long id);

	boolean existsByPartnerAndSupplierRefIgnoreCase(Partner partner, String supplierRef);

	// Les factures fournisseurs qui ont reçu au moins un paiement dans la période (TVA récupérable).
	@Query("select distinct f from SupplierInvoice f join f.payments p where p.paidOn between :from and :to")
	List<SupplierInvoice> withPaymentsBetween(LocalDate from, LocalDate to);

	// La plus proche échéance d'abord : ce qu'il faudra payer en premier.
	@Query("select f from SupplierInvoice f join fetch f.partner join fetch f.purchaseOrder order by f.dueOn, f.id")
	List<SupplierInvoice> allByDueDate();

}
