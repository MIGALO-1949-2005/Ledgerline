package dev.ledgerline.partner;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PartnerRepository extends JpaRepository<Partner, Long> {

	List<Partner> findAllByOrderByNameAsc();

	List<Partner> findByNameContainingIgnoreCaseOrCityContainingIgnoreCaseOrderByNameAsc(String name, String city);

}
