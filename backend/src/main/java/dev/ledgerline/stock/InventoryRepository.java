package dev.ledgerline.stock;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface InventoryRepository extends JpaRepository<Inventory, Long> {

	List<Inventory> findAllByOrderByIdDesc();

}
