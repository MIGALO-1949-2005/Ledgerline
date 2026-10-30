package dev.ledgerline.assets;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface DepreciationRepository extends JpaRepository<Depreciation, Long> {

	List<Depreciation> findByFixedAssetId(Long fixedAssetId);

}
