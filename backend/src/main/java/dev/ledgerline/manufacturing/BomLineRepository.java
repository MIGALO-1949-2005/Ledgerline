package dev.ledgerline.manufacturing;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface BomLineRepository extends JpaRepository<BomLine, Long> {

	@Query("select b from BomLine b where b.product.id = :productId order by b.component.reference")
	List<BomLine> findByProductId(Long productId);

	// Effacée en base tout de suite (et pas « plus tard ») pour pouvoir réinsérer les mêmes composants juste après.
	@Modifying(flushAutomatically = true)
	@Query("delete from BomLine b where b.product.id = :productId")
	void deleteByProductId(Long productId);

}
