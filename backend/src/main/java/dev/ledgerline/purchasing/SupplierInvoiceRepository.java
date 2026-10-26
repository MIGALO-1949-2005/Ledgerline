package dev.ledgerline.purchasing;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import dev.ledgerline.partner.Partner;

public interface SupplierInvoiceRepository extends JpaRepository<SupplierInvoice, Long> {

	Optional<SupplierInvoice> findByPurchaseOrder(PurchaseOrder purchase);

	boolean existsByPartnerAndSupplierRefIgnoreCase(Partner partner, String supplierRef);

	// La plus proche échéance d'abord : ce qu'il faudra payer en premier.
	@Query("select f from SupplierInvoice f join fetch f.partner join fetch f.purchaseOrder order by f.dueOn, f.id")
	List<SupplierInvoice> allByDueDate();

}
