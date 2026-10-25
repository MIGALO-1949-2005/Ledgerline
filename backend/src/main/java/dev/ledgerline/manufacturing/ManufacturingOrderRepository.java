package dev.ledgerline.manufacturing;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import jakarta.persistence.LockModeType;

public interface ManufacturingOrderRepository extends JpaRepository<ManufacturingOrder, Long> {

	List<ManufacturingOrder> findAllByOrderByIdDesc();

	// Verrou : deux clics « Terminer » ne consomment pas les composants deux fois.
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select m from ManufacturingOrder m where m.id = :id")
	Optional<ManufacturingOrder> findByIdForUpdate(Long id);

}
