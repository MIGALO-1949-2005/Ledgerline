package dev.ledgerline.purchasing;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import jakarta.persistence.LockModeType;

public interface PurchaseOrderRepository extends JpaRepository<PurchaseOrder, Long> {

	List<PurchaseOrder> findAllByOrderByIdDesc();

	// Verrou pendant un changement d'état : deux clics « Réceptionner » ne font pas entrer le stock deux fois.
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select p from PurchaseOrder p where p.id = :id")
	Optional<PurchaseOrder> findByIdForUpdate(Long id);

}
