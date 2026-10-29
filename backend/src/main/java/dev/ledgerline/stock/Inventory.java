package dev.ledgerline.stock;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import dev.ledgerline.product.Product;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;

// Une feuille d'inventaire : ce qui a été compté un jour donné. Elle ne se modifie plus ensuite.
@Entity
public class Inventory {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	private LocalDate countedOn;

	private OffsetDateTime createdAt = OffsetDateTime.now();

	@OneToMany(mappedBy = "inventory", cascade = CascadeType.ALL)
	@OrderBy("position")
	private List<InventoryLine> lines = new ArrayList<>();

	protected Inventory() {
	}

	Inventory(LocalDate countedOn) {
		this.countedOn = countedOn;
	}

	void addLine(Product product, BigDecimal expected, BigDecimal counted, BigDecimal unitCost) {
		lines.add(new InventoryLine(this, lines.size() + 1, product, expected, counted, unitCost));
	}

	public String number() {
		return "INV-%05d".formatted(id);
	}

	public Long getId() {
		return id;
	}

	public LocalDate getCountedOn() {
		return countedOn;
	}

	public List<InventoryLine> getLines() {
		return lines;
	}

}
