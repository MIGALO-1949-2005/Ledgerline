package dev.ledgerline.assets;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface FixedAssetRepository extends JpaRepository<FixedAsset, Long> {

	List<FixedAsset> findAllByOrderByAcquiredOnAscIdAsc();

	List<FixedAsset> findByAcquiredOnBetween(LocalDate from, LocalDate to);

}
