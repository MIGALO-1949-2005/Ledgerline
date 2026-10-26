package dev.ledgerline.invoicing;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import jakarta.persistence.LockModeType;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

	// Verrou pendant un changement d'état : deux clics « Encaissé » ne passent pas deux écritures.
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select p from Payment p where p.id = :id")
	Optional<Payment> findByIdForUpdate(Long id);

	// Le portefeuille d'effets, la plus proche échéance d'abord : c'est l'échéancier.
	@Query("select p from Payment p join fetch p.invoice where p.effectStatus is not null order by p.dueOn, p.id")
	List<Payment> effects();

}
