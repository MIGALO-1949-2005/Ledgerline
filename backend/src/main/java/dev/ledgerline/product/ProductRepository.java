package dev.ledgerline.product;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import jakarta.persistence.LockModeType;

public interface ProductRepository extends JpaRepository<Product, Long> {

	List<Product> findAllByOrderByReferenceAsc();

	// SELECT ... FOR UPDATE : bloque ce produit jusqu'à la fin de la transaction.
	// Deux sorties de stock simultanées passent donc l'une après l'autre, jamais en même temps.
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select p from Product p where p.id = :id")
	Optional<Product> findByIdForUpdate(Long id);

}
